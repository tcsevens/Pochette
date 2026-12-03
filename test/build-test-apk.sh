#!/usr/bin/env bash
# Builds a test APK that installs NEXT TO the Play Store version: other package name (app.pochette.tv.dev) and the label
# "Pochette (test)". Signed with the local debug key of build.sh (never upload.jks). Output: PochetteTest.apk
set -euo pipefail
cd "$(dirname "$0")/.."
ANDROID_JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
AAPT_JAR=${AAPT_JAR:-/home/claude/tools/sdk/android-34.jar}
[ -f "$AAPT_JAR" ] || AAPT_JAR=$ANDROID_JAR
B=build-test; rm -rf $B; mkdir -p $B/gen $B/classes $B/dex $B/res
cp -r res/. $B/res/
sed -i 's#<string name="app_name">Pochette</string>#<string name="app_name">Pochette (test)</string>#' $B/res/values/strings.xml
aapt package -f -m -J $B/gen -M AndroidManifest.xml -S $B/res -I "$AAPT_JAR" --rename-manifest-package app.pochette.tv.dev -F $B/unsigned.apk
javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 -bootclasspath "$ANDROID_JAR" -classpath "$ANDROID_JAR" \
      -d $B/classes $(find src $B/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=24 --output=$B/dex/classes.dex $B/classes
(cd $B/dex && aapt add ../unsigned.apk classes.dex >/dev/null)
zipalign -f -p 4 $B/unsigned.apk $B/aligned.apk
KS=pochette.keystore
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storepass pochette -keypass pochette -alias pochette \
          -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Pochette" >/dev/null 2>&1
fi
apksigner sign --ks "$KS" --ks-pass pass:pochette --key-pass pass:pochette --ks-key-alias pochette \
          --out PochetteTest.apk $B/aligned.apk
rm -rf $B
apksigner verify PochetteTest.apk && echo "OK -> $(pwd)/PochetteTest.apk"
