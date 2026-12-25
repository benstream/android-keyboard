#!/usr/bin/env bash
# Checks libasr4all.so inside an APK: it must export only JNI_OnLoad, so that its ggml cannot mix with
# the older ggml in libjni_latinime.so.
set -euo pipefail

APK="$1"
ABI="${2:-arm64-v8a}"
BIN=$(echo "$ANDROID_HOME"/ndk/28.2.13676358/toolchains/llvm/prebuilt/*/bin)
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

if grep -rlI '^version https://git-lfs.github.com/spec' native/jni/src/asr4all; then
  echo "The files above are Git LFS placeholders instead of source code" >&2
  exit 1
fi

unzip -q "$APK" "lib/$ABI/*" -d "$WORK"
LIB="$WORK/lib/$ABI/libasr4all.so"

EXPORTED=$("$BIN/llvm-nm" -D --defined-only --format=just-symbols "$LIB")
if [ "$EXPORTED" != "JNI_OnLoad" ]; then
  echo "libasr4all.so must export only JNI_OnLoad, but it exports:" >&2
  echo "$EXPORTED" >&2
  exit 1
fi

NEEDED=$("$BIN/llvm-readelf" --needed-libs "$LIB" | grep '\.so' | tr -d ' ' | sort | paste -sd' ')
for name in $NEEDED; do
  case "$name" in
    libc.so|libdl.so|liblog.so|libm.so) ;;
    *) echo "libasr4all.so needs an unexpected library: $name" >&2; exit 1 ;;
  esac
done

# JNI_OnLoad fails if the APK's Asr4AllNative class lacks one of these functions
KOTLIN=voiceinput-shared/src/main/java/org/futo/voiceinput/shared/asr4all/Asr4AllNative.kt
EXPECTED=$(sed -n 's/^ *external fun \([A-Za-z]*\)(.*/\1/p' "$KOTLIN" | sort | paste -sd' ')
"$ANDROID_HOME/build-tools/37.0.0/dexdump" "$APK" > "$WORK/classes.txt"
PACKAGED=$(awk -F"'" '
  /Class descriptor/ { inside = ($2 == "Lorg/futo/voiceinput/shared/asr4all/Asr4AllNative;") }
  inside && /^ +name +:/ { name = $2 }
  inside && /^ +access +:.*NATIVE/ { print name }' "$WORK/classes.txt" | sort | paste -sd' ')
if [ "$PACKAGED" != "$EXPECTED" ]; then
  echo "Asr4AllNative in the APK has the native functions: $PACKAGED" >&2
  echo "It must have: $EXPECTED" >&2
  exit 1
fi
echo "Asr4AllNative has all native functions: $PACKAGED"

SIZE=$(unzip -v "$APK" "lib/$ABI/libasr4all.so" | awk '/libasr4all/ {print $1 " bytes, " $3 " bytes inside the APK"}')
echo "libasr4all.so exports only JNI_OnLoad and needs $NEEDED"
echo "libasr4all.so: $SIZE"
echo "libasr4all.so ($ABI): $SIZE" >> "${GITHUB_STEP_SUMMARY:-/dev/null}"
