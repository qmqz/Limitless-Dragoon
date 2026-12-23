"""Makes a new version of a mod jar: same files, with new classes and data and without the listed folder.

usage: rebuild_jar.py <old jar> <new jar> <folder with replacements, laid out like the jar> [<path to leave out>]
"""
import sys, zipfile
from pathlib import Path

old, new, folder = sys.argv[1:4]
drop = sys.argv[4] if len(sys.argv) > 4 else None
with zipfile.ZipFile(old) as source, zipfile.ZipFile(new, 'w') as out:
    for item in source.infolist():
        if drop and item.filename.startswith(drop): continue
        changed = Path(folder, item.filename)
        out.writestr(item, changed.read_bytes() if changed.is_file() else source.read(item), item.compress_type, 9)
