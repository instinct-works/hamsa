#!/bin/bash
# Builds Hamsa with the Android SDK command line tools only (no Gradle).
# Needs: ANDROID_JAR (platform android.jar), BUILD_TOOLS dir, JDK 17 on PATH.
set -e
ANDROID_JAR=${ANDROID_JAR:?set ANDROID_JAR to .../platforms/android-35/android.jar}
BT=${BUILD_TOOLS:?set BUILD_TOOLS to .../build-tools/35.0.0}
KS=${KEYSTORE:?set KEYSTORE to your release keystore}
KSPASS=${KSPASS:?set KSPASS}
mkdir -p build/gen build/classes build/dex
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
  --java build/gen --min-sdk-version 26 --target-sdk-version 35 \
  --version-code 1 --version-name 1.0 build/res.zip
javac -encoding UTF-8 --release 8 -classpath "$ANDROID_JAR" -d build/classes \
  $(find java build/gen -name '*.java')
"$BT/d8" --release --min-api 26 --lib "$ANDROID_JAR" --output build/dex \
  $(find build/classes -name '*.class')
cp build/base.apk build/unsigned.apk
( cd build/dex && zip -q ../unsigned.apk classes.dex )
"$BT/zipalign" -p -f 4 build/unsigned.apk build/aligned.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KSPASS" --key-pass "pass:$KSPASS" \
  --v1-signing-enabled true --v2-signing-enabled true \
  --out build/hamsa-1.0.apk build/aligned.apk
echo "built build/hamsa-1.0.apk"
