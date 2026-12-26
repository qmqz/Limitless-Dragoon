# Limitless Dragoon 2.1.7

![120 FPS In-Game HD Menu](https://raw.githubusercontent.com/qmqz/Limitless-Dragoon/main/docs/images/menu-120fps-2.1.7.jpg)

## Performance & UI Fixes
- **120 FPS in-game HD Menus (Android & PC):** Eliminated per-tile Java reflection (`Field.get`/`Field.set`) and repeated config lookups inside `HDMenus`'s `HDMetric.useTexture()`, taking the main Δ menu and Equipment screen from ~32–50 FPS straight up to a locked **120 FPS**.
- **Menu rendering & draw-call optimizations:**
  - Skipped the wasted opaque pass in `RenderEngine` for `useTextureAlpha` translucent quads (whose fragments are 100% discarded in pass 1), cutting draw calls and UBO uploads in half for HD menu text, icons, and portraits.
  - Rendered the HD menu parchment background as a single quad instead of ~60 separate tile draw calls.
  - Reduced HD menu lettering from 3 overlapping shadow passes to 1 crisp diagonal drop shadow.
  - Keyed `SavePortraits`'s portrait-identification cache by `SeveredSavedGame` instead of `SeveredSaveCard` so scrolling through saves no longer re-decodes and re-hashes the 512×512 save atlas PNG on the render thread.
- **Missing mods prompt & auto-sizing dialog:** Campaign loading now lists the exact missing mod IDs in the `"Missing mods, continue?"` prompt, and `MessageBoxScreen` automatically switches to a properly sized nine-slice `Panel` for long or multi-line messages so text never clips.
