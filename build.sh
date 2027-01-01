#!/bin/sh
# Builds float-translate-gemini.apk. Needs a JDK and the Android SDK (platform 34, build-tools 34.0.0).
set -eu
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
TOOLS="$SDK/build-tools/34.0.0"
JAR="$SDK/platforms/android-34/android.jar"
KEY="$HOME/.android/debug.keystore"

rm -rf build && mkdir -p build/gen build/classes
# Self-check, also needs Python 3. Android has org.json built in, but a laptop needs its jar: JSON_JAR=/path/to/json.jar ./build.sh
if [ -n "${JSON_JAR:-}" ]; then
    javac -nowarn -cp "$JSON_JAR:$JAR" -d build/test src/app/floattranslate/Gemini.java test/GeminiTest.java
    java -cp "build/test:$JSON_JAR" app.floattranslate.GeminiTest
    python3 test/history_test.py
fi

"$TOOLS/aapt2" compile --dir res -o build/res.zip
"$TOOLS/aapt2" link -I "$JAR" --manifest AndroidManifest.xml \
    --rename-manifest-package app.floattranslate.gemini --java build/gen -o build/app.zip build/res.zip
# -parameters: without names, d8 34 crashes on anonymous classes compiled by newer JDKs.
javac -parameters -Xlint:all,-options,-serial --release 11 -cp "$JAR" -d build/classes $(find src build/gen -name '*.java')
"$TOOLS/d8" --lib "$JAR" --min-api 26 --output build $(find build/classes -name '*.class')
(cd build && zip -q app.zip classes.dex)
"$TOOLS/zipalign" -f 4 build/app.zip build/aligned.apk

# Keep this key: phones only accept an update signed with the same one.
[ -f "$KEY" ] || { mkdir -p "$HOME/.android"; keytool -genkeypair -keystore "$KEY" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"; }
"$TOOLS/apksigner" sign --ks "$KEY" --ks-pass pass:android --out float-translate-gemini.apk build/aligned.apk
echo "Built float-translate-gemini.apk"
