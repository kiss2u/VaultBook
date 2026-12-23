#!/usr/bin/env bash
# Offline build: aapt2 -> javac -> R8 -> zipalign -> apksigner.
# No AndroidX / Gradle plugins / network required (only Android SDK build-tools 34).
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_HOME:-/opt/android-sdk}"
BT="$SDK/build-tools/34.0.0"
AJAR="$SDK/platforms/android-34/android.jar"
NAME="VaultBook-1.0.37"
KS="app/keystore/vaultbook.jks"
KS_PASS="${KEYSTORE_PASSWORD:-android}"  # release: set KEYSTORE_PASSWORD secret; default only for generated debug keystore
LIBS="app/libs/zxingcpp-classes.jar:app/libs/kotlin-stdlib-2.4.20.jar"

bash scripts/fetch-deps.sh
mkdir -p build/gen build/dex dist
# Always start from clean class output: stale anonymous classes break d8 on this toolchain.
python3 - <<'PY'
import shutil, os
for d in ["build/classes", "build/gen", "build/dex", "build/apk-lib"]:
    shutil.rmtree(d, ignore_errors=True)
    os.makedirs(d, exist_ok=True)
PY

echo "[1/6] aapt2 compile"
"$BT/aapt2" compile --dir app/src/main/res -o build/res.zip

echo "[2/6] aapt2 link"
"$BT/aapt2" link --java build/gen -o build/base.apk -I "$AJAR" \
  --manifest app/src/main/AndroidManifest.xml build/res.zip \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 38 --version-name "1.0.37" --no-version-vectors

echo "[3/6] javac"
# -source/-target 8 + -g:none keeps d8 happy with this toolchain.
mkdir -p build/classes
find app/src/main/java -name '*.java' > build/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -g:none -classpath "$AJAR:$LIBS" \
  -d build/classes @build/sources.txt build/gen/com/vaultbook/app/R.java

cat > build/r8.pro <<'PRO'
-keep class com.vaultbook.app.** { *; }
# JNI native signatures + reflective lookup of readYBuffer by name.
-keepclasseswithmembernames class zxingcpp.** { native <methods>; }
-keepclassmembers class zxingcpp.** { *; }
-keep class zxingcpp.BarcodeReader* { *; }
# Load-time stub for androidx.camera.core.ImageProxy, referenced only by
# BarcodeReader.read(ImageProxy) (never called); kept so verification resolves.
-keep class androidx.camera.core.** { *; }
# BarcodeReader.read(ImageProxy) is never called; the app feeds gray planes
# through readYBuffer instead, so CameraX is not needed on device.
-dontwarn androidx.camera.core.**
-dontwarn kotlin.**
-dontwarn org.jetbrains.annotations.**
PRO

echo "[4/6] R8 (shrink + dex)"
if java -cp "$BT/lib/d8.jar" com.android.tools.r8.R8 --release --min-api 26 \
    --lib "$AJAR" --output build/dex --pg-conf build/r8.pro \
    $(find build/classes -name '*.class') \
    app/libs/zxingcpp-classes.jar app/libs/kotlin-stdlib-2.4.20.jar; then
  echo "  R8 ok: $(stat -c%s build/dex/classes.dex) bytes"
else
  echo "  R8 failed; falling back to d8 (no shrinking)"
  python3 - <<'PY'
import shutil, os
shutil.rmtree("build/dex", ignore_errors=True)
os.makedirs("build/dex", exist_ok=True)
PY
  "$BT/d8" --lib "$AJAR" --min-api 26 --output build/dex \
    $(find build/classes -name '*.class') \
    app/libs/zxingcpp-classes.jar app/libs/kotlin-stdlib-2.4.20.jar
fi

echo "[5/6] package + align"
cp build/base.apk build/app-unsigned.apk
(cd build && zip -q app-unsigned.apk classes.dex -j dex/classes.dex)
mkdir -p build/apk-lib/lib/arm64-v8a
cp app/src/main/jniLibs/arm64-v8a/libzxingcpp_android.so build/apk-lib/lib/arm64-v8a/
(cd build/apk-lib && zip -q -0 ../app-unsigned.apk lib/arm64-v8a/libzxingcpp_android.so)
"$BT/zipalign" -f -p 4 build/app-unsigned.apk build/app-aligned.apk

echo "[6/6] sign"
if [ ! -f "$KS" ]; then
  echo "creating debug keystore"
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -keystore "$KS" -alias vaultbook -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=VaultBook, OU=Personal, O=VaultBook, L=Local, ST=Local, C=CN"
fi
"$BT/apksigner" sign --ks "$KS" --ks-key-alias vaultbook \
  --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --out "dist/$NAME.apk" build/app-aligned.apk
"$BT/apksigner" verify --verbose "dist/$NAME.apk" | head -5

echo "OK -> dist/$NAME.apk ($(stat -c%s dist/$NAME.apk) bytes)"
