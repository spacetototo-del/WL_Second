#!/bin/bash
# 성록세컨 APK 빌드 (Gradle 없이 SDK 도구만 사용)
set -e
cd "$(dirname "$0")"
SDK="/c/Users/MyComputer/AppData/Local/Android/Sdk"
BT="$SDK/build-tools/34.0.0"
AJ="$SDK/platforms/android-34/android.jar"

rm -rf build assets && mkdir -p build/cls build/gen assets
cp ../app/index.html ../app/anthropic.js ../app/icon-192.png assets/

[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -alias seko -keyalg RSA -keysize 2048 \
  -validity 10000 -storepass android -keypass android -dname "CN=seko" >/dev/null 2>&1

"$BT/aapt2.exe" compile --dir res -o build/res.zip
"$BT/aapt2.exe" link -o build/base.apk -I "$AJ" --manifest AndroidManifest.xml -R build/res.zip -A assets \
  --java build/gen --min-sdk-version 26 --target-sdk-version 34 --version-code 1 --version-name 0.1.0 --auto-add-overlay

javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp "$AJ" -d build/cls $(find src build/gen -name '*.java')
(cd build/cls && java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --lib "$AJ" --output .. $(find . -name '*.class'))

cd build
cp base.apk unsigned.apk
jar uf unsigned.apk classes.dex
"$BT/zipalign.exe" -f -p 4 unsigned.apk aligned.apk
java -jar "$BT/lib/apksigner.jar" sign --ks ../debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out ../seko.apk aligned.apk
cd ..
ls -la seko.apk
