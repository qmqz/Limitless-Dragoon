import sys,re
def blocks(p):
    B=[];
    for l in open(p):
        if re.match(r'\d+( |$)',l.strip()) : B.append([l.split()[0],l])
        elif B and not l.startswith('#'): B[-1][1]+=l
        else: B.append(['#',l])
    return B
F=dict(blocks(sys.argv[1])); B=blocks('marks.txt')
open('marks.txt','w').write(''.join((F.pop(k) if k in F else t).rstrip('\n')+'\n' for k,t in B)); assert not F,F
