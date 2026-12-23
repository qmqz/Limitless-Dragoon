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

## The game's own water
The game draws its own moving water over the plate as one effect model per scene, which also holds fog, light rays, glows and foam. `WaterFX.java` only takes over that water in the scenes of routes.txt, so elsewhere (and for part of 13 and 742) the old ripples showed on top of the new water. These were the hard-edged patches in 58 228 297 304 310 315.
- `town/old.txt` lists the faces to switch off in 53 scenes: scene, primitives, slot, vertices, then the first vertex of each face. `town/old.py` writes it from the face dumps of `probe/Shots.java` (overlay mode) and the masks. Only ripple and net textures that touch the mask are listed.
- `TownWater.java` folds those faces up while the new water is on and puts them back when the option is off. If the model does not match the listed counts it leaves it alone.
- 698's mask now covers the whole sea and the openings in the railing. It used to stop in straight lines on open water.
- Checked 2026-12-23: all 110 scenes with the public mods and with the full HD set, then 58 344 698 again after their last change. 107 and 108 are still black in the test. 58, 199 and 568 are darker than before, because the old water was brightening them.

## White water
Remi liked the white in the old water. `town/foam.txt` turns on a white version drawn in the HD style: scene, strength, foam at the bank, size. All water scenes have it except 344, whose lake is far away and only partly in the mask. Caves, pools, wells and fountains are set softer than sea and rivers.
- A foam at the bank below 0 fades the white out over that many half-plate pixels before the edge of the mask. Low cameras and scenes whose mask is cut off in straight lines (38, 364, 366, 608, 609) use it.
- Checked in all 110 scenes with the HD set and with only the public mods. 107 and 108 stay black in the test, so they are unseen.
- `town/foam.py` makes the one repeating picture, `town.glsl` reads it twice and only in listed scenes. Steep cameras show a net of light, low cameras show short crests.
- Mark type `n` in marks.txt (blue in the mask) keeps bank foam away from things that stand above the water, such as ropes and raised decks.
- On the PC the frame time with and without it differs less than between two equal runs. Not measured on a phone.
