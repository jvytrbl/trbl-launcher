#!/usr/bin/env bash
# Puts the list of code to translate ahead of time where Android 15 and later look for it when an app
# is installed from a file, and signs the APK again. Without it, each screen stutters after an update
# until the phone has been charged overnight.
# Usage: tools/embed-profile.sh <built.apk> <output.apk>, after :app:app:assembleDefaultRelease
set -euo pipefail
cd "$(dirname "$0")/.."
in=$(realpath "$1"); out=$(realpath -m "$2")
sdk=${ANDROID_HOME:?}; tools=$(ls -d "$sdk"/build-tools/* | sort -V | tail -1)
rules=app/app/build/intermediates/combined_art_profile/defaultRelease/compileDefaultReleaseArtProfile/baseline-prof.txt
props=.signing/signing.properties
get() { sed -n "s/^$1=//p" "$props"; }
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
mkdir -p "$work/assets/art-profile"
"$sdk/cmdline-tools/latest/bin/profgen" bin "$rules" -a "$in" -pf v0_1_5_s \
    -o "$work/assets/art-profile/baseline.prof" -om "$work/meta"
cp "$in" "$work/app.apk"
(cd "$work" && zip -q -0 app.apk assets/art-profile/baseline.prof)
"$tools/zipalign" -f -P 16 4 "$work/app.apk" "$work/aligned.apk"
STORE_PASS=$(get storePassword) KEY_PASS=$(get keyPassword) "$tools/apksigner" sign \
    --ks ".signing/$(get storeFile)" --ks-key-alias "$(get keyAlias)" \
    --ks-pass env:STORE_PASS --key-pass env:KEY_PASS --out "$out" "$work/aligned.apk"
"$tools/apksigner" verify "$out"
