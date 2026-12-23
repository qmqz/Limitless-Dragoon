# Battle models in the overworld: where this stands

Approved by Remi on 2026-12-22 (Pacific): battle models become the default for all nine party members in fields, story scenes and on the world map, with Remi's HD battle textures. Meant for 1.0.7. Not approved: publishing 1.0.7.

## Working now
- Mod/PartyField-battle.jar and Mod/OriginalDart-battle.jar: trial jars, same mod IDs as the shipped PartyField-v01 and OriginalDart-v05. Pictures in "Review/vs original". Tested on a private 1.0.5 copy only. Nothing is installed in Severed-Chains-Source/mods.
- Rebuild: Source/convert.py, then Mod/make.py. Pictures: Probe/run.py (usage in its docstring, -v=original,after picks versions). Seles needs scene 15: "town|field|12:15:0:90".
- Game/* holds junctions to the real game files. Never delete it recursively.

## Findings, fixes not made yet
1. Meru's glow: the kept field parts 14-19 carry alpha 255, which the field shader blends as see-through. The battle model already has its own bow and skirt flaps, so drop all six (leave those channels empty) instead of keeping field art. Checked in an offline render only (Source/parts.py).
2. Any atlas: write alpha 0 on visible pixels (keep RGB at least 1 so black is not discarded). Do not strip the translucent bit from the faces, it also turns off backface culling.
3. Dotted outlines round eyes and mouths: smooth filtering against invisible texels. Try nearest filtering on the battle atlases and compare.
4. Dart's right hand (channel 6): try the hand from Remi's HD field model (part 6 of OriginalDart-v05's Dart.model with its own atlas), as is done for Albert's hair.
5. Albert's cape (field 9-12, battle 10-13): widen each section linearly so its lower edge matches the next one's top. Field widths are 28, 30, 32, 34.
6. Meru's waist: let the torso reach a little further down into the hips.
7. Dart holding his sword (Layout.SWORD) keeps the original fist and sword. Look at battle parts 6 and 14 as a replacement.

## Then
- One mod jar replacing both. Toggle on the Graphics page, on by default, tooltip in en, it and pt_BR, pattern in bundled-mods/src/HDMenus/HDMenusConfigs.java. Idea: the Draw keeps the original mesh and picks one per frame, so the toggle works live.
- Add the jar to the bundled mods line in .github/workflows/release.yml. Roughly 76 MB, under GitHub's 100 MB file limit.
- Retest on 1c4b5003a or later: fields, story scenes, world map, toggle on and off, with only the public mods installed.

## Texture size
The battle mod holds one 2048 x 2048 sheet per character, eight times the original in each direction. That is the largest version it has, and the trial uses it unreduced. No 4096 sheet was found.
