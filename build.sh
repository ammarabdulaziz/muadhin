#!/bin/bash
# Builds, tests and signs the app:  ./build.sh   ->  out/Muadhin-<version>.apk
set -euo pipefail
cd "$(dirname "$0")"
VERSION_CODE="${VERSION_CODE:-15}"
VERSION_NAME="${VERSION_NAME:-1.7}"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BT="$SDK/build-tools/36.0.0"
JAR="$SDK/platforms/android-36/android.jar"
KEY="${KEYSTORE_PROPERTIES:-$HOME/Keys/muadhin/keystore.properties}"

rm -rf build && mkdir -p build/gen build/classes build/test build/dex out
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml --java build/gen \
    --min-sdk-version 26 --target-sdk-version 36 \
    --version-code $VERSION_CODE --version-name $VERSION_NAME ${AAPT_EXTRA:-} build/res.zip
javac -nowarn -Xlint:-options -source 11 -target 11 -encoding UTF-8 -classpath "$JAR" -d build/classes \
    $(find src build/gen -name '*.java')
javac -encoding UTF-8 -classpath "build/classes:$JAR" -d build/test test/*.java
java -classpath "build/test:build/classes:$JAR" app.muadhin.PrayerStateTest
java -classpath "build/test:build/classes:$JAR" app.muadhin.ReminderTest
java -classpath "build/test:build/classes:$JAR" app.muadhin.WordsTest
"$BT/d8" --release --min-api 26 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f -P 16 4 build/unsigned.apk build/aligned.apk
prop() { sed -n "s/^$1=//p" "$KEY"; }
APK="out/Muadhin-$VERSION_NAME.apk"
STORE_PW="$(prop storePassword)" KEY_PW="$(prop keyPassword)" "$BT/apksigner" sign \
    --ks "$(prop storeFile)" --ks-key-alias "$(prop keyAlias)" \
    --ks-pass env:STORE_PW --key-pass env:KEY_PW --v4-signing-enabled false --out "$APK" build/aligned.apk
"$BT/apksigner" verify "$APK"
echo "Built $APK"
