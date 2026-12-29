package fr.demain.backstage;

import android.app.Activity;
import android.graphics.Color;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.audio.AudioCapabilities;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.PlayerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Lecteur vidéo de l'app : lit le fichier d'origine (MKV, HEVC, 4K, Dolby) sans que Plex ait à le convertir.
 * L'image est derrière la page web, qui devient transparente et n'affiche plus que les commandes.
 */
@OptIn(markerClass = UnstableApi.class)
public class NativePlayer {
    private final Activity act;
    private final WebView web;
    private final PlayerView view;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private ExoPlayer ex;
    private boolean ready, tracksDone;
    private int wantAudio, wantText;
    private String wantExt = "";

    NativePlayer(Activity a, WebView w, PlayerView v) {
        act = a; web = w; view = v;
        view.setUseController(false);
        view.setShutterBackgroundColor(Color.BLACK);
        view.setVisibility(View.GONE);
        if (view.getSubtitleView() != null) {
            view.getSubtitleView().setStyle(new CaptionStyleCompat(Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, null));
        }
    }

    private void js(String name, JSONObject o) {
        web.evaluateJavascript("window.negEvt&&negEvt('" + name + "'," + (o == null ? "{}" : o.toString()) + ")", null);
    }

    private void emit(String name, String msg) {
        JSONObject o = new JSONObject();
        try {
            if (ex != null) {
                o.put("pos", ex.getCurrentPosition());
                if (ex.getDuration() != C.TIME_UNSET) o.put("dur", ex.getDuration());
                o.put("buf", ex.getBufferedPosition());
            }
            if (msg != null) o.put("msg", msg);
        } catch (Exception ignored) { }
        js(name, o);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (ex == null) return;
            if (ex.isPlaying()) emit("tick", null);
            ui.postDelayed(this, 500);
        }
    };

    private void create() {
        if (ex != null) return;
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(8000).setReadTimeoutMs(20000);
        ex = new ExoPlayer.Builder(act)
                .setRenderersFactory(new DefaultRenderersFactory(act).setEnableDecoderFallback(true))
                .setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(act, http)))
                // démarre dès 0,8 s d'avance ; garde 20 s derrière pour reculer sans recharger
                .setLoadControl(new DefaultLoadControl.Builder()
                        .setBufferDurationsMs(30000, 120000, 800, 1500)
                        .setTargetBufferBytes(64 * 1024 * 1024)
                        .setBackBuffer(20000, true).build())
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
                .build();
        view.setPlayer(ex);
        ex.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int s) {
                if (s == Player.STATE_BUFFERING) emit("waiting", null);
                else if (s == Player.STATE_READY) {
                    if (!ready) { ready = true; emit("ready", null); }
                    emit("seeked", null);
                    if (ex.getPlayWhenReady()) emit("playing", null);
                } else if (s == Player.STATE_ENDED) emit("ended", null);
            }
            @Override public void onIsPlayingChanged(boolean p) { if (p) emit("playing", null); }
            @Override public void onPlayWhenReadyChanged(boolean p, int reason) {
                if (!p && reason != Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                    JSONObject o = new JSONObject();
                    try { o.put("user", true); o.put("pos", ex.getCurrentPosition()); } catch (Exception ignored) { }
                    js("paused", o);
                }
            }
            @Override public void onTracksChanged(Tracks t) {
                if (t.isEmpty() || tracksDone) return;
                tracksDone = true;
                boolean any = false, ok = false;
                for (Tracks.Group g : t.getGroups()) if (g.getType() == C.TRACK_TYPE_AUDIO) { any = true; ok |= g.isSupported(); }
                if (any && !ok) { emit("noaudio", "son non pris en charge"); return; }
                applyTracks(t);
            }
            @Override public void onPlayerError(PlaybackException e) { emit("error", e.getErrorCodeName()); }
        });
        ui.post(tick);
    }

    /** Pistes choisies par numéro d'ordre dans le fichier, comme Plex les liste */
    private void applyTracks(Tracks t) {
        TrackSelectionParameters.Builder b = ex.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO).clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true);
        int a = 0, x = 0;
        for (Tracks.Group g : t.getGroups()) {
            if (g.getType() == C.TRACK_TYPE_AUDIO) {
                if (a == wantAudio && g.isSupported()) b.setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), 0));
                a++;
            } else if (g.getType() == C.TRACK_TYPE_TEXT) {
                String id = g.getTrackFormat(0).id;
                boolean ext = id != null && id.contains("ext:");
                boolean hit = ext ? !wantExt.isEmpty() && id.endsWith("ext:" + wantExt) : x == wantText;
                if (!ext) x++;
                if (hit) b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), 0));
            }
        }
        ex.setTrackSelectionParameters(b.build());
    }

    private static String mime(String c) {
        c = c == null ? "" : c.toLowerCase();
        if (c.equals("ass") || c.equals("ssa")) return MimeTypes.TEXT_SSA;
        if (c.contains("vtt")) return MimeTypes.TEXT_VTT;
        return MimeTypes.APPLICATION_SUBRIP;
    }

    @JavascriptInterface public String caps() {
        JSONObject o = new JSONObject();
        try {
            JSONObject v = new JSONObject();
            JSONArray au = new JSONArray();
            List<String> have = new ArrayList<>();
            for (MediaCodecInfo ci : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (ci.isEncoder()) continue;
                boolean soft = ci.getName().startsWith("OMX.google") || ci.getName().startsWith("c2.android");
                for (String m : ci.getSupportedTypes()) {
                    m = m.toLowerCase();
                    if (m.startsWith("audio/")) { have.add(m); continue; }
                    MediaCodecInfo.CodecCapabilities cc;
                    try { cc = ci.getCapabilitiesForType(m); } catch (Exception e) { continue; }
                    MediaCodecInfo.VideoCapabilities vc = cc.getVideoCapabilities();
                    if (vc == null) continue;
                    int h = vc.isSizeSupported(3840, 2160) ? 2160 : vc.isSizeSupported(1920, 1080) ? 1080 : vc.isSizeSupported(1280, 720) ? 720 : 576;
                    if (soft) h = Math.min(h, m.contains("avc") || m.contains("mp4v") || m.contains("mpeg2") ? 1080 : 720);
                    String k = m.equals("video/avc") ? "h264" : m.equals("video/hevc") ? "hevc" : m.equals("video/av01") ? "av1"
                            : m.equals("video/x-vnd.on2.vp9") ? "vp9" : m.equals("video/mp4v-es") ? "mpeg4" : m.equals("video/mpeg2") ? "mpeg2video" : null;
                    if (k == null) continue;
                    v.put(k, Math.max(v.optInt(k), h));
                    if (k.equals("hevc")) for (MediaCodecInfo.CodecProfileLevel p : cc.profileLevels)
                        if (p.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 || p.profile == 0x1000) v.put("hevc10", Math.max(v.optInt("hevc10"), h));
                }
            }
            AudioCapabilities ac = AudioCapabilities.getCapabilities(act);
            if (have.contains("audio/mp4a-latm")) au.put("aac");
            if (have.contains("audio/mpeg")) au.put("mp3");
            if (have.contains("audio/opus")) au.put("opus");
            if (have.contains("audio/flac")) au.put("flac");
            if (have.contains("audio/vorbis")) au.put("vorbis");
            if (have.contains("audio/ac3") || ac.supportsEncoding(C.ENCODING_AC3)) au.put("ac3");
            if (have.contains("audio/eac3") || ac.supportsEncoding(C.ENCODING_E_AC3)) au.put("eac3");
            if (have.contains("audio/vnd.dts") || ac.supportsEncoding(C.ENCODING_DTS)) au.put("dca");
            if (have.contains("audio/true-hd") || ac.supportsEncoding(C.ENCODING_DOLBY_TRUEHD)) au.put("truehd");
            o.put("v", v); o.put("a", au);
        } catch (Exception ignored) { }
        return o.toString();
    }

    @JavascriptInterface public void open(final String json) {
        ui.post(() -> {
            try {
                JSONObject o = new JSONObject(json);
                create();
                ready = false; tracksDone = false;
                wantAudio = o.optInt("audio"); wantText = o.optInt("text", -1); wantExt = o.optString("ext", "");
                MediaItem.Builder mi = new MediaItem.Builder().setUri(o.getString("url"));
                if (o.optBoolean("hls")) mi.setMimeType(MimeTypes.APPLICATION_M3U8);
                JSONArray xs = o.optJSONArray("exts");
                List<MediaItem.SubtitleConfiguration> subs = new ArrayList<>();
                for (int i = 0; xs != null && i < xs.length(); i++) {
                    JSONObject x = xs.getJSONObject(i);
                    subs.add(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(x.getString("url")))
                            .setId("ext:" + x.optString("id")).setMimeType(mime(x.optString("codec"))).setLanguage(x.optString("lang")).build());
                }
                mi.setSubtitleConfigurations(subs);
                ex.setTrackSelectionParameters(ex.getTrackSelectionParameters().buildUpon().clearOverrides()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
                view.setVisibility(View.VISIBLE);
                web.setBackgroundColor(Color.TRANSPARENT);
                ex.setSeekParameters(SeekParameters.EXACT);
                ex.setMediaItem(mi.build(), Math.max(0, o.optLong("start")));
                ex.setPlayWhenReady(true);
                ex.prepare();
            } catch (Exception e) { emit("error", String.valueOf(e.getMessage())); }
        });
    }

    @JavascriptInterface public void play() { ui.post(() -> { if (ex != null) { ex.play(); if (ex.isPlaying()) emit("playing", null); } }); }
    @JavascriptInterface public void pause() { ui.post(() -> { if (ex != null) ex.pause(); }); }
    @JavascriptInterface public void seek(final double ms) {
        ui.post(() -> {
            if (ex == null) return;
            // petit saut : à l'image près ; grand saut : à l'image clé la plus proche, donc immédiat
            ex.setSeekParameters(Math.abs(ms - ex.getCurrentPosition()) > 45000 ? SeekParameters.CLOSEST_SYNC : SeekParameters.EXACT);
            ex.seekTo((long) ms);
        });
    }
    @JavascriptInterface public void tracks(final String json) {
        ui.post(() -> {
            if (ex == null) return;
            try {
                JSONObject o = new JSONObject(json);
                wantAudio = o.optInt("audio"); wantText = o.optInt("text", -1); wantExt = o.optString("ext", "");
                applyTracks(ex.getCurrentTracks());
            } catch (Exception ignored) { }
        });
    }
    @JavascriptInterface public void controls(final boolean shown) {
        ui.post(() -> { if (view.getSubtitleView() != null) view.getSubtitleView().setBottomPaddingFraction(shown ? 0.33f : 0.07f); });
    }
    @JavascriptInterface public void stop() { ui.post(this::release); }

    boolean active() { return ex != null; }

    void background() { if (ex != null && ex.getPlayWhenReady()) { ex.pause(); JSONObject o = new JSONObject(); try { o.put("user", true); } catch (Exception ignored) { } js("paused", o); } }

    void release() {
        ui.removeCallbacks(tick);
        if (ex != null) { view.setPlayer(null); ex.release(); ex = null; }
        view.setVisibility(View.GONE);
        web.setBackgroundColor(Color.BLACK);
    }
}
