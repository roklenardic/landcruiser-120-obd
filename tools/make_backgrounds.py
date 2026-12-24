"""Generates the dark 2:1 car-screen backgrounds in backgrounds/. Run: python3 tools/make_backgrounds.py"""
import numpy as np, random, math, os
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageFont
ROOT=Path(__file__).resolve().parent.parent
OUT=str(ROOT/'backgrounds'); os.makedirs(OUT,exist_ok=True); W,H=2400,1200
rng=np.random.default_rng(7); random.seed(7)
NAVY=(15,31,42); ORANGE=(255,107,0)
yy,xx=np.mgrid[0:H,0:W].astype(np.float32)

def _unused_smooth_noise(scale, octaves=4, seed=0):
    r=np.random.default_rng(seed); f=np.zeros((H,W),np.float32); amp=1.0
    for o in range(octaves):
        s=max(2,int(W/scale*2**o)); g=r.random((s//2+2,s+2)).astype(np.float32)
        im=Image.fromarray((g*255).astype(np.uint8)).resize((W,H),Image.BICUBIC)
        f+=amp*np.asarray(im,np.float32)/255; amp*=0.5
    f-=f.min(); return f/f.max()

def save(arr,name):
    Image.fromarray(np.clip(arr,0,255).astype(np.uint8)).save(f'{OUT}/{name}.jpg',quality=92)

# 1 Topographic contours
r=np.random.default_rng(3)
f=np.zeros((H,W),np.float32)
for _ in range(14):
    cx,cy=r.random()*W,r.random()*H; s=r.uniform(180,520); a=r.uniform(-1,1.4)
    f+=a*np.exp(-(((xx-cx)**2+(yy-cy)**2)/(2*s*s)))
f+=0.25*np.sin(xx/W*3.1+1)*np.cos(yy/H*2.3)
small=Image.fromarray((r.random((30,60))*255).astype(np.uint8)).resize((W,H),Image.BICUBIC).filter(ImageFilter.GaussianBlur(40))
f+=0.35*np.asarray(small,np.float32)/255
f=(f-f.min())/(f.max()-f.min())
v=f*30; frac=v-np.floor(v)
gy,gx=np.gradient(v); g=np.hypot(gx,gy)+1e-6
line=np.clip(1-(np.minimum(frac,1-frac)/g)/1.3,0,1)
a=line*np.where(np.round(v)%5==0,0.8,0.32)
base=np.array(NAVY,np.float32)*np.clip(1.15-0.5*np.hypot((xx-W*0.7)/W,(yy-H*0.35)/H),0.6,1.15)[...,None]
save(base*(1-a[...,None])+np.array(ORANGE,np.float32)*a[...,None],'01-topo-contours')

# 2 Night ridges
img=np.zeros((H,W,3),np.float32)
top=np.array([8,14,24],np.float32); bot=np.array([58,32,30],np.float32)
t=(yy/H)[...,None]; img[:]=top*(1-t)+bot*t
stars=rng.random((H,W))>0.9993
img[stars & (yy<H*0.6)]=[230,235,240]
im=Image.fromarray(img.astype(np.uint8)).filter(ImageFilter.GaussianBlur(0.6)); d=ImageDraw.Draw(im)
layers=[(0.50,(34,40,52),180,3),(0.60,(26,32,44),140,5),(0.72,(19,25,35),110,9),(0.85,(12,18,26),70,13)]
for base_y,c,amp,seed in layers:
    r=np.random.default_rng(seed); n=r.random(40); n=np.convolve(n,np.ones(3)/3,'same')
    xs=np.linspace(0,W,len(n)); pts=[(0,H)]+[(x,H*base_y-amp*(v-0.3)) for x,v in zip(xs,n)]+[(W,H)]
    d.polygon(pts,fill=c)
im.save(f'{OUT}/02-night-ridges.jpg',quality=92)

# 3 Carbon weave
c=12; u=(xx//c).astype(int); v=(yy//c).astype(int)
fx=(xx%c)/c; fy=(yy%c)/c
check=((u//2+v//2)%2==0)
shade=np.where(check, 0.5+0.5*np.cos((fx-0.5)*math.pi*1.6), 0.5+0.5*np.cos((fy-0.5)*math.pi*1.6))
g=18+shade*22
vign=1-0.55*np.hypot((xx-W/2)/W,(yy-H/2)/H)*1.6
g=g*np.clip(vign,0.4,1)
save(np.stack([g*0.9,g*0.97,g*1.08],-1),'03-carbon-weave')

# 4 Blueprint
im=Image.new('RGB',(W,H),(12,34,58)); d=ImageDraw.Draw(im)
for x in range(0,W,40): d.line([(x,0),(x,H)],fill=(20,48,78) if x%200 else (30,64,100),width=1 if x%200 else 2)
for y in range(0,H,40): d.line([(0,y),(W,y)],fill=(20,48,78) if y%200 else (30,64,100),width=1 if y%200 else 2)
cx,cy=int(W*0.78),int(H*0.62)
for r_ in (380,300,220): d.ellipse([cx-r_,cy-r_,cx+r_,cy+r_],outline=(70,120,170),width=2)
for k in range(0,41):
    ang=math.radians(225-k*270/40); r1=380; r2=350 if k%5 else 320
    d.line([(cx+r1*math.cos(ang),cy-r1*math.sin(ang)),(cx+r2*math.cos(ang),cy-r2*math.sin(ang))],fill=(110,160,210),width=3 if k%5==0 else 1)
d.line([(cx,cy),(cx+280*math.cos(math.radians(60)),cy-280*math.sin(math.radians(60)))],fill=(255,140,60),width=4)
d.ellipse([cx-14,cy-14,cx+14,cy+14],fill=(255,140,60))
d.line([(cx-420,cy+420),(cx+420,cy+420)],fill=(70,120,170),width=2)
im.save(f'{OUT}/04-blueprint-dial.jpg',quality=92)

# 5 CAN bus hex rain
font=ImageFont.truetype(str(ROOT/'app/src/main/res/font/jetbrains_mono_regular.ttf'),26)
im=Image.new('RGB',(W,H),(6,14,20)); d=ImageDraw.Draw(im)
frames=['7E8 04 61 0C 0D EA','7E8 03 61 05 7D','7E8 04 61 0B 61','7E8 10 19 61 AD 01 CD','7E8 21 02 35 00 00 FF','7E8 04 61 42 37 14','7E8 03 61 0D 36','7E0 02 21 0C','7E8 03 61 33 61','7E8 05 61 E6 20 0C 00']
y=10
while y<H:
    x=-random.randint(0,300)
    while x<W:
        s=random.choice(frames); b=random.random()
        colr=(255,107,0) if b>0.93 else (int(40+60*b),int(70+80*b),int(80+80*b))
        d.text((x,y),s,font=font,fill=colr); x+=int(font.getlength(s))+random.randint(40,140)
    y+=44
arr=np.asarray(im,np.float32); fade=np.clip(1-np.hypot((xx-W*0.3)/W,(yy-H*0.5)/H)*1.4,0.25,1)
save(arr*fade[...,None],'05-can-bus-hex')

# 6 Speed lines / dunes
img=np.zeros((H,W,3),np.float32); t=(xx/W)[...,None]
img[:]=np.array([14,22,32])*(1-t)+np.array([40,22,14])*t
im=Image.fromarray(img.astype(np.uint8)); d=ImageDraw.Draw(im,'RGBA')
for k in range(46):
    y0=H*0.15+k*22; amp=60+k*3; ph=k*0.35
    pts=[(x, y0+amp*math.sin(x/W*2.4*math.pi+ph)*0.6+40*math.sin(x/W*7+k)) for x in range(0,W+20,20)]
    a_=int(30+110*(k%7==0)); d.line(pts,fill=(255,107,0,a_) if k%7==0 else (120,150,170,38),width=3 if k%7==0 else 2)
im.save(f'{OUT}/06-flow-lines.jpg',quality=92)
