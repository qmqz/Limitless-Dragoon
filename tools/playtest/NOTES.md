# 1.0.7 in-game test pass (baseline 1.0.6, paused 2026-12-22)

Play.java drives the real game in a hidden window through SDL input. build.sh and play.sh
hold absolute paths to a temporary folder; adjust them. SdlWindow.java is a test-only copy that
skips showing the window. Run `play.sh <scenario>`: add, addctl, trace, counter, swap, retry,
save, pad, dragoon, audio. Each uses its own run folder, never the real saves.

Passed: changing additions (three changes, attacks with each, battle won), countering by hand,
swapping characters (including back into another slot), swap condition fix.

Failed, not fixed:
- Retry Battle crashes. GameOver.tick stage 0 calls resetSubmapToNewGame, which calls bootMods
  and empties the registries, so the restarted battle can't find lod:healing_potion. Likely fix:
  when a retry is possible, do that reset only when leaving for the title screen.
- Auto-Addition "Auto All & Counters" loses the addition whenever the enemy counters. The hit is
  marked successful, then the combat script cancels the rest a few frames later. The script
  probably checks the counter button itself (not confirmed).

Written but never run: save, pad (virtual controller), dragoon (button prompts), audio.
