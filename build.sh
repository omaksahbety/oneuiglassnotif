#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:?set ANDROID_HOME}
BT=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
JAR=$(ls -d "$SDK"/platforms/android-* | sort -V | tail -1)/android.jar
rm -rf out && mkdir -p out/stubs out/classes out/dex
javac --release 17 -d out/stubs $(find stubs -name '*.java')
javac -source 17 -target 17 -classpath "$JAR:out/stubs" -d out/classes $(find src -name '*.java')
"$BT/d8" --release --min-api 33 --lib "$JAR" --classpath out/stubs --output out/dex $(find out/classes -name '*.class')
"$BT/aapt2" compile --dir res -o out/res.zip
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -A assets -o out/unsigned.apk out/res.zip
(cd out/dex && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 out/unsigned.apk out/aligned.apk
[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias debug -keyalg RSA -keysize 2048 -validity 10000 -dname CN=Debug
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --out out/NotificationCenter.apk out/aligned.apk
echo out/NotificationCenter.apk
