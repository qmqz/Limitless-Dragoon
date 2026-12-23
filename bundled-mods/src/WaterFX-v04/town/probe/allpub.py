import re,glob,subprocess,sys,zipfile,os
z=zipfile.ZipFile('WaterFX-v04.jar').read('seraphim/water/town/areas.txt').decode()
cuts=[int(l.split()[0]) for l in z.splitlines() if l.strip() and l[0].isdigit()]
t=''.join(open(f,encoding='utf-8',errors='ignore').read() for f in glob.glob(r'C:/Users/Seraphim/.claude/projects/C--Users-Seraphim-Desktop-legend-of-dragoon-modding-Severed-Chains-Source/**/*.jsonl',recursive=True))
sp={}
for m in re.findall(r'\b(\d+:\d+:-?\d+:(?:68,88|200,220|400,420))\b',t): sp.setdefault(int(m.split(':')[0]),[]).append(m)
L=[max(sp[c],key=lambda m:(sp[c].count(m))) if c in sp else f'{c}:0:0:68,88' for c in cuts]
print(len(L),'no earlier spec:',[c for c in cuts if c not in sp])
N=5; G=[L[i::N] for i in range(N)]
subprocess.run([sys.executable,'run.py']+[f'togglepubwetall{i}='+';'.join(g) for i,g in enumerate(G)],env={**os.environ,'N':'5','T':'150'},stdout=open('allpub.log','w'))
