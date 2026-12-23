"""Takes the original game's data out of the HD party models.

usage: strip_models.py <unpacked game files> <folder with .model files> <output folder>

The models keep the texture layout of the original battle models. Runs of bytes that are the same as in the
player's own files are replaced by a reference to them, and HDParty.model() puts them back:
  int size, int crc32, byte files, UTF names, then runs of: byte file (255 = bytes follow), int offset, short length
"""
import struct, sys, zlib
from pathlib import Path

game, source, out = map(Path, sys.argv[1:])
SHORTEST = 6


FIELD = dict(Dart='DRGN21.BIN/41/0', Lavitz='DRGN21.BIN/26/99', Shana='DRGN21.BIN/26/66', Rose='DRGN21.BIN/38/99',
             Haschel='DRGN21.BIN/95/132', Albert='DRGN21.BIN/38/132', Meru='DRGN22.BIN/641/198',
             Kongol='DRGN22.BIN/428/297', Miranda='DRGN22.BIN/689/132')


def sources(name):
    """Battle model, field model and Dart holding his sword."""
    files = [f'characters/{name.lower()}/models/combat/32', 'SECT/' + FIELD[name]]
    if name == 'Dart': files.append('SECT/DRGN21.BIN/35/231')
    return [game / f for f in files]


for path in sorted(source.glob('*.model')):
    data = path.read_bytes()
    files = sources(path.stem)
    originals = [f.read_bytes() for f in files]
    seen = {}
    for n, original in enumerate(originals):
        for i in range(len(original) - SHORTEST + 1):
            seen.setdefault(original[i:i + SHORTEST], []).append((n, i))
    runs, literal, at = [], bytearray(), 0

    def flush():
        for i in range(0, len(literal), 65535):
            part = bytes(literal[i:i + 65535])
            runs.append(struct.pack('>BIH', 255, 0, len(part)) + part)
        literal.clear()

    copied = 0
    while at < len(data):
        best = 0
        for n, i in seen.get(data[at:at + SHORTEST], [])[:400]:
            original, length = originals[n], SHORTEST
            while length < 65535 and i + length < len(original) and at + length < len(data) and original[i + length] == data[at + length]: length += 1
            if length > best: best, where = length, (n, i)
        if best and any(data[at:at + best]):
            flush()
            runs.append(struct.pack('>BIH', *where, best))
            at += best
            copied += best
        else:
            literal.append(data[at])
            at += 1
    flush()
    names = b''.join(struct.pack('>H', len(s)) + s for s in (f.relative_to(game).as_posix().encode() for f in files))
    result = struct.pack('>IIB', len(data), zlib.crc32(data), len(files)) + names + b''.join(runs)

    (out / path.name).write_bytes(result)
    print(path.stem, len(data), 'bytes,', copied, 'from the discs,', len(result), 'written,', len(runs), 'runs')
