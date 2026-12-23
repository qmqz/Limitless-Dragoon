cd "C:/Users/Seraphim/AppData/Local/Temp/claude/s/895277550598/scratchpad"; F="C:/Users/Seraphim/Desktop/legend of dragoon modding"; S=$(cygpath -m "$PWD")
python src/bundled-mods/src/WaterFX-v04/build.py "$F/Severed-Chains-Source/mods/WaterFX-v03.jar" "$S/eng/lod-game-snapshot.jar;$S/eng/libs/*" "$F/Severed Chains/jdk25/bin/javac.exe" . baked WaterFX-v04.jar
