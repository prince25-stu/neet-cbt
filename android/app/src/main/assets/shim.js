/* Be Phaedra Android app: runs before the page's own code. It makes the page's browser-only features work in
   the app — saving files (blob: downloads and navigator.share go to the app), full screen (the app handles it)
   and screen rotation lock — so the site itself needs no app-specific code. */
(function(){
  if(window.__bpShim||!window.BPApp)return;window.__bpShim=1;
  const B=window.BPApp,CH=3*256*1024; // bytes per chunk (a multiple of 3 keeps base64 chunks independent)
  async function send(blob,name,how){
    const id=B.fileBegin(name||'file',blob.type||'');
    for(let i=0;i<blob.size;i+=CH){const u=new Uint8Array(await blob.slice(i,i+CH).arrayBuffer());let s='';
      for(let j=0;j<u.length;j+=0x8000)s+=String.fromCharCode.apply(null,u.subarray(j,j+0x8000));B.fileChunk(id,btoa(s))}
    const err=B.fileEnd(id,how);if(err)throw new Error(err)}
  window.BPAppSend=send;
  // <a download href="blob:…">.click()
  const aclick=HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click=function(){
    if(this.hasAttribute('download')&&/^(blob|data):/.test(this.href)){const name=this.getAttribute('download')||'file',href=this.href;
      fetch(href).then(r=>r.blob()).then(b=>send(b,name,'save')).catch(e=>alert('Save nahi hua: '+e.message));return}
    return aclick.call(this)};
  // Web Share with files → the Android share sheet (Drive, WhatsApp, …)
  navigator.canShare=d=>!!(d&&d.files&&d.files.length);
  navigator.share=async d=>{if(!d||!d.files||!d.files.length)throw new DOMException('Nothing to share','AbortError');const f=d.files[0];await send(f,f.name,'share')};
  // full screen: the app already runs full screen on tablets; report success so the page does not keep asking
  Element.prototype.requestFullscreen=function(){return Promise.resolve()};
  Document.prototype.exitFullscreen=function(){return Promise.resolve()};
  try{Object.defineProperty(Document.prototype,'fullscreenElement',{get(){return B.isTablet()?document.documentElement:null},configurable:true})}catch(_){}
  // rotation lock (ink notes' Portrait: On)
  try{if(screen.orientation){screen.orientation.lock=o=>{B.lockOrientation(String(o||''));return Promise.resolve()};screen.orientation.unlock=()=>B.lockOrientation('')}}catch(_){}
  // the strips behind the phone's status / navigation bars follow the page's theme-color (light / dark mode)
  function bar(){const m=document.querySelector('meta[name=theme-color]');if(m&&m.content&&B.setBarColor)B.setBarColor(m.content)}
  function watch(){bar();const m=document.querySelector('meta[name=theme-color]');if(m)new MutationObserver(bar).observe(m,{attributes:true});
    else new MutationObserver((_,o)=>{if(document.querySelector('meta[name=theme-color]')){o.disconnect();watch()}}).observe(document.documentElement,{childList:true,subtree:true})}
  if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',watch);else watch();
  // the back button closes an open dialog first
  window.bpBack=function(){const m=document.getElementById('modal');if(m&&!m.hidden){document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}));return true}return false};
})();
