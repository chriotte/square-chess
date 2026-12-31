# Synthetic scoresheet cells: SAN-like strings drawn from EMNIST glyphs, then normalised exactly as
# the app does (ink box -> height 32, left-aligned in 32x128).
import numpy as np, cv2, random
ALPHABET = "ABCDEFGHKNQROX12345678+#=-"   # class index = position + 1 (0 = CTC blank)
H, W = 32, 128
FILES="ABCDEFGH"; RANKS="12345678"; PIECES="KQRBN"

def san():
    r=random.random()
    sq=lambda: random.choice(FILES)+random.choice(RANKS)
    if r<0.06: s=random.choice(["O-O","O-O-O","O-O","OO","O-O-O"])
    elif r<0.09: s=random.choice(FILES)+random.choice("18")+random.choice(["=",""])+random.choice("QRBN")
    elif r<0.13:
        s=random.choice(["",random.choice(PIECES)])+sq()+random.choice(["-","X",""])+sq()
    elif r<0.21:
        s="".join(random.choice(ALPHABET[:-4]) for _ in range(random.randint(1,6)))
    elif r<0.50:
        k=random.random()
        if k<0.6: s=sq()
        elif k<0.85: s="X"+sq()
        else: s=random.choice(FILES)+random.choice(["X",""])+sq()
    else:
        p=random.choice("KQRBNNBBRQ")
        d=random.choice(FILES+RANKS) if random.random()<0.08 else ""
        s=p+d+("X" if random.random()<0.3 else "")+sq()
    r=random.random()
    if r<0.15: s+="+"
    elif r<0.18: s+="#"
    elif r<0.20: s+="++"
    return s

class Bank:
    def __init__(s,path):
        arr=np.load(path,allow_pickle=True)
        s.by={}
        s.upper={}
        for raw,cls,img in arr:
            s.by.setdefault(cls,[]).append(img)
            if not raw.islower(): s.upper.setdefault(cls,[]).append(img)
        s.caps=True
    def glyph(s,c):
        src=s.upper if s.caps else s.by
        if c in src: return src[c][random.randrange(len(src[c]))].astype(np.float32)/255
        return stroke_glyph(c)

def stroke_glyph(c):
    n=48; im=np.zeros((n,n),np.float32); t=random.randint(3,7)
    j=lambda v: int(v+random.uniform(-5,5))
    if c=="+":
        cv2.line(im,(j(8),j(24)),(j(40),j(24)),1,t); cv2.line(im,(j(24),j(6)),(j(24),j(42)),1,t)
    elif c=="#":
        for y in (17,31): cv2.line(im,(j(6),j(y)),(j(42),j(y)),1,t)
        for x in (17,31): cv2.line(im,(j(x+4),j(6)),(j(x-4),j(42)),1,t)
    elif c=="=":
        for y in (18,30): cv2.line(im,(j(8),j(y)),(j(40),j(y)),1,t)
    elif c=="-": cv2.line(im,(j(8),j(24)),(j(40),j(24)),1,t)
    im=cv2.GaussianBlur(im,(3,3),0)
    ys,xs=np.nonzero(im>0.15)
    return im[ys.min():ys.max()+1,xs.min():xs.max()+1]

SMALL={"+":0.65,"#":0.8,"=":0.45,"-":0.12}
def render(bank,text):
    ch=random.randint(34,60)   # letter height in px on a large canvas
    canvas=np.zeros((ch*3,ch*(len(text)+2)*2),np.float32)
    x=random.randint(5,ch); base=int(ch*2)
    slant=random.uniform(-0.25,0.25); thick=random.choice([-2,-1,0,0,0,1,1,2])
    for c in text:
        g=bank.glyph(c)
        hh=ch*random.uniform(0.85,1.12)
        if c in SMALL: hh=ch*SMALL[c]*random.uniform(0.8,1.25)
        if c=="-": hh=max(hh,4)
        ww=max(3,g.shape[1]*(hh/g.shape[0])*random.uniform(0.75,1.25))
        if c in "1": ww=min(ww,hh*random.uniform(0.15,0.45))
        g=cv2.resize(g,(int(ww),int(max(3,hh))),interpolation=cv2.INTER_AREA)
        # shear/rotate
        a=random.uniform(-7,7); M=cv2.getRotationMatrix2D((g.shape[1]/2,g.shape[0]/2),a,1); M[0,1]+=slant
        pad=int(g.shape[0]*0.4)+4
        g=cv2.copyMakeBorder(g,pad,pad,pad,pad,cv2.BORDER_CONSTANT,0)
        M[0,2]+=pad*0+(-slant*g.shape[0]/2)
        g=cv2.warpAffine(g,M,(g.shape[1],g.shape[0]))
        ys,xs=np.nonzero(g>0.1)
        if len(ys)==0: continue
        g=g[ys.min():ys.max()+1,xs.min():xs.max()+1]
        y0=base-g.shape[0]+random.randint(-3,3)
        if c in "+=-": y0=base-int(ch*0.5)-g.shape[0]//2+random.randint(-4,4)
        if c=="#": y0=base-g.shape[0]+random.randint(-4,2)
        if x+g.shape[1]>=canvas.shape[1]: break
        region=canvas[y0:y0+g.shape[0],x:x+g.shape[1]]
        np.maximum(region,g[:region.shape[0],:region.shape[1]],out=region)
        x+=g.shape[1]+int(ch*random.uniform(-0.08,0.35))
    if thick:
        k=np.ones((2,2),np.uint8)
        for _ in range(abs(thick)):
            canvas=cv2.dilate(canvas,k) if thick>0 else cv2.erode(canvas,k)
    # distractors
    ys,xs=np.nonzero(canvas>0.2)
    if len(ys)==0: return canvas
    y0,y1,x0,x1=ys.min(),ys.max(),xs.min(),xs.max()
    if random.random()<0.35:   # dotted baseline left over
        yy=y1+random.randint(-6,6); step=random.randint(5,9)
        for xx in range(max(0,x0-random.randint(0,30)),min(canvas.shape[1]-2,x1+random.randint(0,30)),step):
            cv2.circle(canvas,(xx,min(canvas.shape[0]-2,yy)),random.randint(1,2),random.uniform(0.4,1),-1)
    if random.random()<0.2:    # speck
        for _ in range(random.randint(1,3)):
            cv2.circle(canvas,(random.randint(x0,x1),random.randint(y0,y1)),random.randint(1,2),1,-1)
    return canvas

def normalise(ink):
    """Same as the app's ScoresheetImage.normalise: ink in [0,1], crop to the ink box, height 24 in a 32 row,
    left-aligned with a 2 px margin, width capped at 124 (squashed if wider)."""
    ys,xs=np.nonzero(ink>0.25)
    out=np.zeros((H,W),np.float32)
    if len(ys)==0: return out
    c=ink[ys.min():ys.max()+1,xs.min():xs.max()+1]
    h,w=c.shape; s=24.0/h; nw=max(1,int(round(w*s))); nw=min(nw,W-4)
    r=cv2.resize(c,(nw,24),interpolation=cv2.INTER_AREA)
    out[4:28,2:2+nw]=r
    return out

def sample(bank):
    t=san()
    bank.caps=random.random()<0.75
    img=render(bank,t)
    if random.random()<0.5: img=cv2.GaussianBlur(img,(3,3),random.uniform(0.3,1.2))
    img=img*random.uniform(0.6,1.0)+np.random.normal(0,random.uniform(0,0.05),img.shape).astype(np.float32)
    img=np.clip(img,0,1)
    # the app stretches ink contrast before normalising
    m=np.percentile(img[img>0.25],90) if (img>0.25).any() else 1
    img=np.clip(img/max(m,0.3),0,1)
    return normalise(img), t
