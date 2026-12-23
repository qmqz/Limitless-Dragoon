# usage: play.sh scenario [jvm options]
P=C:/Users/Seraphim/AppData/Local/Temp/claude/s/438795332675/scratchpad; R="C:/Users/Seraphim/Desktop/legend of dragoon modding/Severed-Chains-Source"
J="C:/Users/Seraphim/Desktop/legend of dragoon modding/Severed Chains/jdk25/bin/java.exe"; s=$1; shift; W=$P/run-$s
if [ ! -d $W ]; then cp -r $P/run $W; powershell -NoProfile -Command "New-Item -ItemType Junction -Path '$W/files' -Target '$R/files' | Out-Null; New-Item -ItemType Junction -Path '$W/isos' -Target '$R/isos' | Out-Null"; fi
B=$P/game/build; cd $W; rm -f out/*.png
cp ${JAR:-$B/libs/lod-game-snapshot.jar} $P/jar-$s.jar
timeout ${T:-100} "$J" -Xmx2G -ea "$@" -Dtest.hidden=true -Djoml.fastmath -Djoml.sinLookup -Djoml.useMathFma --add-opens java.base/java.util=ALL-UNNAMED --add-exports java.base/jdk.internal.misc=ALL-UNNAMED --enable-native-access=ALL-UNNAMED -cp "$P/cls;$P/jar-$s.jar;$B/classes/java/test;$B/libs/libs/*" legend.game.Play $s > $P/$s.log 2>&1
echo "== $s exit $?"; grep -E "^PLAY|Audio dropout|^Exception|^\s+at legend|AssertionError|ERROR" $P/$s.log | cut -c1-260 | head -70
