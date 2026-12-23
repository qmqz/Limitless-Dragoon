P=C:/Users/Seraphim/AppData/Local/Temp/claude/s/438795332675/scratchpad; J="C:/Users/Seraphim/Desktop/legend of dragoon modding/Severed Chains/jdk25/bin"
B=$P/game/build; CP="$P/cls;$B/classes/java/main;$B/resources/main;$B/classes/java/test;$B/libs/libs/*"
"$J/javac.exe" -nowarn -proc:none -cp "$CP" -d $P/cls $P/ov/SdlWindow.java $P/h/legend/game/Input.java $P/h/legend/game/Play.java 2>&1 | grep -A3 error
