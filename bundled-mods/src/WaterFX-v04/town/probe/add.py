"""add.py cut "marks" ... : add mark lines to a scene (| between lines)"""
import sys
L=open('marks.txt').read().split('\n')
for c,m in zip(sys.argv[1::2],sys.argv[2::2]):
    i=[k for k,l in enumerate(L) if l.split()[:1]==[c]][0]; L[i+1:i+1]=m.split('|')
open('marks.txt','w').write('\n'.join(L))
