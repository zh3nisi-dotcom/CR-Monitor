#!/bin/sh
# Gradle-free build: apkres.py (manifest + resources.arsc) -> kotlinc -> d8 -> zip -> zipalign -> apksigner
set -e
VERSION=${VERSION:-1.0.0}
ROOT=$(cd "$(dirname "$0")/.." && pwd)
TC=${TC:-/home/claude/tc}
KOTLINC=$TC/kotlin/package/bin/kotlinc
STDLIB=$TC/kotlin/package/lib/kotlin-stdlib.jar
ANDROID_JAR=$TC/minapk/tools/android.jar
D8=$TC/minapk/tools/d8.jar
APKSIGNER=$TC/minapk/tools/apksigner.jar
KEYSTORE=${KEYSTORE:-/home/claude/keys/crmonitor.keystore}
B=$ROOT/build
rm -rf "$B" && mkdir -p "$B/classes" "$B/dex" "$B/apk/res/mipmap"

echo "1. manifest + resources"
python3 "$ROOT/tools/apkres.py" "$ROOT/AndroidManifest.xml" "$B/apk/AndroidManifest.xml" "$B/apk/resources.arsc" kz.crmonitor
cp "$ROOT/res/mipmap/ic_launcher.png" "$B/apk/res/mipmap/ic_launcher.png"

echo "2. kotlinc"
"$KOTLINC" -no-reflect -no-stdlib -jvm-target 1.8 -cp "$ANDROID_JAR:$STDLIB" -d "$B/classes" $(find "$ROOT/src" -name "*.kt") 2>&1 | grep -v "Picked up\|^warning:\|deprecated" || true
[ -f "$B/classes/kz/crmonitor/app/MainActivity.class" ] || { echo "compile failed"; exit 1; }

echo "3. d8"
java -cp "$D8" com.android.tools.r8.D8 --release --min-api 26 --lib "$ANDROID_JAR" --output "$B/dex" \
  $(find "$B/classes" -name "*.class") "$STDLIB" 2>&1 | grep -v "Picked up" | grep -iv "warning" || true
[ -f "$B/dex/classes.dex" ] || { echo "dex failed"; exit 1; }
cp "$B"/dex/classes*.dex "$B/apk/"

echo "4. package"
( cd "$B/apk" && rm -f ../unsigned.apk && zip -q -X -0 ../unsigned.apk resources.arsc && zip -q -X -9 -r ../unsigned.apk AndroidManifest.xml classes*.dex res )
python3 "$ROOT/tools/zipalign.py" "$B/unsigned.apk" "$B/aligned.apk"

echo "5. sign"
OUT=$ROOT/releases/CR-Monitor-v$VERSION.apk
mkdir -p "$ROOT/releases"
java -jar "$APKSIGNER" sign --v4-signing-enabled false --ks "$KEYSTORE" --ks-pass env:KS_PASS --key-pass env:KS_PASS --out "$OUT" "$B/aligned.apk" 2>&1 | grep -v "Picked up" || true
java -jar "$APKSIGNER" verify --verbose "$OUT" 2>&1 | grep -v "Picked up" | head -6
ls -la "$OUT"
