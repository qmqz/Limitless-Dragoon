# Battle models on the field rigs, trial 1

Not approved, not in any release. Compared inside the 1.0.5 engine with the shipped mods. Only the two model jars differ between the pairs.

| File | Finding | Decision |
| --- | --- | --- |
| Party-standing.png, Party-walking.png | All nine read correctly from front and side. Fewer polygons than the current field models, so elbows, knees, hair and faces are more angular. Hands keep their battle grip. | Keep for Remi's choice |
| Story-scene.png (disc 1 cut 30) | Five characters in place, seated Shana included. Feet on the floor. | Keep |
| Seles.png (cut 12), World-map.png (South of Serdio) | Dart correct at player scale, same position and size. | Keep |
| studio Back views | Albert's cape sections show small steps at the sides. Meru has a visible seam at the waist when walking. | Rework if chosen |
| Dart right hand, all views | The empty sword grip leaves a broken-looking fist, visible in Seles.png too. | Rework if chosen |

Corrections made on the way: Dart's shoulder plate follows the torso, Haschel's left limbs turned to face forward, Meru's hips and head, Shana's head and Albert's torso resized.

Weapons are left out. Albert's hair tail and Meru's head and side ribbons have no battle part and keep the current field art. Models the shipped loaders do not recognise (costumes, some props) stay as they are now. In scenes where Dart holds his sword, his right fist and sword stay original.

Not checked: Meru, Kongol and Miranda inside a real scene (only in the close-up viewer), every story pose, a full playthrough. The run that included cut 141 (Kongol) timed out with the current models as well as the trial ones, so it gave no picture.

Rebuild: Source/convert.py, then Mod/make.py. Pictures: Probe/run.py. The Game folders hold junctions to the real game files, so never delete them recursively through the junctions.

# Comparison with the game's original overworld models (requested by Remi)

This replaces the comparison above as the basis for the decision. In "vs original" the left or top side has every mod that repaints or remodels people on the field removed. Scenery mods stay on in both.

| File | Finding | Decision |
| --- | --- | --- |
| Close-ups standing, walking, back | Battle models are clearly better on armor, cloth and boots, and most faces. Rose and Miranda have darker faces. Rose's outfit is darker. | Keep |
| Texture sources | Shape is the game's own battle geometry. HD paint comes from Remi's BattleActors mod. The original battle textures already beat the field ones. See-through patches on Meru and Kongol in that row were not investigated. | Keep |
| Cave (cut 30), Seles (cut 12), World map | Same places and poses. An earlier pair showed Shana sitting on one side only: that was load timing, she stands up in both. | Keep |
| Kongol Albert Meru (cut 264), Snow (cut 466) | STAGED: scene's own characters unhidden and placed beside Dart by the probe. First look at Albert, Meru, Kongol and Miranda in real scene lighting. | Keep |
| Meru's rear skirt | Glows white from behind, plain in Snow. The original does not. | Rework |
| Dart's right hand, Meru's waist seam, Albert's cape edges | Still open from trial 1. | Rework |

Earlier timeouts: a wrong entrance number sends the scene straight back out, seen on cut 12. Probably the same cause for cuts 141, 212 and 228, not confirmed.

## Final mod, HDParty-v01.jar (22 Dec 2026)
Engine: 1.0.6 game code (identical to the 1.0.5 build apart from the version number). `after` = Remi's mods, `public` = only the mods players get.
- check/fix1.png: Meru's battle hands are closed fists that read as blocks. REWORK, open field hands used.
- check/fix2.png (first): Kongol's mohawk white. REWORK, atlas alpha kept.
- check/kongolhair.png: mohawk dark like the original. KEEP
- check/sword.png: blade ran along +y, the disc's along -z. REWORK, turned and centred on the disc's fist.
- check/sword3.png: cave cut 30, sword same place and direction as the original. KEEP
- check/fix2.png (last): all nine, standing and walking. KEEP
- check/toggle.png, toggleworld.png: option on, off, on in Seles and on the world map. KEEP
- Runs: cuts 10, 12, 30, 264, 276, 466 and the world map in both setups, all finished. First Seles run with Remi's mods crashed; fixed with the released-model guard, then passed twice.
- Cut 276 logs an exception from the test tool's own position printout, not from the game.

## Dart's knees (Remi's comment, 22 Dec 2026)
- Cause: shins were centred on their full outline, which includes the boot cuff and knee pad, so they sat about 10% of a thigh's length too far out.
- check/knees3.png: aligned, but the longer thigh pokes through the pad when walking, and the same change made Meru's knees worse. REWORK, Meru left as she was.
- check/knees4.png, dart-knees-before-and-now.png: aligned standing, walking and from behind. KEEP
- Knees measured on all nine: only Dart was clearly out sideways. Scenes rerun in both setups, 14 of 14 finished.

## Forearms (Remi's comment, 22 Dec 2026)
- Cause: each forearm was stretched to fill the disc model's blocky cuff. Dart's right one came out about 65% thicker than his battle proportions, Meru's about 60%.
- check/arm2.png, forearms-before-and-now.png: both slimmed, elbow and hand still meet standing, walking and from behind. KEEP
- party-original-top-new-bottom-v2.png: updated lineup. KEEP
- Arm thickness measured on all nine. Now about 15% (Dart) and 25% (Meru) thicker than battle proportions, so the joints still close. Left alone: Dart's left gauntlet (up to 38% wider), Meru's upper arms (about 40% thicker), Haschel's forearms (up to 35%), Miranda's hands (40% larger), Albert's upper arms (about half as thick). Scenes rerun, 14 of 14 finished.

## Haschel's feet and every other joint (Remi's comment, 22 Dec 2026)
- Cause: feet were centred on their full box, toes and all, so the ankle opening missed the leg. Haschel's sat about 3 units out on each side.
- Source/joints.py measures ankle, knee, elbow and wrist on all nine.
- check/feet.png: all nine, standing, walking, from behind. Ankles seated on the legs. KEEP
- check/wrists.png: Lavitz, Rose, Miranda left better. KEEP. Miranda's right hand slid out of her cuff. REWORK, put back.
- haschel-feet-before-and-now.png, party-v3-original-standing-walking.png. KEEP
- Not changed: elbows (within what the disc or battle models show, except Kongol's, a few units off, hidden by his arm guards). Kongol's hand figures in joints.py are unreliable, his wrists look closed.
- Scenes rerun, 14 of 14 finished.
