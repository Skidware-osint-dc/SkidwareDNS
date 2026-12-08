#!/usr/bin/env bash
# Build SkidwareDNS. Signing is optional:
#   SKID_KEYSTORE, SKID_STOREPASS, SKID_KEYPASS, SKID_KEY_ALIAS
# If those are missing, an unsigned APK is written instead.
# NEVER generate a keystore into the repo. NEVER hardcode passwords.
set -euo pipefail

# Maven Central / GitHub Releases return 429 when main + tag workflows overlap.
curl_fetch() {
  local out="$1" url="$2"
  curl -fL --retry 8 --retry-all-errors --retry-delay 5 --retry-max-time 180 \
    --connect-timeout 20 -o "$out" "$url"
}

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
SDK_ROOT="${ANDROID_SDK_ROOT:-/opt/android-sdk}"
BUILD_TOOLS="$SDK_ROOT/build-tools/34.0.0"
PLATFORM_JAR="$SDK_ROOT/platforms/android-34/android.jar"

# d8 8.2 NPEs on anonymous classes ($1.class) produced by JDK 21 javac -source 8.
# Compile with JDK 11; keep JAVA_HOME (21) on PATH for apksigner.
if [ -n "${JAVA_HOME_11_X64:-}" ] && [ -x "${JAVA_HOME_11_X64}/bin/javac" ]; then
  JAVAC_BIN="${JAVA_HOME_11_X64}/bin/javac"
elif [ -x /usr/lib/jvm/jdk-11/bin/javac ]; then
  JAVAC_BIN=/usr/lib/jvm/jdk-11/bin/javac
elif [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
  JAVAC_BIN="$JAVA_HOME/bin/javac"
else
  JAVAC_BIN="$(command -v javac)"
fi
export PATH="${JAVA_HOME:-}/bin:$BUILD_TOOLS:$PATH"
echo "javac: $JAVAC_BIN"

VERSION_CODE="${SKID_VERSION_CODE:-640}"
VERSION_NAME="${SKID_VERSION_NAME:-6.4.0-skid}"
OUT_APK="${SKID_OUT_APK:-$PROJECT_DIR/SkidwareDNS.apk}"
UNSIGNED_APK="${SKID_UNSIGNED_APK:-$PROJECT_DIR/SkidwareDNS-unsigned.apk}"
KEYSTORE="${SKID_KEYSTORE:-$PROJECT_DIR/skidwaredns-release.jks}"
KEY_ALIAS="${SKID_KEY_ALIAS:-skidkey}"
STOREPASS="${SKID_STOREPASS:-}"
KEYPASS="${SKID_KEYPASS:-$STOREPASS}"

WORK_DIR="${SKID_WORK_DIR:-/tmp/skidwaredns_build}"
rm -rf "$WORK_DIR"
mkdir -p "$WORK_DIR/compiled_res" "$WORK_DIR/gen" "$WORK_DIR/classes" "$WORK_DIR/dex" "$WORK_DIR/apk"

echo "[1/6] Compiling Android resources with aapt2..."
aapt2 compile --dir "$PROJECT_DIR/app/src/main/res" -o "$WORK_DIR/compiled_res/res.zip"

echo "[2/6] Linking resources & AndroidManifest.xml with aapt2..."
aapt2 link \
  -I "$PLATFORM_JAR" \
  --manifest "$PROJECT_DIR/app/src/main/AndroidManifest.xml" \
  --java "$WORK_DIR/gen" \
  --min-sdk-version 24 \
  --target-sdk-version 34 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  -o "$WORK_DIR/apk/unsigned_unaligned.apk" \
  "$WORK_DIR/compiled_res/res.zip"

echo "[3/6] Compiling Java source files against Android API 34..."
JSCH_JAR="$PROJECT_DIR/app/libs/jsch-0.1.55.jar"
find "$PROJECT_DIR/app/src/main/java" "$WORK_DIR/gen" -name "*.java" > "$WORK_DIR/sources.txt"
"$JAVAC_BIN" \
  -source 8 -target 8 \
  -bootclasspath "$PLATFORM_JAR" \
  -encoding UTF-8 \
  -classpath "$PLATFORM_JAR:$JSCH_JAR" \
  -d "$WORK_DIR/classes" \
  @"$WORK_DIR/sources.txt"

echo "[4/6] Dexing bytecode with d8 (min-api 24)..."
jar cf "$WORK_DIR/app_classes.jar" -C "$WORK_DIR/classes" .
d8 \
  --release \
  --min-api 24 \
  --lib "$PLATFORM_JAR" \
  --output "$WORK_DIR/dex" \
  "$WORK_DIR/app_classes.jar" \
  "$JSCH_JAR"

(cd "$WORK_DIR/dex" && zip -q "$WORK_DIR/apk/unsigned_unaligned.apk" classes*.dex)

echo "[4b/6] Embedding official Tor daemon (Guardian Project libtor.so)..."
TOR_VER="${SKID_TOR_VER:-0.4.9.18.1}"
TOR_AAR="$WORK_DIR/tor-android-${TOR_VER}.aar"
TOR_SHA1="${SKID_TOR_SHA1:-191b082ac388d8f17a844dcf8bc400273d9f331b}"
curl_fetch "$TOR_AAR" \
  "https://repo1.maven.org/maven2/info/guardianproject/tor-android/${TOR_VER}/tor-android-${TOR_VER}.aar"
GOT_SHA1="$(sha1sum "$TOR_AAR" | awk '{print $1}')"
if [ "$GOT_SHA1" != "$TOR_SHA1" ]; then
  echo "ERROR: tor-android AAR sha1 mismatch (got $GOT_SHA1 want $TOR_SHA1)"
  exit 1
fi
mkdir -p "$WORK_DIR/nativelib/lib/arm64-v8a" "$WORK_DIR/nativelib/lib/armeabi-v7a"
unzip -p "$TOR_AAR" jni/arm64-v8a/libtor.so > "$WORK_DIR/nativelib/lib/arm64-v8a/libtor.so"
unzip -p "$TOR_AAR" jni/armeabi-v7a/libtor.so > "$WORK_DIR/nativelib/lib/armeabi-v7a/libtor.so"
test -s "$WORK_DIR/nativelib/lib/arm64-v8a/libtor.so"
test -s "$WORK_DIR/nativelib/lib/armeabi-v7a/libtor.so"
(cd "$WORK_DIR/nativelib" && zip -q -r "$WORK_DIR/apk/unsigned_unaligned.apk" lib)
rm -f "$TOR_AAR"

echo "[4c/6] Embedding official i2pd 3.0.0 (Purple I2P Android binaries)..."
I2PD_VER="${SKID_I2PD_VER:-3.0.0}"
I2PD_ZIP="$WORK_DIR/i2pd_${I2PD_VER}_android_binary.zip"
I2PD_SHA256="${SKID_I2PD_SHA256:-38b7ab84347153bd048134d6d2a13a7582a70b0c90d2e63261608223e752b9d6}"
curl_fetch "$I2PD_ZIP" \
  "https://github.com/PurpleI2P/i2pd-android/releases/download/${I2PD_VER}/i2pd_${I2PD_VER}_android_binary.zip"
GOT_I2PD="$(sha256sum "$I2PD_ZIP" | awk '{print $1}')"
if [ "$GOT_I2PD" != "$I2PD_SHA256" ]; then
  echo "ERROR: i2pd android zip sha256 mismatch (got $GOT_I2PD want $I2PD_SHA256)"
  exit 1
fi
mkdir -p "$WORK_DIR/i2pd_unpack" "$WORK_DIR/assetroot/assets/i2pd"
unzip -qo "$I2PD_ZIP" -d "$WORK_DIR/i2pd_unpack"
cp "$WORK_DIR/i2pd_unpack/i2pd-aarch64" "$WORK_DIR/nativelib/lib/arm64-v8a/libi2pd.so"
cp "$WORK_DIR/i2pd_unpack/i2pd-armv7l" "$WORK_DIR/nativelib/lib/armeabi-v7a/libi2pd.so"
test -s "$WORK_DIR/nativelib/lib/arm64-v8a/libi2pd.so"
test -s "$WORK_DIR/nativelib/lib/armeabi-v7a/libi2pd.so"
if [ -d "$WORK_DIR/i2pd_unpack/certificates" ]; then
  cp -a "$WORK_DIR/i2pd_unpack/certificates" "$WORK_DIR/assetroot/assets/i2pd/"
fi

echo "[4d/6] Embedding official Xray-core (android-arm64-v8a)..."
XRAY_VER="${SKID_XRAY_VER:-v26.11.9}"
XRAY_ZIP="$WORK_DIR/Xray-android-arm64-v8a.zip"
XRAY_SHA256="${SKID_XRAY_SHA256:-edcefc25b9b3195b11e18624c8269a969d6aabc39c6298a9a5ab29de15d46f3b}"
curl_fetch "$XRAY_ZIP" \
  "https://github.com/XTLS/Xray-core/releases/download/${XRAY_VER}/Xray-android-arm64-v8a.zip"
GOT_XRAY="$(sha256sum "$XRAY_ZIP" | awk '{print $1}')"
if [ "$GOT_XRAY" != "$XRAY_SHA256" ]; then
  echo "ERROR: Xray android zip sha256 mismatch (got $GOT_XRAY want $XRAY_SHA256)"
  exit 1
fi
mkdir -p "$WORK_DIR/xray_unpack" "$WORK_DIR/assetroot/assets/xray"
unzip -qo "$XRAY_ZIP" -d "$WORK_DIR/xray_unpack"
cp "$WORK_DIR/xray_unpack/xray" "$WORK_DIR/nativelib/lib/arm64-v8a/libxray.so"
test -s "$WORK_DIR/nativelib/lib/arm64-v8a/libxray.so"
if [ -f "$WORK_DIR/xray_unpack/geoip.dat" ]; then
  cp "$WORK_DIR/xray_unpack/geoip.dat" "$WORK_DIR/assetroot/assets/xray/"
fi
if [ -f "$WORK_DIR/xray_unpack/geosite.dat" ]; then
  cp "$WORK_DIR/xray_unpack/geosite.dat" "$WORK_DIR/assetroot/assets/xray/"
fi

echo "[4e/6] Embedding official Hysteria (android-arm64 + armv7)..."
HY_TAG="${SKID_HY_TAG:-app/v2.14.0}"
HY64="$WORK_DIR/hysteria-android-arm64"
HY32="$WORK_DIR/hysteria-android-armv7"
HY64_SHA256="${SKID_HY64_SHA256:-7d3c67ed4e2e537d72006b06d17019db5ee0edbda566141b14cf575eeeecd9eb}"
HY32_SHA256="${SKID_HY32_SHA256:-610e9730285621837c3cbd3486f40cd51a3b53cd06c46ca948db8a5dfe4bdddf}"
curl_fetch "$HY64" \
  "https://github.com/HyNetworks/hysteria/releases/download/${HY_TAG}/hysteria-android-arm64"
curl_fetch "$HY32" \
  "https://github.com/HyNetworks/hysteria/releases/download/${HY_TAG}/hysteria-android-armv7"
GOT_HY64="$(sha256sum "$HY64" | awk '{print $1}')"
GOT_HY32="$(sha256sum "$HY32" | awk '{print $1}')"
if [ "$GOT_HY64" != "$HY64_SHA256" ]; then
  echo "ERROR: hysteria-android-arm64 sha256 mismatch (got $GOT_HY64 want $HY64_SHA256)"
  exit 1
fi
if [ "$GOT_HY32" != "$HY32_SHA256" ]; then
  echo "ERROR: hysteria-android-armv7 sha256 mismatch (got $GOT_HY32 want $HY32_SHA256)"
  exit 1
fi
cp "$HY64" "$WORK_DIR/nativelib/lib/arm64-v8a/libhysteria.so"
cp "$HY32" "$WORK_DIR/nativelib/lib/armeabi-v7a/libhysteria.so"
test -s "$WORK_DIR/nativelib/lib/arm64-v8a/libhysteria.so"
test -s "$WORK_DIR/nativelib/lib/armeabi-v7a/libhysteria.so"

(cd "$WORK_DIR/nativelib" && zip -q -r "$WORK_DIR/apk/unsigned_unaligned.apk" lib)
if [ -d "$WORK_DIR/assetroot/assets" ]; then
  (cd "$WORK_DIR/assetroot" && zip -q -r "$WORK_DIR/apk/unsigned_unaligned.apk" assets)
fi
rm -f "$I2PD_ZIP" "$XRAY_ZIP" "$HY64" "$HY32"

echo "[5/6] Aligning APK with zipalign..."
zipalign -f -p 4 "$WORK_DIR/apk/unsigned_unaligned.apk" "$WORK_DIR/apk/aligned.apk"
cp "$WORK_DIR/apk/aligned.apk" "$UNSIGNED_APK"

if [ ! -f "$KEYSTORE" ] || [ -z "$STOREPASS" ]; then
  echo "No SKID_KEYSTORE + SKID_STOREPASS — leaving UNSIGNED apk at $UNSIGNED_APK"
  echo "SUCCESS: Built unsigned Android APK -> $UNSIGNED_APK"
  exit 0
fi

echo "[6/6] Signing APK (v2 + v3) & verifying..."
mkdir -p "$(dirname "$OUT_APK")"
apksigner sign \
  --ks "$KEYSTORE" \
  --ks-key-alias "$KEY_ALIAS" \
  --ks-pass "pass:$STOREPASS" \
  --key-pass "pass:$KEYPASS" \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --v3-signing-enabled true \
  --out "$OUT_APK" \
  "$WORK_DIR/apk/aligned.apk"

apksigner verify --verbose --print-certs "$OUT_APK"
echo "SUCCESS: Built signed Android APK -> $OUT_APK"
