# WaterFX v04: HD reflective water

Status: PAUSED by Remi to save quota (2026-12-22). Look approved by Remi on Fletz; rollout to every water scene is built (110 scenes) but only partly checked. Not merged, not published, not in Remi's game.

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
Partly checked by a helper; results not yet recorded here. Treat all as unchecked.
