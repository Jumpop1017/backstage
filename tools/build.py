"""Construit index.html (servi par GitHub Pages) à partir de src/index.html.
- le JavaScript est réécrit pour les anciens Safari (iPad/iPhone sous iOS 12 et plus)
- le CSS reçoit des solutions de secours (inset, dvh, aspect-ratio)
- un petit script en tête affiche les erreurs à l'écran au lieu d'une page vide
Utilisation : python3 tools/build.py  (esbuild doit être installé : npm i esbuild)"""
import re,subprocess,sys,os
ROOT=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ESB=os.environ.get('ESBUILD','esbuild')
TARGET='safari12'
def esb(code,loader):
    r=subprocess.run([ESB,'--loader='+loader,'--target='+TARGET,'--log-level=error','--charset=utf8'],input=code.encode(),capture_output=True)
    if r.returncode:sys.exit(r.stderr.decode())
    return r.stdout.decode()
def css_fix(c):
    # vh avant dvh (Safari < 15.4 ignore dvh)
    c=re.sub(r'(?<![-\w])([a-z-]+):([^;{}]*?)(\d+)dvh',lambda m:f'{m.group(1)}:{m.group(2)}{m.group(3)}vh;{m.group(1)}:{m.group(2)}{m.group(3)}dvh',c)
    return esb(c,'css')
GUARD=r'''<script>
/* Filet de sécurité (écrit en ancien JavaScript) : affiche les erreurs à l'écran au lieu d'une page vide */
(function(){
  if(typeof Promise!=='undefined'&&!Promise.any){Promise.any=function(list){return new Promise(function(ok,ko){var a=[].slice.call(list),n=a.length,errs=[];if(!n){ko(new Error('Aucune connexion'));return}a.forEach(function(p,i){Promise.resolve(p).then(ok,function(e){errs[i]=e;if(--n===0){var x=new Error('Toutes les tentatives ont échoué');x.errors=errs;ko(x)}})})})}}
  if(typeof AbortSignal!=='undefined'&&!AbortSignal.timeout&&typeof AbortController!=='undefined'){AbortSignal.timeout=function(ms){var c=new AbortController();setTimeout(function(){c.abort()},ms);return c.signal}}
  var box=null,shown={};
  function show(msg){try{
    if(shown[msg])return;shown[msg]=1;
    if(!box){box=document.createElement('div');box.id='bsErr';
      box.style.cssText='position:fixed;left:10px;right:10px;bottom:10px;z-index:2147483647;background:#b3261e;color:#fff;font:13px/1.45 -apple-system,Helvetica,Arial,sans-serif;padding:12px 40px 12px 14px;border-radius:12px;white-space:pre-wrap;max-height:45vh;overflow:auto;box-shadow:0 10px 30px rgba(0,0,0,.5)';
      var x=document.createElement('button');x.textContent='\u2715';x.setAttribute('aria-label','Fermer');x.style.cssText='position:absolute;top:6px;right:8px;background:none;border:0;color:#fff;font-size:18px';x.onclick=function(){box.style.display='none'};
      box.appendChild(x);box.appendChild(document.createTextNode('Le site a rencontré une erreur. Fais une capture et envoie-la à Claude.\n'+navigator.userAgent+'\n'));
      (document.body||document.documentElement).appendChild(box)}
    box.style.display='';box.appendChild(document.createTextNode('\n\u2022 '+msg));
  }catch(e){}}
  window.addEventListener('error',function(e){if(e.target&&e.target!==window){return}show((e.message||'Erreur')+' (ligne '+(e.lineno||'?')+':'+(e.colno||'?')+')')},true);
  window.addEventListener('unhandledrejection',function(e){var r=e.reason,m=r&&(r.message||r.name)||String(r);if(/abort|NotAllowed|NotSupported|play\(\)|network|Load failed|Failed to fetch/i.test(m))return;show('Promesse : '+m)});
  window.addEventListener('load',function(){setTimeout(function(){if(!window.__bsReady)show('Le programme du site ne s\'est pas lancé.')},4000)});
})();
</script>
'''
ASPECT='''
@supports not (aspect-ratio:1){
 .tile .ph{height:0;padding-top:150%}.tile .ph>*{position:absolute;top:0;left:0}
 .av{height:clamp(56px,6vw,86px)}
 .dvd{height:0;padding-top:171.95%}
}
'''
def main():
    s=open(os.path.join(ROOT,'src','index.html'),encoding='utf-8').read()
    s=re.sub(r'(<style>)(.*?)(</style>)',lambda m:m.group(1)+css_fix(m.group(2))+m.group(3),s,flags=re.S)
    s=re.sub(r'(<script>)(.*?)(</script>)',lambda m:m.group(1)+esb(m.group(2)+'\nwindow.__bsReady=true;\n','js')+m.group(3),s,flags=re.S)
    s=s.replace('</style>',ASPECT+'</style>',1)
    i=s.index('<style>');s=s[:i]+GUARD+s[i:]
    s='<!-- Fichier généré par tools/build.py à partir de src/index.html : modifier src/index.html -->\n'+s
    open(os.path.join(ROOT,'index.html'),'w',encoding='utf-8').write(s)
    print('index.html construit',len(s),'octets')
main()
