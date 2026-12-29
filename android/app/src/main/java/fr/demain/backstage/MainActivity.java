package fr.demain.backstage;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.media3.ui.PlayerView;

/** NEGFLIX pour Fire TV : le site en plein écran, piloté à la télécommande. */
public class MainActivity extends Activity {
    private static final String URL = "https://jumpop1017.github.io/backstage/?tv=1";
    private WebView web;
    private FrameLayout root;
    private NativePlayer player;
    private View custom;
    private WebChromeClient.CustomViewCallback customCb;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        PlayerView pv = new PlayerView(this);
        pv.setFocusable(false);
        pv.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        root.addView(pv, new FrameLayout.LayoutParams(-1, -1));   // la vidéo, derrière la page
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        player = new NativePlayer(this, web, pv);
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setUserAgentString(s.getUserAgentString() + " BackstageTV/2.0 NegflixTV/2.0");

        web.addJavascriptInterface(player, "NegNative");
        if (android.os.Build.VERSION.SDK_INT >= 23) s.setOffscreenPreRaster(true);
        web.setWebViewClient(new WebViewClient() {
            // seul le site NEGFLIX s'ouvre dans l'app : aucune autre page n'a accès au lecteur
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return !(url.startsWith("https://jumpop1017.github.io/") || BuildConfig.DEBUG);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View v, CustomViewCallback cb) {
                custom = v; customCb = cb; root.addView(v, new FrameLayout.LayoutParams(-1, -1));
            }
            @Override public void onHideCustomView() {
                if (custom != null) { root.removeView(custom); custom = null; }
                if (customCb != null) { customCb.onCustomViewHidden(); customCb = null; }
            }
        });
        web.requestFocus();
        String url = URL;
        if (BuildConfig.DEBUG && getIntent().hasExtra("url")) { url = getIntent().getStringExtra("url"); WebView.setWebContentsDebuggingEnabled(true); }
        web.loadUrl(url);
    }

    @Override protected void onPause() { super.onPause(); if (player.active()) player.background(); else web.onPause(); }
    @Override protected void onDestroy() { player.release(); web.destroy(); super.onDestroy(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); }

    /** Touches lecture / avance / retour rapide de la télécommande, transmises au site */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        String k = null;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: k = "MediaPlayPause"; break;
            case KeyEvent.KEYCODE_MEDIA_PLAY: k = "MediaPlay"; break;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: k = "MediaPause"; break;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: k = "MediaFastForward"; break;
            case KeyEvent.KEYCODE_MEDIA_REWIND: k = "MediaRewind"; break;
            case KeyEvent.KEYCODE_MEDIA_NEXT: k = "MediaTrackNext"; break;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: k = "MediaTrackPrevious"; break;
            case KeyEvent.KEYCODE_MEDIA_STOP: k = "MediaStop"; break;
        }
        if (k != null) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0)
                web.evaluateJavascript("window.bsKey&&bsKey('" + k + "')", null);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** Retour : le site ferme d'abord ce qui est ouvert ; s'il n'y a plus rien, l'app se ferme */
    @Override
    public void onBackPressed() {
        if (custom != null) { if (customCb != null) customCb.onCustomViewHidden(); return; }
        web.evaluateJavascript("(window.bsBack&&window.bsBack())?'1':'0'", v -> {
            if (!"\"1\"".equals(v)) finish();
        });
    }
}
