"""Take the original game's pixels out of the arena data the app ships.

Usage: python strip_arenas.py <game files folder> <arena data with tim and uv> <output folder>

Every texel of the arena data holds a palette index, the palette it uses, its colour and four edge
flags. The index and the colour come from the disc, so the app fills them in from the player's own
files. Texels the mod changed keep their values: bit 30 marks an index, bit 31 a colour. The rows
from 240 down hold the mod's own tables, where only the disc's index is taken out.
"""
import struct, sys
from pathlib import Path

TABLES = 240 * 256


def original(files, stage):
  tim = (files / f'SECT/DRGN0.BIN/{2497 + stage}/2').read_bytes()
  words = struct.unpack('<16384H', tim[2080:32800] + tim[20:2068])
  palettes = struct.unpack('<1024H', tim[20:2068])
  return [words[i >> 2] >> (i & 3) * 4 & 15 for i in range(65536)], palettes


def fill(kept, indices, palettes):
  out = []
  for v, index in zip(kept[:TABLES], indices):
    if v < 1 << 30:
      out.append(v | index | palettes[(v >> 4 & 63) * 16 + index] << 10)
    else:
      index = v & 15 if v >> 30 & 1 else index
      colour = v >> 10 & 0xffff if v >> 31 else palettes[(v >> 4 & 63) * 16 + index]
      out.append(v & 0x3c0003f0 | index | colour << 10)
  return out + [v ^ index for v, index in zip(kept[TABLES:], indices[TABLES:])]


def main():
  files, source, target = map(Path, sys.argv[1:])
  target.mkdir(parents=True, exist_ok=True)
  texels = changed = 0
  for path in sorted((source / 'uv').iterdir(), key=lambda p: int(p.name)):
    indices, palettes = original(files, int(path.name))
    full = struct.unpack('>65536I', path.read_bytes())
    kept = []
    for v, index in zip(full[:TABLES], indices):
      if v >> 30:
        sys.exit(f'Arena {path.name} uses the flag bits')
      k = v & 0x3c0003f0
      if v & 15 != index:
        k |= 1 << 30 | v & 15
      if v >> 10 & 0xffff != palettes[(v >> 4 & 63) * 16 + (v & 15)]:
        k |= 1 << 31 | v & 0x3fffc00
      changed += k >> 30 != 0
      kept.append(k)
    kept += [v ^ index for v, index in zip(full[TABLES:], indices[TABLES:])]
    if fill(kept, indices, palettes) != list(full):
      sys.exit(f'Arena {path.name} does not come back the same')
    texels += len(full)
    (target / path.name).write_bytes(struct.pack('>65536I', *kept))
  print(f'{changed} of {texels} texels keep their own values')


if __name__ == '__main__':
  main()
