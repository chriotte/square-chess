import torch, torch.nn as nn
from synth import ALPHABET
NC=len(ALPHABET)+1
def cbr(i,o): return nn.Sequential(nn.Conv2d(i,o,3,padding=1,bias=False),nn.BatchNorm2d(o),nn.ReLU())
class Net(nn.Module):
    def __init__(s):
        super().__init__()
        s.c1=cbr(1,16); s.c2=cbr(16,32); s.c3=cbr(32,64); s.c4=cbr(64,96)
        s.p=nn.MaxPool2d(2); s.ph=nn.MaxPool2d((2,1))
        s.d1=nn.Conv1d(192,128,3,padding=1); s.d2=nn.Conv1d(128,128,3,padding=1)
        s.drop=nn.Dropout(0.15); s.out=nn.Conv1d(128,NC,1)
    def forward(s,x):              # x: B,1,32,128 -> B,NC,32 (log-probs over T=32 columns)
        x=s.p(s.c1(x)); x=s.p(s.c2(x)); x=s.ph(s.c3(x)); x=s.ph(s.c4(x))
        b,c,h,w=x.shape; x=x.reshape(b,c*h,w)
        x=torch.relu(s.d1(x)); x=s.drop(torch.relu(s.d2(x)))
        return torch.log_softmax(s.out(x),1)
