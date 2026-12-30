# Writes the recogniser for the app (python export.py model.pt reader.bin [boxes.npy reference.txt]): batch norm folded into the convolutions, weights as int8 with
# one scale per output channel. Also writes a reference input/output pair for the Kotlin test.
import sys,os,struct,numpy as np,torch
sys.path.insert(0,os.path.dirname(__file__))
from model import Net
net=Net(); net.load_state_dict(torch.load(sys.argv[1])); net.eval()
def fold(seq):
    conv,bn=seq[0],seq[1]
    w=conv.weight.detach().numpy(); g=(bn.weight/torch.sqrt(bn.running_var+bn.eps)).detach().numpy()
    b=(bn.bias-bn.running_mean*bn.weight/torch.sqrt(bn.running_var+bn.eps)).detach().numpy()
    return w*g[:,None,None,None], b
layers=[fold(net.c1),fold(net.c2),fold(net.c3),fold(net.c4)]
for c in (net.d1,net.d2,net.out):
    w=c.weight.detach().numpy(); layers.append((w[:,:,None,:],c.bias.detach().numpy()))
out=bytearray(b"SSR1"); out+=struct.pack("<i",len(layers))
q_layers=[]
for w,b in layers:
    o,i,kh,kw=w.shape
    flat=w.reshape(o,-1); sc=np.abs(flat).max(1)/127+1e-12
    q=np.clip(np.round(flat/sc[:,None]),-127,127).astype(np.int8)
    out+=struct.pack("<4i",o,i,kh,kw); out+=sc.astype("<f4").tobytes(); out+=q.tobytes(); out+=b.astype("<f4").tobytes()
    q_layers.append(((q*sc[:,None]).reshape(w.shape),b))
open(sys.argv[2],"wb").write(out); print(len(out),"bytes")
# quantised forward in numpy, to compare with torch
def conv2d(x,w,b):
    c,h,wd=x.shape; o,i,kh,kw=w.shape; ph,pw=kh//2,kw//2
    xp=np.pad(x,((0,0),(ph,ph),(pw,pw))); y=np.zeros((o,h,wd))
    for dy in range(kh):
        for dx in range(kw):
            y+=np.tensordot(w[:,:,dy,dx],xp[:,dy:dy+h,dx:dx+wd],axes=(1,0))
    return y+b[:,None,None]
def pool(x,ph,pw): c,h,w=x.shape; return x.reshape(c,h//ph,ph,w//pw,pw).max((2,4))
def fwd(img):
    x=img[None].astype(float)
    for k,(ph,pw) in enumerate([(2,2),(2,2),(2,1),(2,1)]):
        x=pool(np.maximum(conv2d(x,*q_layers[k]),0),ph,pw)
    c,h,w=x.shape; x=x.reshape(c*h,1,w)
    x=np.maximum(conv2d(x,*q_layers[4]),0); x=np.maximum(conv2d(x,*q_layers[5]),0); x=conv2d(x,*q_layers[6])[:,0,:]
    x=x-x.max(0); return (x-np.log(np.exp(x).sum(0))).T
if len(sys.argv)>3:
    cells=np.load(sys.argv[3])
    with torch.no_grad(): ref=net(torch.from_numpy(cells).float()[:,None]).permute(0,2,1).numpy()
    agree=0
    for k in range(len(cells)):
        q=fwd(cells[k]); agree+=(q.argmax(1)==ref[k].argmax(1)).all()
    print("quantised frames agree on",agree,"of",len(cells),"boxes")
    # reference pair for the Kotlin unit test: synthetic box (no real writing)
    np.random.seed(1); img=np.zeros((32,128),np.float32); img[6:26,10:14]=1; img[6:10,10:30]=1; img[14:18,10:26]=1
    r=fwd(img)
    with open(sys.argv[4],"w") as f:
        f.write(" ".join(f"{v:.6f}" for v in img.ravel())+"\n")
        f.write(" ".join(f"{v:.5f}" for v in r.ravel())+"\n")
