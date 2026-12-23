"""python lay.py full|pub : every scene, old overlay shown then hidden"""
import re,subprocess,sys,os,zipfile
kind=sys.argv[1]
log=open('allpub.log').read()
src=open('allpub.py').read().split("N=5;")[0]
exec(src)
N=5; G=[L[i::N] for i in range(N)]
subprocess.run([sys.executable,'run.py']+[f'{kind}layall{i}='+';'.join(g) for i,g in enumerate(G)],env={**os.environ,'N':'5','T':'200'},stdout=open(f'lay{kind}.log','w'))
