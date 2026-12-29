#!/bin/bash
# Publishes the current version and asks everyone who has the app to update:  ./release.sh "What's new"
# The app can't be used until it is updated, and shows "What's new" on its update screen.
# Raise VERSION_CODE and VERSION_NAME in build.sh first.
set -euo pipefail
cd "$(dirname "$0")"
# Muadhin 1.7 and older look for updates at muadhin-releases, this repo's old name, which GitHub forwards here.
# Never create a new repo with that name, or those phones stop getting updates.
REPO=ammarabdulaziz/muadhin
./build.sh
APK="$(ls -t out/*.apk | head -1)"
read -r CODE NAME < <("${ANDROID_HOME:-$HOME/Library/Android/sdk}/build-tools/36.0.0/aapt2" dump badging "$APK" \
    | sed -nE "1s/.*versionCode='([0-9]+)' versionName='([^']+)'.*/\1 \2/p")
cp "$APK" build/Muadhin.apk
python3 -c 'import json, sys; c, n, h, w = sys.argv[1:]; print(json.dumps({"versionCode": int(c), "versionName": n, "sha256": h, "notes": w}))' \
    "$CODE" "$NAME" "$(shasum -a 256 build/Muadhin.apk | cut -d' ' -f1)" "${1:-}" > build/version.json
GH_TOKEN="$(gh auth token -u ammarabdulaziz)" gh release create "v$NAME" build/Muadhin.apk build/version.json \
    --repo "$REPO" --title "Muadhin $NAME" --notes "${1:-}" --latest
