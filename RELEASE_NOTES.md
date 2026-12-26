# Limitless Dragoon 2.1.9

## Android

- Added **Options → Graphics → Battery Saver**. It limits gameplay rendering to 30 frames per second and caps internal resolution at 720p. Lower settings stay in effect. Turn it off to restore your usual settings. It starts off.
- Fixed graphics changes getting lost after a restart or a screen rotation. If a previous version already lost a setting, set it once more after updating.
- Fixed a crash when opening New Game or Options on the KONKR Pocket Advance. The affected player confirmed the fix.
- Reduced temporary allocations during controller updates, palette parsing and encounter setup. Improved depth sorting preparation and sound bank loading.
- Fixed issues with multiple controllers, stuck touch input, text deletion, audio after resuming and graphics after surface recreation.
- Reduced HD scenery memory use and overdraw by trimming empty foreground margins. Kept the original artwork resolution and filtering.

## Gameplay and saves

- Fixed a softlock on the waterfall slide in Limestone Cave. Load a save from before the slide to retry it.
- Added **Options → Cheats**. Set battle XP and gold rewards from 1× to 100×, skip random encounters, enable one-hit kills or keep HP, MP and SP full in battle. The existing Auto-Addition Preset and Unlock Party settings are also available here.
- From a loaded game, add 10,000 gold, spawn items and equipment within inventory limits, or recruit a character into reserves. Use **Replace** to put a recruit in the active party.
- From the field, choose **Teleport** to return to a visited entrance that is still open on the world map. Travel starts when you exit the field menu. To cancel before leaving, reopen **Teleport** and select **Cancel trip**. Keep a separate save before recruiting or traveling early because story events may expect a specific party or route.
- Fixed cases where cancelling an equipment change could leave inventory and equipped items out of sync.
- Corrected combat stat and timing issues, including effects that persisted after switching characters.
- Improved handling of imported saves and settings from temporarily disabled mods. Back up imported saves and use a new slot if a mod is missing.

## For mod authors

Android no longer bundles Fastutil. Third-party mods that use its classes or depend on changed method signatures may need an update. Desktop still includes Fastutil.
