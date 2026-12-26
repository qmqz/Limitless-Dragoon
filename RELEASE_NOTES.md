# Limitless Dragoon 2.1.9

**Faster HD scenes, cooler gameplay on Android, and a new Cheats menu.** This update also fixes the KONKR Pocket Advance crash, a waterfall slide that could trap Dart in Limestone Cave, and several ways equipment, settings and imported saves could go wrong.

**Before you play**
- **Stuck in Limestone Cave?** Update, then load a save from before the waterfall slide. The fix lets the slide finish and returns control to you. It cannot rewind a script already stuck mid-slide.
- **Playing on a handheld?** Try **Options → Graphics → Battery Saver**. It starts off. Turn it off again to restore your usual settings.
- **Bringing a save from another build?** Keep the original and use a new slot, especially if you see a missing-mod warning. The game can now handle more differences between builds, but some saves still require the original mod.

## What changed in HD scenes

In Lohan, the street was already running near the Pixel’s 120 Hz display limit. Walking into the building was the real test. Before this pass, the indoor scene dropped to 97 FPS. Afterward it held 120 FPS at the same **3686 × 1440** internal resolution, using **136 MiB less app memory**.

| Lohan on Pixel 11 Pro XL | Presented FPS | App memory | Phone power | Surface temperature |
|---|---:|---:|---:|---:|
| Town · before | 119.8 | 765 MiB | 5.89 W | 34.6 → 37.9 °C |
| Town · optimized | 120.0 | 576 MiB | 2.22 W | 35.9 → 35.6 °C |
| Town · Battery Saver | 60.0 | 559 MiB | 1.57 W | 35.3 → 34.7 °C |
| Indoors · before | 97.1 | 734 MiB | 5.57 W | 38.5 → 39.1 °C |
| Indoors · optimized | 120.0 | 598 MiB | 1.87 W | 35.6 → 35.4 °C |
| Indoors · Battery Saver | 60.0 | 576 MiB | 1.44 W | 34.5 → 34.2 °C |

**How we measured it.** We used the same save on an unplugged Pixel 11 Pro XL running Android 17. Each pass spent two minutes in town, followed the same 18-second walk and spent one minute indoors. The comparison uses two development builds of 2.1.9, before and after the rendering changes, ahead of the Cheats menu. Memory is median app PSS including graphics. Power covers the whole phone. The first run reached light thermal throttling indoors. A cooler run of the earlier build reached 107.5 FPS there. These short runs show what happened in Lohan. Results will vary by device, scene and starting temperature.

### Where the savings came from

- **HD backgrounds.** Many foreground layers stored a full image even when only a small part was visible. The renderer now trims empty margins and places the artwork back at its original coordinates. Across 46 layers from three maps, this cut the foreground pixels stored by **96–98%**. Reconstructing those layers matched the original pixels exactly. Artwork resolution and texture filtering are unchanged.
- **Frame pacing.** Indoors, the 95th percentile frame time fell from **16.70 ms to 8.36 ms**. Skipped frames avoid extra rendering work, and interpolation reuses matching vertex data.
- **Battle effects and menus.** Building geometry, drawing weapon trails and Addition effects, and laying out interface elements now create fewer temporary objects. Field rendering also skips unnecessary depth calculations and combines texture uploads.
- **Android CPU work.** In separate tests against 2.1.8, two-axis controller updates used 89% less CPU time, palette parsing used 39% less, encounter setup used 35% less and sound bank reads used 21% less. These figures measure those individual operations. All seven benchmark workloads produced matching results.

## Battery Saver and graphics settings

- **Battery Saver** targets 30 new gameplay frames per second and caps internal resolution at 720p. Lower settings stay in effect. Android may still report 60 presented frames per second because the same game frame can appear twice.
- Fixed graphics preferences that could disappear on restart or after rotating the device. If an older build already lost a value, set it once more after updating.
- Graphics preferences for temporarily disabled mods now survive a settings save. Re-enabling the mod lets it read its preferences again.
- Improved recovery when Android recreates the game screen after an interruption or a change in window size.

## Options → Cheats

Open **Options → Cheats** in a loaded campaign. The new switches start off and reward multipliers start at 1×. Existing Auto-Addition and Unlock Party preferences carry over.

| Setting | What it does |
|---|---|
| Auto-Addition Preset | **Auto Normal** handles regular hits while you time counters. **Auto All & Counters** handles both. |
| No random encounters | Explore the field and world map without random battles. Story battles still trigger. |
| Unlimited HP, MP and SP | Keep any combination of the three gauges full in battle. Each has its own switch. |
| One-hit kills | Defeat an enemy with a damaging hit. Misses and immunities still apply. |
| Battle XP and gold | Set each reward independently from 1× to 100×. |
| Unlock Party | Swap Dart out or play with just one or two characters. |

### Items, party members and travel

**Use a separate save before recruiting early or teleporting.** Story events may expect a particular party or route. Saving after a one-time action keeps its effects.

- **Spawn items or equipment.** Pick an entry from the alphabetical lists. Inventory limits still apply, and protected items are excluded from the item list.
- **Add 10,000 gold.** Confirm the grant when you need funds for shopping.
- **Add party member.** Recruit a character into reserves, then use **Replace** to bring them into battle. Your active lineup stays intact until you change it.
- **Teleport.** From the field, choose a previously visited entrance that is still open on the world map. Travel begins when you close the field menu. Changed your mind? Reopen **Teleport** and choose **Cancel trip** before leaving.

## Exploration, combat and inventory fixes

- **Limestone Cave.** A fractional countdown on the waterfall slide could skip past zero. The script kept waiting, leaving Dart unable to move or open the menu. The countdown now follows the movement timing on both disc copies of the scene.
- **Random battles.** Movement during loading, cutscenes or encounter grace periods no longer counts as a step when Dart is standing still. Random encounters also yield to menus, scripted battles and map transitions already in progress.
- **Elemental protection.** Equipping a matching resistance stone no longer weakens the immunity granted by Dragoon armor.
- **Buffs and debuffs.** Two monsters of the same type could be mistaken for the same combatant. The game now distinguishes a self-cast from an effect applied to another monster when counting turns.
- **Battle rewards.** Fixed cases where the results screen could stall if a mod blocked a character, Dragoon or Addition level-up.
- **Equipment and items.** Cancelling or rejecting an equipment swap no longer leaves the inventory and equipped gear out of sync. Improved handling of full inventories, stacked items and item transfers that mods cancel.
- **Party changes.** Restoring normal party restrictions keeps required characters in the lineup, including when all three slots are occupied.

## Android compatibility, controls and audio

- **KONKR Pocket Advance.** Fixed the crash when starting a new game or opening Options. The player who reported it confirmed they can play again.
- **Controllers.** Improved handling of multiple connected controllers and right sticks that report a different pair of axes. Centering the stick no longer causes the game to choose another axis pair.
- **Touch controls.** Losing focus or leaving the game releases held touches, even when Android skips the usual finger-up event.
- **On-screen keyboard.** Improved backspace and forward deletion while composing text, including characters that use more than one UTF-16 code unit.
- **Sound and video.** Improved audio recovery after resuming or losing an audio device. Fixed cases where a script could wait indefinitely for an interrupted audio fade. Improved fallback to original video playback when an HD video cannot be decoded.

## Saves, storage and mods

- Older saves with unfamiliar equipment slots can now skip those slots without shifting the remaining character data. A missing stat type in a V9 save can still prevent loading when the game cannot safely determine where the next field begins.
- Opening the campaign list does less repeated storage work. One unreadable campaign directory no longer prevents the game from listing the others.
- Android checks the copied data more carefully when resuming an interrupted storage move. A version marker on a different SD card is no longer sufficient proof that the move finished.
- Script updates now rebuild incomplete patch caches and retain backups through interrupted upgrades.

**For mod authors.** Android no longer bundles Fastutil. Mods that directly reference its classes or rely on changed method signatures may need an update. Desktop builds still include Fastutil.
