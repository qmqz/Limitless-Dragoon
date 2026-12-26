# Limitless Dragoon 2.1.6

## Bug Fixes
- **Cutscene camera infinite-scroll softlock (Lohan Market & other scripted pans):** Fixed `SMap.scriptGetCameraOffset` returning fractional floating-point camera offsets, which caused retail `±1` camera-pan loops (such as walking down the stairs in Lohan Market) to skip past their integer targets and scroll off-screen forever.
- **Widescreen scripted camera pans:** Clamped rendered background and 3D geometry X offsets to the widescreen bounds on scrolling maps during scripted camera pans while keeping the script's logical offset unclamped, eliminating black side bars during cutscenes and the camera snap when control returns to the player.
- **Android low-RAM stability:** Automatically keeps original menus on devices with ≤ 4 GB RAM (`AndroidEnv.isLowRam()`) to save memory and logs low-RAM mode in `GameLog`.
