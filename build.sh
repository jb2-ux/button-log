#!/usr/bin/env bash
# Builds Button Log without Gradle: aapt + javac + d8/dx + zipalign + apksigner.
#
# Works with either:
#   - the Android SDK (set ANDROID_HOME; needs platforms;android-36 and a build-tools version), or
#   - Debian/Ubuntu packages: apt install aapt zipalign apksigner dalvik-exchange openjdk-17-jdk-headless
#     plus an android.jar for API 36 (set ANDROID_JAR).
#
# Signing: set KEYSTORE, KS_PASS and KEY_ALIAS to sign with your own key. If KEYSTORE is not set,
# a local key is created in ./local.keystore (git-ignored). Keep whichever key you use: Android
# only installs an update over an existing install if it is signed with the same key.
set -euo pipefail
cd "$(dirname "$0")"

die() { echo "build.sh: $*" >&2; exit 1; }

# ---- locate tools -----------------------------------------------------------
BT=""
if [ -n "${ANDROID_HOME:-}" ] && [ -d "$ANDROID_HOME/build-tools" ]; then
  BT="$ANDROID_HOME/build-tools/$(ls "$ANDROID_HOME/build-tools" | sort -V | tail -1)"
fi
tool() {   # prefer SDK build-tools, then PATH
  if [ -n "$BT" ] && [ -x "$BT/$1" ]; then echo "$BT/$1"; elif command -v "$1" >/dev/null; then command -v "$1"; fi
}
AAPT=$(tool aapt);          [ -n "$AAPT" ] || die "aapt not found"
ZIPALIGN=$(tool zipalign);  [ -n "$ZIPALIGN" ] || die "zipalign not found"
APKSIGNER=$(tool apksigner); [ -n "$APKSIGNER" ] || die "apksigner not found"
D8=$(tool d8)
DX=$(command -v dalvik-exchange || true)
[ -n "$D8" ] || [ -n "$DX" ] || die "need d8 (SDK build-tools) or dalvik-exchange"

if [ -z "${ANDROID_JAR:-}" ] && [ -n "${ANDROID_HOME:-}" ]; then
  ANDROID_JAR="$ANDROID_HOME/platforms/android-36/android.jar"
fi
[ -f "${ANDROID_JAR:-}" ] || die "set ANDROID_JAR to an API 36 android.jar (or ANDROID_HOME to your SDK)"
# Resources can be linked against an older android.jar if your aapt is too old for API 36
RES_JAR=${RES_JAR:-$ANDROID_JAR}

OUT=build
rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/obj"

# ---- compile ----------------------------------------------------------------
"$AAPT" package -f -m -J "$OUT/gen" -M AndroidManifest.xml -S res -I "$RES_JAR"
javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 \
  -bootclasspath "$ANDROID_JAR" -classpath "$ANDROID_JAR" \
  -d "$OUT/obj" $(find src "$OUT/gen" -name '*.java')

if [ -n "$D8" ]; then
  "$D8" --release --min-api 31 --lib "$ANDROID_JAR" --output "$OUT" $(find "$OUT/obj" -name '*.class')
else
  "$DX" --dex --min-sdk-version=26 --output="$OUT/classes.dex" "$OUT/obj"
fi

# ---- package ----------------------------------------------------------------
"$AAPT" package -f -M AndroidManifest.xml -S res -A assets -I "$RES_JAR" -F "$OUT/unsigned.apk"
(cd "$OUT" && "$AAPT" add -f unsigned.apk classes.dex >/dev/null)
"$ZIPALIGN" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

# ---- sign -------------------------------------------------------------------
if [ -z "${KEYSTORE:-}" ]; then
  KEYSTORE=local.keystore
  KS_PASS=${KS_PASS:-buttonlog-local}
  KEY_ALIAS=${KEY_ALIAS:-buttonlog}
  if [ ! -f "$KEYSTORE" ]; then
    echo "No KEYSTORE set: creating $KEYSTORE for local builds."
    keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" -alias "$KEY_ALIAS" \
      -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Button Log local build" >/dev/null
  fi
fi
: "${KS_PASS:?set KS_PASS for your keystore}"
: "${KEY_ALIAS:?set KEY_ALIAS for your keystore}"
"$APKSIGNER" sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --key-pass "pass:${KEY_PASS:-$KS_PASS}" \
  --ks-key-alias "$KEY_ALIAS" --out "$OUT/ButtonLog.apk" "$OUT/aligned.apk"
"$APKSIGNER" verify "$OUT/ButtonLog.apk"
echo "Built $OUT/ButtonLog.apk"
