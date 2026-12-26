#!/bin/bash
set -e

rm -rf build/apk/* build/obj/* build/dex/* build/resources.zip build/classes.jar build/aapt_rules.pro build/mapping.txt app-debug.apk*
mkdir -p build/gen build/obj build/dex build/apk

MIN_API=$(grep -o 'minSdkVersion="[0-9]*"' app/src/main/AndroidManifest.xml | grep -o '[0-9]*' | head -n 1)
MIN_API=${MIN_API:-24}

echo "=== 1. Compiling Resources (AAPT2) ==="
aapt2 compile --dir app/src/main/res -o build/resources.zip
aapt2 link -I libs/android.jar \
    --manifest app/src/main/AndroidManifest.xml \
    -A app/src/main/assets \
    --java build/gen \
    --proguard build/aapt_rules.pro \
    -o build/apk/app.unsigned.apk \
    build/resources.zip --auto-add-overlay

echo "=== 2. Compiling Java Source Files ==="
javac --release 8 -d build/obj \
    -cp libs/android.jar \
    app/src/main/java/com/example/nothingkeyboard/*.java

echo "=== 3. Shrinking, Obfuscating & Converting to DEX (R8, min-api $MIN_API) ==="
jar cf build/classes.jar -C build/obj .
java -cp tools/r8.jar com.android.tools.r8.R8 \
    --release \
    --min-api "$MIN_API" \
    --lib libs/android.jar \
    --pg-conf build/aapt_rules.pro \
    --pg-conf proguard-rules.pro \
    --pg-map-output build/mapping.txt \
    --output build/dex \
    build/classes.jar

cp build/dex/classes*.dex build/apk/

echo "=== 4. Adding DEX to APK ==="
cd build/apk
zip -u app.unsigned.apk classes*.dex
cd ../../

echo "=== 5. Aligning & Signing APK ==="
zipalign -f 4 build/apk/app.unsigned.apk build/apk/app.aligned.apk

if [ -f "$HOME/.nk_signing.env" ]; then
    . "$HOME/.nk_signing.env"
fi
KEYSTORE_FILE="${KEYSTORE_FILE:-debug.keystore}"
KEYSTORE_ALIAS="${KEYSTORE_ALIAS:-androiddebugkey}"
export KEYSTORE_PASS="${KEYSTORE_PASS:-android}"

if [ ! -f "$KEYSTORE_FILE" ]; then
    keytool -genkey -v -keystore "$KEYSTORE_FILE" \
        -alias "$KEYSTORE_ALIAS" -storepass:env KEYSTORE_PASS \
        -keypass:env KEYSTORE_PASS -keyalg RSA -keysize 2048 \
        -validity 10000 -dname "CN=AndroidDebug,O=Android,C=US"
fi

apksigner sign --ks "$KEYSTORE_FILE" \
    --ks-key-alias "$KEYSTORE_ALIAS" \
    --ks-pass env:KEYSTORE_PASS \
    --out app-debug.apk \
    build/apk/app.aligned.apk

zipalign -c 4 app-debug.apk
apksigner verify app-debug.apk
if [ -d /sdcard/Download ]; then
    cp -f ./app-debug.apk /sdcard/Download/NothingKeyboard.apk
fi

echo "SUCCESS: Created & Verified R8-Protected Nothing Keyboard APK!"
