import sys, os, glob, subprocess, random
import numpy as np
SR=16000
kind,n=sys.argv[1],int(sys.argv[2]); random.seed(sys.argv[3]); rng=np.random.default_rng(5)
def load(p):
    b=subprocess.run(["ffmpeg","-loglevel","error","-i",p,"-ar","16000","-ac","1","-f","f32le","-"],check=True,capture_output=True).stdout
    return np.frombuffer(b,dtype=np.float32).copy()
room=lambda s: rng.normal(0,.0008,int(s*SR)).astype(np.float32)
os.makedirs("/tmp/s",exist_ok=True); L=[]
def add(a,ref):
    p="/tmp/s/%d.raw"%len(L); a.astype(np.float32).tofile(p); L.append("%d\t%s\t%s"%(len(L),p,ref))
if kind=="robot":
    T=["I will meet you at the station tomorrow morning. Please bring the blue folder with you. We can have lunch together after the meeting.",
       "Could you check whether the garden gate is still open? I think I left it that way this morning.",
       "The bus was late again, so I walked home and made some soup. It was too hot to eat."]
    A=[]
    for i,t in enumerate(T):
        subprocess.run(["espeak-ng","-v","en-us","-s","145","-w","/tmp/t.wav",t],check=True); A.append(load("/tmp/t.wav"))
    for i in range(n):
        j=0 if i%3 else random.choice([1,2]); a=A[j]; s=random.uniform(.3,2.4)
        x=a[int(s*SR):]; x=np.concatenate([x+room(len(x)/SR+1)[:len(x)],room(random.choice([.2,2]))]); add(x,T[j])
else:
    by={}
    for t in sorted(glob.glob("/tmp/libri/**/*.trans.txt",recursive=True)):
        for l in open(t):
            k,v=l.strip().split(" ",1); by.setdefault(k.split("-")[0],[]).append((os.path.join(os.path.dirname(t),k+".flac"),v))
    sp=sorted(by)
    for i in range(n):
        u=by[random.choice(sp)]; j=random.randrange(len(u)); parts=[];ref=[];d=0; want=45 if kind=="long" else random.uniform(4,14)
        while d<want:
            a=load(u[j%len(u)][0])
            if not parts: a=a[int(random.uniform(0,min(2.5,len(a)/SR/3))*SR):]
            parts+=[a,room(random.choice([.05,.3,.8,2]))]; ref.append(u[j%len(u)][1]); d+=len(a)/SR; j+=1
        add(np.concatenate(parts),". ".join(ref))
open("/tmp/list","w").write("\n".join(L)+"\n")
