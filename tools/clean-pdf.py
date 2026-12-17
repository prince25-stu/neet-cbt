"""Make a clean copy of a question PDF whose pages were assembled from clipped pieces of other
pages (pdf.js draws those wrongly and reads the hidden text). Each page becomes one sharp image
(rendered by MuPDF at the app's parse scale, 2.5x, in a small fixed palette that keeps the
green / black / red box colours) plus an invisible copy of the visible text, so the app's
parser finds the question numbers and "Answer: (x)" pills as usual.
Usage: python3 tools/clean-pdf.py in.pdf out.pdf   (needs pymupdf and Pillow)"""
import pymupdf,io,os,sys,re
gaps=[]
from PIL import Image
src=pymupdf.open(sys.argv[1])
cols=[(g,g,g) for g in (0,32,64,96,128,160,192,224,241,255)]
for c in [(23,163,74),(220,38,38),(0,115,51),(34,34,34),(68,68,68)]:
    for t in (1,.6,.3):cols.append(tuple(round(255-(255-v)*t) for v in c))
flat=[v for c in cols for v in c];flat+= [255]*(768-len(flat))
PAL=Image.new('P',(1,1));PAL.putpalette(flat);out=pymupdf.open();S=2.5
for p in src:
    W,H=p.rect.width,p.rect.height
    pix=p.get_pixmap(matrix=pymupdf.Matrix(S,S),alpha=False)
    rgb=Image.frombytes('RGB',(pix.width,pix.height),pix.samples);px=rgb.load()
    # a question box's answer pill can touch the "Set N" header bar below it: leave a thin white gap so they stay apart
    for b in p.get_text('dict')['blocks']:
        for l in b.get('lines',[]):
            if not re.match(r'^Set \d+$',''.join(sp['text'] for sp in l['spans']).strip()):continue
            x=int(pix.width*.62);y=int(l['bbox'][1]*S)-3
            while y>0 and sum(px[x,y])/3>110:y-=1
            while y>0 and sum(px[x,y-1])/3<=110:y-=1
            for yy in (y-1,y-2):
                for xx in range(pix.width):px[xx,yy]=(255,255,255)
            gaps.append((p.number+1,y))
    im=rgb.quantize(palette=PAL,dither=Image.Dither.NONE)
    buf=io.BytesIO();im.save(buf,'PNG',optimize=True)
    np_=out.new_page(width=W,height=H);x=np_.insert_image(np_.rect,stream=buf.getvalue())
    n=len(cols);hx=''.join('%02x%02x%02x'%c for c in cols)
    out.update_object(x,'<< /Type /XObject /Subtype /Image /Width %d /Height %d /ColorSpace [ /Indexed /DeviceRGB %d <%s> ] /BitsPerComponent 8 >>'%(im.width,im.height,n-1,hx))
    out.update_stream(x,im.tobytes(),compress=True)
    for b in p.get_text('dict')['blocks']:
        for l in b.get('lines',[]):
            for sp in l['spans']:
                t=sp['text']
                if not t.strip():continue
                try:np_.insert_text(sp['origin'],t,fontsize=sp['size'],fontname='helv',render_mode=3)
                except Exception as e:print('skip',repr(t),e)
for q in out:q.clean_contents()
out.save(sys.argv[2],garbage=4,deflate=True)
print(len(gaps),'header gaps;',os.path.getsize(sys.argv[2])//1024,'KB')
