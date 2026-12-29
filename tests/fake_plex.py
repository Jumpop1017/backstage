"""Faux serveur Plex pour tester l'app dans un émulateur : sert le site, 120 films, des vignettes et de vrais MKV (films/*.mkv)."""
import http.server,json,re,os,sys,io,struct,random,time
from urllib.parse import urlparse,parse_qs
from PIL import Image,ImageDraw
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)));N=120;DUR=300000
off={0:120000,1:60000,2:200000};log=open('/tmp/plex.log','a',buffering=1)
def jpg(w,h,c,t='',f='JPEG'):
    im=Image.new('RGBA' if f=='PNG' else 'RGB',(w,h),c);d=ImageDraw.Draw(im)
    if t:d.text((w*.12,h*.4),t,fill='white',font_size=max(12,h//7))
    b=io.BytesIO();im.save(b,f);return b.getvalue()
def bif():
    ims=[jpg(320,180,(30+i*2%200,40,90),f'{i*2} s') for i in range(150)];n=len(ims)
    h=b'\x89BIF\r\n\x1a\n'+struct.pack('<III',0,n,2000)+b'\0'*44;o=64+8*(n+1);t=b'';d=b''
    for i,x in enumerate(ims):t+=struct.pack('<II',i,o+len(d));d+=x
    return h+t+struct.pack('<II',0xffffffff,o+len(d))+d
BIF=bif()
def meta(i,full=False):
    hv=i%3==1
    m=dict(ratingKey=str(i),title=f'Film {i}',year=2000+i%26,duration=DUR,contentRating='fr/12',summary='Un résumé de film pour remplir la fiche. '*7,thumb=f'/t/{i}',art=f'/a/{i}',addedAt=1700000000+i,viewOffset=off.get(i,0),lastViewedAt=1700000000-i,Genre=[{'tag':'Drame'}],Role=[{'tag':f'Acteur {j}'} for j in range(3)],
      Media=[dict(container='mkv',videoCodec='hevc' if hv else 'h264',audioCodec='aac',bitrate=2000,videoResolution='720',Part=[dict(id=900+i,key=f'/library/parts/{900+i}/file.mkv')])])
    if full:
        m['Role']=[{'tag':f'Prénom{j} Nom{j}','role':f'Rôle {j}','thumb':f'/r/{j}'} for j in range(12)];m['Director']=[{'tag':'Réalisatrice'}]
        m['Media'][0]['Part'][0]['Stream']=[dict(id=9,streamType=1,codec='hevc' if hv else 'h264',bitDepth=8),dict(id=1,streamType=2,codec='aac',languageCode='fre',language='Français',displayTitle='Français',selected=True),dict(id=2,streamType=2,codec='aac',languageCode='eng',language='English',displayTitle='Anglais'),dict(id=5,streamType=3,codec='srt',languageCode='fre',language='Français',displayTitle='Français'),dict(id=6,streamType=3,codec='srt',languageCode='eng',language='English',displayTitle='Anglais')]
        m['Image']=[{'type':'clearLogo','url':'/logo'}]
    return m
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(s,*a):pass
    def out(s,b,t='application/json',c=200,x={}):
        s.send_response(c);s.send_header('Content-Type',t);s.send_header('Content-Length',str(len(b)));s.send_header('Access-Control-Allow-Origin','*')
        for k,v in x.items():s.send_header(k,v)
        s.end_headers();s.wfile.write(b)
    def J(s,d):s.out(json.dumps({'MediaContainer':d}).encode())
    def do_PUT(s):s.out(b'')
    def do_GET(s):
        u=urlparse(s.path);p=u.path;q={k:v[0] for k,v in parse_qs(u.query).items()}
        if not re.match(r'/(photo|library/sections|identity)',p):log.write(f"{time.time():.1f} {p} {q.get('state','')} {q.get('time','')} {s.headers.get('Range','')}\n")
        if p=='/test.html':return s.out(b"<script>localStorage.setItem('bs_cfg',JSON.stringify({url:location.origin,token:'T'}));location.replace('/index.html?tv=1')</script>",'text/html')
        if p=='/identity':return s.J({'machineIdentifier':'x'})
        if p=='/library/sections':return s.J({'Directory':[{'type':'movie','key':'1','title':'Films'}]})
        if p.endswith('/all'):return s.J({'Metadata':[meta(i) for i in range(N)]})
        m=re.match(r'/library/metadata/(\d+)$',p)
        if m:return s.J({'Metadata':[meta(int(m[1]),True)]})
        if p=='/logo':return s.out(jpg(800,200,(0,0,0,0),'LOGO','PNG'),'image/png')
        if p.startswith('/photo'):
            i=int(re.sub(r'\D','',q['url']) or 0);random.seed(q['url']);return s.out(jpg(int(q['width']),int(q['height']),tuple(random.randrange(30,190) for _ in range(3)),str(i)),'image/jpeg')
        if p.endswith('/indexes/sd'):return s.out(BIF,'application/octet-stream')
        m=re.match(r'/library/parts/(\d+)/file.mkv',p)
        if m:
            f='/tmp/films/'+('hevc' if (int(m[1])-900)%3==1 else 'h264')+'.mkv';z=os.path.getsize(f);a,b=0,z-1;r=re.match(r'bytes=(\d+)-(\d*)',s.headers.get('Range',''))
            if r:a=int(r[1]);b=int(r[2]) if r[2] else b
            s.send_response(206 if r else 200);s.send_header('Content-Type','video/x-matroska');s.send_header('Accept-Ranges','bytes');s.send_header('Content-Length',str(b-a+1))
            if r:s.send_header('Content-Range',f'bytes {a}-{b}/{z}')
            s.end_headers()
            try:
                with open(f,'rb') as h:
                    h.seek(a);k=b-a+1
                    while k>0:
                        d=h.read(min(262144,k));
                        if not d:break
                        s.wfile.write(d);k-=len(d)
            except (BrokenPipeError,ConnectionResetError):s.close_connection=True
            return
        if p.startswith('/:/timeline'):off[int(q['ratingKey'])]=int(q['time']);return s.out(b'')
        f=os.path.join(ROOT,p.lstrip('/'))
        if os.path.isfile(f) and os.path.realpath(f).startswith(ROOT):return s.out(open(f,'rb').read(),{'html':'text/html','webp':'image/webp'}.get(f.rsplit('.',1)[-1],'application/octet-stream'))
        s.out(b'','text/plain',404)
if __name__=='__main__':http.server.ThreadingHTTPServer(('0.0.0.0',8000),H).serve_forever()
