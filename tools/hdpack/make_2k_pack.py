"""Build the 2K HD pack for phones from the full HD pack.

Usage: python make_2k_pack.py <game folder> <output folder> [--only TEXT] [--jobs N]

The output has the same folders and file names as the full pack, so the app
reads either one. Scenes, the title, the world map and arena skies are reduced
to exactly half size. Character, prop and menu sheets are at most 2K already
and are copied byte for byte.

Transparency rules (the reason a normal image resizer can't be used):
- The game treats alpha 0 as "opaque" (it is the PS1 translucency flag). Only a
  pixel that is 0 in all four channels is a hole. Colour under alpha 0 is art.
- So holes are found by (0, 0, 0, 0), colour is averaged from art pixels only,
  and alpha keeps its flag value instead of being blended.
- Scene foregrounds are cut from their background. They are cut from the reduced
  background again so that the two line up exactly, with no visible seams.
"""
import argparse, io, os, sys, time, zipfile
from multiprocessing import Pool
from pathlib import Path

import numpy as np
from PIL import Image

LIMIT = 2400  # longest side that is left alone
PACKS = {  # pack name in the app -> whether it holds large scenery
  'SelesVillage': True, 'SelesOverlook': True, 'SelesParents': True, 'FletzEntrance': True,
  'FletzCanalBridge': True, 'FletzCrystalShop': True, 'FletzCity': True, 'DonauCity': True,
  'TitleBackground-4K': True, 'EndinessScenery': True,
  'SelesResidents': False, 'SelesDart': False, 'FletzResidents': False, 'DonauResidents': False,
  'Disc1NPCs': False, 'Discs2-4NPCs': False, 'FieldProps': False, 'LegacyUI': False,
}
BACKGROUNDS = ('bg.png', 'background.png')


def half(size):
  return (size[0] + 1) // 2, (size[1] + 1) // 2


def box(array, size):
  return np.asarray(Image.fromarray(array).resize(size, Image.BOX))


def coverage(mask, size):
  return box(mask.astype(np.uint8) * 255, size).astype(np.float32)


def reduce_rgba(source, background=None, small_background=None):
  """source: HxWx4. background/small_background: HxWx3 at both sizes."""
  size = half((source.shape[1], source.shape[0]))
  rgb, alpha = source[..., :3], source[..., 3]
  art = (alpha > 0) | (rgb.max(-1) > 0)
  covered = coverage(art, size)
  keep = covered >= 127

  # Average of the art pixels alone; holes contribute nothing
  colour = box(rgb * art[..., None], size).astype(np.float32) * 255 / np.maximum(covered, 1)[..., None]
  colour = np.clip(np.rint(colour), 0, 255).astype(np.uint8)

  if background is not None:
    differs = art & (rgb != background).any(-1)
    same = coverage(differs, size) == 0
    colour = np.where(same[..., None], small_background, colour)

  flagged = alpha > 0
  flag_cover = coverage(flagged, size)
  opaque_flag = flag_cover * 2 >= covered
  if ((alpha > 0) & (alpha < 255)).any():
    level = np.clip(np.rint(box(alpha, size).astype(np.float32) * 255 / np.maximum(flag_cover, 1)), 1, 255).astype(np.uint8)
  else:
    level = np.full(size[::-1], 255, np.uint8)
  out_alpha = np.where(opaque_flag, level, 0).astype(np.uint8)

  # Art with alpha 0 must not turn into a hole by rounding to black
  black = keep & (out_alpha == 0) & (colour.max(-1) == 0)
  colour = np.where(black[..., None], 1, colour)

  return np.dstack([colour, out_alpha]).astype(np.uint8) * keep[..., None]


def encode(array):
  out = io.BytesIO()
  Image.fromarray(array).save(out, 'PNG', compress_level=7)
  return out.getvalue()


def png_size(data):
  return int.from_bytes(data[16:20], 'big'), int.from_bytes(data[20:24], 'big')


def convert_group(read, names):
  """Convert the images of one folder; yields (name, bytes)."""
  background = small = None
  names = sorted(names, key=lambda n: n.rsplit('/', 1)[-1] not in BACKGROUNDS)
  for name in names:
    data = read(name)
    if max(png_size(data)) <= LIMIT:
      yield name, data
      continue

    image = Image.open(io.BytesIO(data))
    if image.mode not in ('RGB', 'RGBA'):
      image = image.convert('RGBA' if 'transparency' in image.info else 'RGB')
    is_background = name.rsplit('/', 1)[-1] in BACKGROUNDS
    solid = image.mode == 'RGB' or image.getextrema()[3][0] == 255
    if solid:
      # Mode is kept so the app sees the same kind of image
      reduced = image.resize(half(image.size), Image.LANCZOS)
      if is_background:
        background, small = np.asarray(image.convert('RGB')), np.asarray(reduced.convert('RGB'))
      yield name, encode(np.asarray(reduced))
      continue

    source = np.asarray(image)
    usable = background is not None and background.shape[:2] == source.shape[:2]
    yield name, encode(reduce_rgba(source, background if usable else None, small))


def write_zip(source, target):
  target.parent.mkdir(parents=True, exist_ok=True)
  partial = target.with_suffix('.part')
  with zipfile.ZipFile(source) as zin, zipfile.ZipFile(partial, 'w', zipfile.ZIP_STORED) as out:
    groups = {}
    for name in zin.namelist():
      if name.endswith('.png'):
        groups.setdefault(name.rpartition('/')[0], []).append(name)
    for names in groups.values():
      for name, data in convert_group(zin.read, names):
        out.writestr(zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0)), data)
  os.replace(partial, target)


def copy_arena(source, target):
  """Arena ground sheets and scenery are 2K or smaller already, so they stay as they are."""
  target.parent.mkdir(parents=True, exist_ok=True)
  partial = target.with_suffix('.part')
  if source.suffix == '.png':
    partial.write_bytes(source.read_bytes())
  else:
    with zipfile.ZipFile(source) as jar, zipfile.ZipFile(partial, 'w', zipfile.ZIP_STORED) as out:
      for info in jar.infolist():
        if info.filename.endswith('.png'):
          out.writestr(zipfile.ZipInfo(info.filename, info.date_time), jar.read(info))
  os.replace(partial, target)


def work(job):
  source, target = job
  if not target.exists():
    if source.parent.name == 'Surface' or target.name == 'ArenaHD.zip':
      copy_arena(source, target)
    elif source.suffix == '.png':
      target.parent.mkdir(parents=True, exist_ok=True)
      ((_, data),) = convert_group(lambda _: source.read_bytes(), [source.name])
      partial = target.with_suffix('.part')
      partial.write_bytes(data)
      os.replace(partial, target)
    else:
      write_zip(source, target)
  return source.stat().st_size, target.stat().st_size, target.name


def jobs(game, out):
  for folder, ext in (('Disc1-4K', 'zip'), ('Discs2-4-4K', 'zip'), ('ArenaHD/Sky', 'png'), ('ArenaHD/Surface', 'png')):
    for source in sorted((game / folder).glob('*.' + ext)):
      yield source, out / folder / source.name
  for name in (*PACKS, 'ArenaHD'):
    found = list((game / 'mods').glob(name + '-v*.jar'))
    if len(found) != 1:
      sys.exit(f'Expected one {name} jar in mods, found {[p.name for p in found]}')
    yield found[0], out / 'Packs' / (name + '.zip')


def main():
  parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
  parser.add_argument('game', type=Path)
  parser.add_argument('out', type=Path)
  parser.add_argument('--only', help='only files whose path contains this')
  parser.add_argument('--jobs', type=int, default=max(1, (os.cpu_count() or 4) // 2))
  args = parser.parse_args()

  todo = [job for job in jobs(args.game, args.out) if not args.only or args.only in job[0].as_posix()]
  # Largest first, so one big city pack isn't left running alone at the end
  todo.sort(key=lambda job: -job[0].stat().st_size)
  started, before, after = time.time(), 0, 0
  with Pool(args.jobs) as pool:
    for i, (a, b, name) in enumerate(pool.imap_unordered(work, todo), 1):
      before, after = before + a, after + b
      if i % 50 == 0 or i == len(todo):
        print(f'{i}/{len(todo)} {before / 1e9:.2f} GB -> {after / 1e9:.2f} GB, {time.time() - started:.0f}s', flush=True)


if __name__ == '__main__':
  main()
