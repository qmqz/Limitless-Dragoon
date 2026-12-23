# WaterFX v04: HD reflective water

Status (2026-12-22): built for 110 scenes, bundled with 1.0.8 as `bundled-mods/WaterFX-v04.jar`.

- `town/marks.txt` holds the hand marks, `town/bake.py` bakes masks and mirrors, `town/town.glsl` draws them, `build.py` packs the jar from WaterFX-v03.jar.
- `town/probe` holds private test scripts. Their paths point at a temporary folder and need adjusting. Never ship them. Shots.java shows the water on at the first tick and off at the second. `where.py` turns screen positions into plate positions for the marks.
- Setting: `water_fx:hd_town_water`, on by default.
- Mark types added while fixing: `d` water that only moves, `cutouts=none` when foreground pieces slide over the plate (94, 710), `front=1` when pieces repaint the scene (764, 779). Foreground pieces that differ from the plate are kept out of the mask automatically (ladder in 563); `over=1` turns that off (242).

## Checked
Every marked scene except those listed below was loaded in the game with the full mod set and compared on against off, as stills. Fixed after that check and looked at again: 38 45 58 94 165 304 308 330 331 334 366 381 563 568 608 609 613 671 673 710.
Rebuilt but not looked at again up close: 154 199 305 361 365 672, and 286 and 661, which share 671's marks.
With screen effects: glow, colours, smooth edges, sharpen and film look together, and PlayStation look alone, on 88 202 242 (and 673 for the first four). The water stays in place.

## Not checked
- 107 and 108: always black in the test, water never seen. 336, 366 and 567 were partly behind dialog, 140's lower basin was out of view, 30 has almost no water in view.
- Weaker graphics cards, long play sessions, motion beyond Fletz and Donau.

## Original backgrounds
The public download has the original backgrounds, not the HD ones. Their plates hide flat filler colours behind the foreground pieces, which showed up as yellow and cyan edges. On plates narrower than 1000 pixels the shader now refuses those colours and foreground pieces keep their own picture. All 110 scenes were loaded with exactly the mods of the public download, on against off (`probe/allpub.py`); no stray colours were left. 44 was marked over the grass and is redrawn.

## Hard-edged patches
Pale or green patches with straight edges: 58 (under the arch), 228 (over the posts), 297 304 310 315. The straight-edged green water in 297 is also there in the plain download with no water mod, so it comes from the game's own effect. In the plain download the new water adds nothing visible to any of the six. The shards seen in 58 and 228 with the HD backgrounds are not traced.
