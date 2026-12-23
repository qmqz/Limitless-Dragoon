# WaterFX v04: HD reflective water

Status (2026-12-22): built for 110 scenes on top of 1.0.7, checked in the running game, waiting for Remi's review. Meant for the version after 1.0.7. Not merged, not published, not in Remi's game.

- `town/marks.txt` holds the hand marks, `town/bake.py` bakes masks and mirrors, `town/town.glsl` draws them, `build.py` packs the jar from WaterFX-v03.jar.
- `town/probe` holds private test scripts. Their paths point at a temporary folder and need adjusting. Never ship them. Shots.java shows the water on at the first tick and off at the second. `where.py` turns screen positions into plate positions for the marks.
- Setting: `water_fx:hd_town_water`, on by default.
- Mark types added while fixing: `d` water that only moves, `cutouts=none` when foreground pieces slide over the plate (94, 710), `front=1` when pieces repaint the scene (764, 779). Foreground pieces that differ from the plate are kept out of the mask automatically (ladder in 563); `over=1` turns that off (242).

## Checked
Every marked scene except those listed below was loaded in the game with the full mod set and compared on against off, as stills. Fixed after that check and looked at again: 38 45 58 94 165 304 308 330 331 334 366 381 563 568 608 609 613 671 673 710.
Rebuilt but not looked at again up close: 154 199 305 361 365 672, and 286 and 661, which share 671's marks.
With screen effects: glow, colours, smooth edges, sharpen and film look together, and PlayStation look alone, on 88 202 242 (and 673 for the first four). The water stays in place.

## Not checked
- 163 and 166 reuse the marks of other scenes and were not looked at themselves.
- 107 and 108: always black in the test, water never seen. 336, 366 and 567 were partly behind dialog, 140's lower basin was out of view, 30 has almost no water in view.
- Weaker graphics cards, long play sessions, motion beyond Fletz and Donau.

## Already in 1.0.7, not from this work
Hard-edged pale shards of moving water: 58 (under the arch), 228 (over the posts), 297 304 310 315 (green or pale patches). Seen with the old water mod in 58, 228 and 297. Cause not traced.
