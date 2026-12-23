# 1.0.7 in-game test pass (baseline 1.0.6, finished 2026-12-22)

Play.java drives the real game in a hidden window through SDL input. build.sh and play.sh
hold absolute paths to a temporary folder; adjust them. SdlWindow.java is a test-only copy that
skips showing the window. Run `play.sh <scenario>`: add, addctl, trace, counter, swap, retry,
save, pad, dragoon, audio. Each uses its own run folder, never the real saves.
Cuts 5, 19 and 40 are walkable on a new game; many others start a cutscene.

Fixed:
- Swapped-out characters were healed to full after battle. HP confirmed in game; MP, SP and
  status use the same code but weren't checked separately.
- Retry Battle crashed because the game over screen unloaded all items and monsters first.
- Winning a retried battle returned to the game over screen instead of the field. Battles started
  on the world map use the same code but weren't played.
- "Auto All & Counters" lost the addition whenever an enemy countered.

Passed: changing additions, countering by hand, swapping, Save Anywhere (save, load, auto save),
simulated Xbox 360 controller (walking, menus, battle, counters, unplugging), Dragoon button prompts,
no audio dropouts logged across field, map change, menu, battle and forced garbage collections.

Not covered: a physical controller, rumble, and listening to the audio.

Follow-ups:
- `retrycrt`, run with e088449cc (claude/post-processing) applied on top: registries and event
  listeners are identical after a retry, and CRT switches on and off before, after a retry and at
  the title. A retry no longer boots the mods; leaving for the title still does.
- `text`: dialogue crashed ("obj is null") if it was the first text drawn since launch, which
  happened only because the driver skips the menus. `font` (changing the font in the options, then
  dialogue) did not crash before the fix. Fonts now load on first use either way.
