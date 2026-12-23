"""List the native macOS libraries inside a folder of jars and check their processor type.
python natives.py <libs folder> <arm64|x86_64>"""
import struct, sys, zipfile
from pathlib import Path
CPU = {0x0100000C: 'arm64', 0x01000007: 'x86_64'}
def archs(b):
    if b[:4] == b'\xcf\xfa\xed\xfe': return [CPU.get(struct.unpack('<I', b[4:8])[0], '?')]
    if b[:4] == b'\xca\xfe\xba\xbe':
        n = struct.unpack('>I', b[4:8])[0]
        return [CPU.get(struct.unpack('>I', b[8+20*i:12+20*i])[0], '?') for i in range(n)]
    return []
want, bad = sys.argv[2], 0
for jar in sorted(Path(sys.argv[1]).glob('*.jar')):
    found, others = {}, 0
    with zipfile.ZipFile(jar) as z:
        for n in z.namelist():
            if n.endswith(('.dylib', '.jnilib')): found[n] = archs(z.read(n))
            elif n.endswith(('.so', '.dll')): others += 1
    if not found:
        if others: print(f'NONE {jar.name}: only libraries for other systems')
        continue
    good = [n for n, a in found.items() if want in a]
    bad += not good
    print(f"{'ok  ' if good else 'MISS'} {jar.name}: {len(good)} of {len(found)} for {want}")
sys.exit(bad > 0)
