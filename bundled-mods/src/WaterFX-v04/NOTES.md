# WaterFX v04: HD reflective water

Status: PAUSED by Remi (2026-12-22): 1.0.7 ships without this water, it waits for the next version. Look approved by Remi on Fletz; rollout to every water scene is built (110 scenes) but only partly checked. Not merged, not published, not in Remi's game.

- `town/marks.txt` holds the hand marks, `town/bake.py` bakes masks and mirrors, `town/town.glsl` draws them, `build.py` packs the jar from WaterFX-v03.jar.
- `town/probe` holds private test scripts. Their paths point at a temporary folder and need adjusting. Never ship them. Capture ticks 68 (water on) and 88 (off). Scenes that leave at once (53, 87) are held in place by Shots.java. Third number of a stop scrolls the view: negative shows the lower part.
- Setting: `water_fx:hd_town_water`, on by default.

## Checked in the running game, looks right
Viewed as on / off / difference sheets with the full mod set: 210 223 230 236 698 239 240 242 246 14 56 742 43 44 663 709 47 48 49 50 51 52 53 67 69 631 80 86 87 88 89 106 109 110 111 130 153 154 155 156 157 159.

## Problems to fix
- 94: with the view scrolled down, water is drawn over the balcony floor in both lower corners. Water off is correct, so it comes from this mod. Suspect the wrapped cutouts (2 and 3) or the marks running below the balcony. Check other scenes with wrapped cutouts for the same fault.
- 45: sea looks milky compared with off, and the small rock at its left fades. Lower `amount`, and exclude the rock (about 1/8 into the view, just below the horizon).

## Not finished
- Water not in view or picture too dark to judge: 13 30 38 228 58 107 108 140.
- Captured but never looked at: 160 161 162 163 165 199 628 703.
- Not run: 164 166.
- Discs 2 to 4: see the end of this file.
- Fletz 201 202 217 218 must be compared again with the approved look (scenes 23 31 23 31).
- Not checked: weaker graphics cards, long play sessions.

## Discs 2 to 4
Reported by a helper, not re-checked by the lead. No marks changed. Suggested fixes are untested.

Problems:
- 304: blue coral inside the mask smears and wobbles, water slightly grey. Try `amount=.11` and `- 400,830 430,760 510,760 515,800 470,860 460,905 400,900`.
- 334: pale patches left by the big plant and at bottom right, probably mirrored wall or plants. Try `~` over them or a lower amount.
- 673: no water effect visible at all though the mask is in the jar. Only scene seen with a negative camera pitch (-6.23); start there.
- 308 (minor): dark pool at bottom right turns grey. Try amount about .17.

Good, sheet and close crops viewed: 297 303 305 310 315 324 325 327 329 330 331 332 333 335.
Looks good on the sheet only: 344 361 364 365 366 382 710 563 564 567 568 595 601 608 609. Look closely at the wood edges in 564 and 568. 629 barely visible.
Not checked: 286 671 381 (still fading in, capture around tick 200), 661 and 309 (no water in view; 309 needs a positive scroll), 336 (behind a dialog box), 613 672 764 779 (captured, never viewed).
Only the lower part was viewed: 304 305 330 331 333 334 336 382 673 710.
Also present with the new water off: hard-edged green areas in 297, similar patches in 304 and 310, faint rectangles in 315. Probably the game's own water overlay, not confirmed.
Good on/off pairs to show Remi: 329, 330, 332.

## Findings from the last session, nothing changed yet
- 94 cause: the shader paints the plate's water over a foreground cutout wherever the mask reaches it, and the plate has water behind the balcony. Fix: keep the mask off the balcony cutout. `town/probe/hid.py` lists how much of each mask lies under a cutout that differs from the plate: 94 99%, 710 53%, 242 50%, 764 49%, 779 30%, 563 3%, the rest under 1%. Do not cut those areas out blindly: 242 looks right in the game and 94 also draws its real water through a cutout. Look at 710, 764 and 779 for the same fault.
- 334 confirmed on close crops: cream patches near the left bank and a brown one at bottom right are mirrored stone floor. Mark the stone with `~`.
- 673: the view at scroll 0 shows only sky and the tree, so no water is in it. The -120 capture (b/out/fulltogglez0) was not looked at.
- The helper's captures came from an older Shots.java that could leave the water off when the next scene loaded, which can make "no effect" results false (seen on 94). The version in town/probe is fixed.
- Plan for resuming: fix 94, 45, 304, 334, 308, rebuild, then split the unchecked scenes between about three helpers, one game each.
