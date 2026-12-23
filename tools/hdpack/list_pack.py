"""Print the download list (android/src/main/res/raw/hd_art.txt) for finished pack zips.

Usage: python -I list_pack.py <base URL> <zip> [<zip> ...]

First line: the address the zips are under. Then one line per zip, in download order:
file name|size|path of its last entry|size of its last entry
"""
import sys, zipfile
from pathlib import Path


def line(path):
  with zipfile.ZipFile(path) as z:
    entries = sorted(z.infolist(), key=lambda i: i.header_offset)
  for e in entries:
    # The app writes entries straight to files, so only plain stored ones work
    if e.compress_type or e.flag_bits & 9 or e.file_size != e.compress_size or e.file_size >= 1 << 32:
      sys.exit(f'{path.name}: {e.filename} is not a plain stored entry')
    if not e.filename.startswith('Dragoon4K/') or '..' in e.filename or '|' in e.filename:
      sys.exit(f'{path.name}: {e.filename} has a bad name')
  print(f'{path.name}: {len(entries)} files, largest {max(e.file_size for e in entries)}', file=sys.stderr)
  return f'{path.name}|{path.stat().st_size}|{entries[-1].filename}|{entries[-1].file_size}'


def main():
  if len(sys.argv) < 3:
    sys.exit(__doc__)
  print('\n'.join([sys.argv[1].rstrip('/') + '/'] + [line(Path(p)) for p in sys.argv[2:]]))


main()
