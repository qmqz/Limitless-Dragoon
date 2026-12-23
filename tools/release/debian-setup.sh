set -e
export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -y -qq git curl unzip zip ca-certificates mesa-utils libgl1-mesa-dri libgl1 libegl1 libgles2 xvfb x11-utils imagemagick xdotool libasound2t64 libpulse0 2>&1 | tail -3
git config --global --add safe.directory '*'
cd /root
git clone -q "/mnt/c/Users/Seraphim/Desktop/legend of dragoon modding/Severed-Chains-Source/.claude/platform-builds" limitless-dragoon
cd limitless-dragoon; git switch -q -c linux-fixes; git log --oneline -1
glxinfo -B | grep -E 'renderer|version|Accel' || true
