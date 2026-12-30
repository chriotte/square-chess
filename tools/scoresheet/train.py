"""Trains the scoresheet recogniser (app/src/dev/assets/scoresheet/reader.bin; packaged in the dev app only).

Everything here runs offline; the app itself never trains or sends anything.

  1. Download EMNIST (gzip.zip from https://biometrics.nist.gov/cs_links/EMNIST/gzip.zip) and unzip the
     emnist-byclass-* files into a folder.
  2. python glyphs.py <that folder> glyphs.npy      (letters and digits a scoresheet uses, cropped)
  3. python train.py 25000 model.pt                 (CTC training on synthetic boxes, CPU, about 1.5 h)
  4. python export.py model.pt reader.bin           (folds batch norm, int8 weights, for ScoresheetReader.kt)

Needs PyTorch, NumPy, Pillow and OpenCV (opencv-python-headless). Run from this folder.
No real scoresheets are used for training: every box is drawn from EMNIST glyphs (synth.py).
"""
import sys,os,time,random,numpy as np,torch
sys.path.insert(0,os.path.dirname(__file__))
from synth import *; from model import Net,NC
torch.set_num_threads(4)
class DS(torch.utils.data.IterableDataset):
    def __iter__(s):
        w=torch.utils.data.get_worker_info(); seed=(w.id if w else 0)*7919+int(time.time()*1000)%100000
        random.seed(seed); np.random.seed(seed%2**32)
        b=Bank('glyphs.npy')
        while True:
            im,t=sample(b); yield torch.from_numpy(im)[None], t
def collate(batch):
    ims=torch.stack([b[0] for b in batch]); ts=[b[1] for b in batch]
    tg=torch.tensor([ALPHABET.index(c)+1 for t in ts for c in t]); ln=torch.tensor([len(t) for t in ts])
    return ims,tg,ln,ts
def greedy(lp):
    out=[]
    for seq in lp.argmax(1).tolist():
        s=[];prev=0
        for k in seq:
            if k!=prev and k!=0: s.append(ALPHABET[k-1])
            prev=k
        out.append("".join(s))
    return out
if __name__=="__main__":
    steps=int(sys.argv[1]); out=sys.argv[2]
    net=Net(); 
    if len(sys.argv)>3: net.load_state_dict(torch.load(sys.argv[3]))
    opt=torch.optim.AdamW(net.parameters(),2e-3,weight_decay=1e-4)
    sched=torch.optim.lr_scheduler.OneCycleLR(opt,2e-3,total_steps=steps,pct_start=0.05)
    dl=torch.utils.data.DataLoader(DS(),batch_size=96,num_workers=4,collate_fn=collate)
    ctc=torch.nn.CTCLoss(zero_infinity=True); t0=time.time(); ok=0;n=0
    for step,(x,tg,ln,ts) in enumerate(dl):
        if step>=steps: break
        net.train(); lp=net(x)
        loss=ctc(lp.permute(2,0,1),tg,torch.full((x.shape[0],),32,dtype=torch.long),ln)
        opt.zero_grad(); loss.backward(); torch.nn.utils.clip_grad_norm_(net.parameters(),5); opt.step(); sched.step()
        g=greedy(lp.detach()); ok+=sum(a==b for a,b in zip(g,ts)); n+=len(ts)
        if step%200==0:
            print(f"{step} loss {loss.item():.3f} acc {ok/max(n,1):.3f} {time.time()-t0:.0f}s",flush=True); ok=n=0
            torch.save(net.state_dict(),out)
    torch.save(net.state_dict(),out)
