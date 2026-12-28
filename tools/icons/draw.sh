#!/usr/bin/env bash
# Draws the app icon's two layers, the TV banner and the project icon from art.html. Needs Chromium.
set -euo pipefail
cd "$(dirname "$0")"
res=../../app/src/main/res
mkdir -p "$res/mipmap-xxxhdpi"

draw() { # art, width, height, file
    chromium --headless --disable-gpu --hide-scrollbars --allow-file-access-from-files \
        --default-background-color=00000000 --virtual-time-budget=2000 --window-size="$2,$3" \
        --screenshot="$(realpath -m "$4")" "file://$PWD/art.html?art=$1" 2>/dev/null
}
draw back 432 432 "$res/mipmap-xxxhdpi/icon_back.png"
draw front 432 432 "$res/mipmap-xxxhdpi/icon_front.png"
draw banner 640 360 "$res/drawable-xhdpi/banner.png"

# The project icon is an SVG by name, so the picture goes inside one.
png=$(mktemp --suffix=.png)
trap 'rm -f "$png"' EXIT
draw project 256 256 "$png"
printf '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256"><image width="256" height="256" href="data:image/png;base64,%s"/></svg>\n' \
    "$(base64 -w0 "$png")" > ../../assets/icon.svg
