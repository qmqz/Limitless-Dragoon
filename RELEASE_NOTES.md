# Limitless Dragoon 2.1.4

Android Dynamic Resolution customization and touch-control polish release. Replaces the on/off Dynamic Resolution toggle with a customizable preset dropdown, fixes the hidden battle resolution drop when Dynamic Resolution is off, adds 15% step-up tolerance for high-resolution displays, and keeps the virtual thumbstick anchored in place.

## Want the HD art?

It's an optional, separate download. Without it you see the original art.

- **On PC:** get the [4K texture pack](https://github.com/qmqz/Limitless-Dragoon#4k-texture-pack-optional). The README has the download links and the install steps.
- **On Android:** tap **Download HD art** in the app. To get back to that screen later, hold your finger on the Limitless Dragoon icon and tap **Setup and HD art**.

If you already have the HD art, you don't need to download it again.

## What's new in 2.1.4

### Android Dynamic Resolution & Display
- **Customizable Dynamic Resolution dropdown:** Replaced the on/off toggle under **Options → Graphics → Dynamic resolution** with 5 presets:
  - **Off** — Truly off (stays at your exact chosen Resolution everywhere, including battles; no longer silently drops battles to 720p when Resolution is set to Native).
  - **1080p minimum** — Scales down from Native (e.g. 1344p/1440p) to 1080p when needed, never dropping below 1080p.
  - **Quality (60+ fps)** — Protects 1080p down to 60 FPS and never drops below 720p unless FPS falls under 45.
  - **Balanced (90+ fps)** — Aims for 120 FPS above 1080p, protects 1080p down to 90 FPS, and relaxes to 60 FPS below 720p.
  - **Performance (120 fps)** — Aggressively chases 120 FPS down to 720p, relaxing to 90 FPS at 480p and 60 FPS at 240p.
- **Smarter 15% step-up tolerance:** When headroom returns and Dynamic Resolution steps back up to a higher resolution (e.g. 1080p → native 1344p), it now stays at the higher resolution as long as FPS stays within 15% of the goal instead of bouncing back down.

### Android Touch Controls
- **Fixed virtual thumbstick:** The analog stick's base ring now stays anchored at its layout position instead of jumping to wherever your finger touches down.

## Updating on PC

**From 2.1.3:** click the update notice on the title screen, or press the button shown next to it. Your saves, settings, discs and bundled mods update automatically.

**From 2.0 through 2.1.2:** click the update notice on the title screen, or press the button shown next to it. When the updater says it's done, close it and start the game again. Your saves, settings and discs stay.

For a new install, the [README](https://github.com/qmqz/Limitless-Dragoon#play-on-a-computer) explains every step.

## Updating on Android

**From 2.0.2 through 2.1.3:** tap the update notice on the title screen to open this download page in your browser. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

**From 2.0.1 and older:** those versions don't show an update notice. Download `Limitless_Dragoon_Android.apk` below and install it over the app you have.

Don't uninstall the old app first. Your saves, game data and HD art stay, so you don't need to download the HD art again.

## What hasn't been tested

- **German:** built and verified with automated checks on a computer, not yet tested across a full playthrough or with German discs on a real phone.
- **Spanish:** selected scenes were tested on PC, not the whole game.
- **Steam Deck and Mac** are still experimental. Nobody has told us yet how they run on a real Deck or Mac.

If something goes wrong, [please tell us](https://github.com/qmqz/Limitless-Dragoon/issues) which device you have and where you were in the game, and attach the logs from `Documents/Limitless Dragoon/logs` if you're on Android (turn on **Options → Debug logging** first, it's off by default).
