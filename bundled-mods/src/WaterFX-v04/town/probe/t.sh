# t.sh outprefix "cuts of run 1" "cuts of run 2": both runs at once
cd "C:/Users/Seraphim/AppData/Local/Temp/claude/s/895277550598/scratchpad"; p=$1; shift; a=(); n=0
for c in "$@"; do s=""; for k in $c; do case $k in *:*) s="$s;$k:0:68,88";; *) s="$s;$k:0:0:68,88";; esac; done; rm -rf "out/fulltoggle$p$n"; a+=("fulltoggle$p$n=${s#;}"); n=$((n+1)); done
python run.py "${a[@]}" 2>&1 | grep -E "SKIP|Except|unavail|kept|TIMEOUT|error"; f=(); for i in $(seq 0 $((n-1))); do f+=(fulltoggle$p$i); done; python sheet.py g$p "${f[@]}"; df -h . | tail -1
