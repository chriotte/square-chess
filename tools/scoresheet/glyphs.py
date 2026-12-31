# Extract EMNIST byclass glyphs we need, cropped to their ink box, grouped by output class.
import gzip, numpy as np, sys
D=sys.argv[1]
def load(kind):
    with gzip.open(f"{D}/emnist-byclass-{kind}-images-idx3-ubyte.gz") as f: im=np.frombuffer(f.read(),np.uint8,offset=16).reshape(-1,28,28)
    with gzip.open(f"{D}/emnist-byclass-{kind}-labels-idx1-ubyte.gz") as f: lb=np.frombuffer(f.read(),np.uint8,offset=8)
    return im.transpose(0,2,1),lb
chars="0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
want={}
for c in "012345678": want[c]=c if c!="0" else "O"
for c in "ABCDEFGHKNOQRX": want[c]=c
for c in "abcdefghx": want[c]=c.upper()
# lowercase o is unlikely; distractors kept out
out={}
for kind in ("train","test"):
    im,lb=load(kind)
    for i,(g,l) in enumerate(zip(im,lb)):
        ch=chars[l]
        if ch not in want: continue
        key=(ch, want[ch])
        lst=out.setdefault(key,[])
        if len(lst)>=4000: continue
        ys,xs=np.nonzero(g>40)
        if len(ys)==0: continue
        lst.append(g[ys.min():ys.max()+1, xs.min():xs.max()+1].copy())
np.save(sys.argv[2], np.array([(k[0],k[1],v) for k,vs in out.items() for v in vs], dtype=object), allow_pickle=True)
print({k:len(v) for k,v in out.items()})
