// Builds daily-test.html: one self-contained file with pdf.js and its worker inlined,
// so it runs offline from anywhere (even opened straight from the file system).
// Usage: node tools/build-standalone.js
const fs=require('fs'),path=require('path');
const root=path.join(__dirname,'..');
const read=f=>fs.readFileSync(path.join(root,f),'utf8');
const html=read('index.html'),lib=read('pdf.min.js'),worker=read('pdf.worker.min.js'),tl=read('tlock.min.js');
for(const [n,src] of [['pdf.min.js',lib],['pdf.worker.min.js',worker],['tlock.min.js',tl]])if(/<\/script/i.test(src))throw new Error(n+' contains </script');
const tag='<script src="pdf.min.js"></script>';
if(!html.includes(tag))throw new Error('pdf.js script tag not found in index.html');
const tlTag='<script src="tlock.min.js"></script>';if(!html.includes(tlTag))throw new Error('tlock script tag not found in index.html');
const out=html
  .replace(/<link rel="manifest"[^>]*>\n/,'')
  .replace(/<link rel="(?:icon|apple-touch-icon)"[^>]*>\n/g,'')
  .replace('<title>','<link rel="icon" href="data:image/svg+xml,'+encodeURIComponent(read('tools/logo.svg').trim())+'">\n<title>')
  .replace(tag,()=>'<script type="text/plain" id="pdfjs-worker">'+worker+'</script>\n<script>'+lib+'</script>')
  .replace(tlTag,()=>'<script>'+tl+'</script>');
fs.writeFileSync(path.join(root,'daily-test.html'),out);
console.log('daily-test.html',(out.length/1024/1024).toFixed(2),'MB');
