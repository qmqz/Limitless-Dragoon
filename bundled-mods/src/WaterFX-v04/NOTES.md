# WaterFX v04: HD town water, Fletz preview

Status: unfinished preview, awaiting Remi's verdict. Covers cuts 201 and 202 (day), 217 and 218 (night).

- `town/masks.py` marks the water, `town/reflect.py` bakes the mirrored scenery, `town/town.glsl` draws it, `build.py` packs the jar from WaterFX-v03.jar.
- `town/probe` holds the private test scripts. Their paths point at a temporary folder and need adjusting. Never ship them.
- Setting: `water_fx:hd_town_water`, on by default.

Checked in hidden, isolated runs: all four scenes load; at day, picture changes stay inside the water; with the setting off, only ripple timing differs from v03 in the water; loads with the full mod set.
Also checked: switching the setting off and on live, leaving and re-entering 201, the last glint and tint tweak.
Motion: 40 consecutive ticks (2 seconds) on 202 and 218 move evenly, with no jumps or popping.
Graphics time per frame on an RTX 3080 at 4416x2160, setting on vs off (medians): 201 1.462 vs 1.457 ms, 202 1.296 vs 1.283 ms, 218 1.284 vs 1.269 ms.
Not checked: weaker graphics cards, long play sessions, characters passing in front of the water.
Not covered: character reflections, cuts 210, 223 and 230, other towns (each scene needs its water and object outlines marked by hand).
