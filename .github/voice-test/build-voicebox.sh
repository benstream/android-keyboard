#!/usr/bin/env bash
# Builds the small app with the text boxes that the test dictates into.
set -euo pipefail
OUT="$1"
HERE="$(cd "$(dirname "$0")" && pwd)"
TOOLS="$ANDROID_HOME/build-tools/37.0.0"
JAR="$ANDROID_HOME/platforms/android-37.1/android.jar"
WORK="$(mktemp -d)"

javac -nowarn --release 11 -cp "$JAR" -d "$WORK/classes" "$HERE"/*.java
"$TOOLS/d8" --min-api 30 --lib "$JAR" --output "$WORK" $(find "$WORK/classes" -name '*.class')
"$TOOLS/aapt2" link -o "$WORK/app.apk" -I "$JAR" --manifest "$HERE/AndroidManifest.xml"
(cd "$WORK" && zip -q app.apk classes.dex)
"$TOOLS/zipalign" -f 4 "$WORK/app.apk" "$WORK/aligned.apk"
keytool -genkeypair -keystore "$WORK/key" -storepass android -keypass android -alias test \
    -dname CN=test -keyalg RSA -validity 30 2> /dev/null
"$TOOLS/apksigner" sign --ks "$WORK/key" --ks-pass pass:android --out "$OUT" "$WORK/aligned.apk"
rm -rf "$WORK"
