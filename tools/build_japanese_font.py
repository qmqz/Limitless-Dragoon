"""Rebuild the menu atlas with Pillow from an unmodified Noto Sans JP variable TTF.

Run from the repository root with the TTF path as the argument. Font and license:
https://github.com/google/fonts/tree/main/ofl/notosansjp
The separate retail dialogue font is read from the player's Japanese discs.
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


paths = [*Path("lang").glob("*.ja.lang"), *Path("src/main/resources").glob("*/lang/ja.lang")]
text = "日本語" + "".join(path.read_text(encoding="utf8") for path in paths)
chars = "".join(sorted({c for c in text if ord(c) >= 0x2000}))
font = ImageFont.truetype(sys.argv[1], 30)
font.set_variation_by_axes([550])
missing = bytes(font.getmask(chr(0xffff)))
coverage = Image.new("L", (1024, 32 * ((len(chars) + 31) // 32)))
draw = ImageDraw.Draw(coverage)
for i, c in enumerate(chars):
    if bytes(font.getmask(c)) == missing:
        raise ValueError(f"Font has no glyph for {c!r}")
    _, top, _, bottom = font.getbbox(c)
    dx = (32 - round(font.getlength(c))) // 2
    dy = 27 - font.getmetrics()[0]
    if top + dy < 0 or bottom + dy > 32:
        dy = (32 - (bottom - top)) // 2 - top
    draw.text((i % 32 * 32 + dx, i // 32 * 32 + dy), c, font=font, fill=255)

# The retail font shader discards black texels and reads coverage from RGB.
atlas = Image.merge("RGBA", (coverage, coverage, coverage, coverage.point(lambda v: 255 if v else 0)))
atlas.save("gfx/fonts/ja.png", optimize=True)
Path("gfx/fonts/ja.txt").write_text(chars, encoding="utf8")
