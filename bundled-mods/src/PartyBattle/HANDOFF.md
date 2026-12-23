# Battle models outside battle: handoff

Status: finished on branch `battle-models-overworld` (local, not merged, not pushed). Waiting for Remi's verdict on the final look and for the 1.0.7 release.

- One mod, `Mod/HDParty-v01.jar` (32 MB, mod ID `party_field`). It replaces PartyField-v01 and OriginalDart-v05: never load it together with them.
- Option "HD party models" on the Graphics page, on by default. Off shows the disc's models, and it switches while playing.
- Build: `python Source/convert.py` (models), `python Mod/make.py` (jar; the few field parts kept are in Source/kept).
- Test: `python Probe/run.py --studio -v=after,public ...`; the command lines used are in Review/Review.md.
- The guard in `HDParty.beforeRender` must stay. Seles cut 12 crashes without it when Remi's resident mods are loaded (a script releases a shared model, and the engine rebuilds it without its texture size).
- Atlases keep their alpha: Kongol's mohawk is a subtractive blend.
- Textures are 2048 x 2048, the largest that exist for these models.

Open
- Installed in Remi's own mods folder on 22 Dec 2026, replacing the two old jars (Remi said no backup needed). Copy every new build there too.
- Miranda and Haschel, Rose, Kongol, Lavitz, Shana use battle hands. Miranda's look like fists.
- Not tested: a full playthrough, special costumes, frame rate, the unreleased 1.0.7 branches.

Older notes from the pause are in git history of this file.
