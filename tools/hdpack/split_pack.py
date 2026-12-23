"""Split a finished HD pack into zips by content, each under GitHub's 2 GiB limit.

Usage: python split_pack.py <pack folder> <output folder>

Every zip holds the same Dragoon4K folder layout, so they can be unpacked over
each other in any order. A missing zip only leaves the original art in place.
"""
import sys, zipfile
from pathlib import Path

LIMIT = 2 * 1024 ** 3 - 16 * 1024 ** 2
SHARED = ('TitleBackground-4K', 'EndinessScenery', 'FieldProps', 'LegacyUI', 'SelesDart',
          'SelesResidents', 'FletzResidents', 'DonauResidents', 'ArenaHD')
LATER = ('Discs2-4NPCs',)


def parts(root):
  packs = {p.stem: p for p in (root / 'Packs').glob('*.zip')}
  shared = sorted((root / 'ArenaHD').rglob('*.png')) + [packs.pop(n) for n in SHARED]
  later = [packs.pop(n) for n in LATER]
  disc1 = sorted((root / 'Disc1-4K').glob('*.zip')) + sorted(packs.values())
  scenes = sorted((root / 'Discs2-4-4K').glob('*.zip'))

  # The characters are one large file, so the scenes are balanced around it
  half = (sum(p.stat().st_size for p in later + scenes)) // 2
  a, size = list(later), sum(p.stat().st_size for p in later)
  while scenes and size + scenes[0].stat().st_size <= half:
    size += scenes[0].stat().st_size
    a.append(scenes.pop(0))
  return {'1-Characters-and-shared': shared, '2-Disc-1': disc1, '3-Discs-2-4-part-1': a, '4-Discs-2-4-part-2': scenes}


def main():
  root, out = Path(sys.argv[1]), Path(sys.argv[2])
  out.mkdir(parents=True, exist_ok=True)
  groups = parts(root)
  everything = [p for p in root.rglob('*') if p.is_file()]
  listed = [p for files in groups.values() for p in files]
  if sorted(everything) != sorted(listed):
    sys.exit(f'Files not covered: {sorted(set(everything) ^ set(listed))[:5]}')

  for name, files in groups.items():
    target = out / f'Limitless-Dragoon-2K-{name}.zip'
    with zipfile.ZipFile(target, 'w', zipfile.ZIP_STORED) as z:
      for p in files:
        z.write(p, 'Dragoon4K/' + p.relative_to(root).as_posix())
    size = target.stat().st_size
    print(f'{target.name}: {len(files)} files, {size / 1024 ** 3:.2f} GiB{"  TOO BIG" if size > LIMIT else ""}', flush=True)


if __name__ == '__main__':
  main()
