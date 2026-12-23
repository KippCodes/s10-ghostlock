#!/usr/bin/env bash
# Build s10root.apk without Gradle.
# Uses ANDROID_HOME, ANDROID_NDK_HOME/NDK_ROOT, JAVA_HOME, or the portable
# toolchain in $HOME/.cache/s10root-toolchain (see README).
# S10 Root: open-source port run through Shizuku shell, then a built-in
# memory-only root daemon (no Magisk). Requires Shizuku started from Wireless debugging.
set -euo pipefail

HERE=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
PROJECT_ROOT=$(cd -- "$HERE/.." && pwd)

TOOLCHAIN=${S10ROOT_TOOLCHAIN:-$HOME/.cache/s10root-toolchain}
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}

JDK=${S10ROOT_JDK:-${JAVA_HOME:-$TOOLCHAIN/jdk}}
if [ ! -x "$JDK/bin/javac" ] && [ -x "$TOOLCHAIN/jdk/bin/javac" ]; then
    JDK=$TOOLCHAIN/jdk
fi
[ -x "$JDK/bin/javac" ] || { echo "missing JDK (set JAVA_HOME or S10ROOT_JDK)" >&2; exit 1; }

BT=${S10ROOT_BUILD_TOOLS:-}
if [ -z "$BT" ] && [ -x "$TOOLCHAIN/bt-extract/android-15/aapt2" ]; then
    BT=$TOOLCHAIN/bt-extract/android-15
fi
if [ -z "$BT" ] && [ -n "$SDK" ]; then
    if [ -x "$SDK/build-tools/35.0.0/aapt2" ]; then
        BT=$SDK/build-tools/35.0.0
    else
        for dir in "$SDK"/build-tools/*; do
            if [ -x "$dir/aapt2" ]; then
                BT=$dir
            fi
        done
    fi
fi
[ -n "$BT" ] || { echo "missing Android build-tools (set S10ROOT_BUILD_TOOLS or ANDROID_HOME)" >&2; exit 1; }

PLATFORM_DIR=${S10ROOT_PLATFORM_DIR:-}
if [ -z "$PLATFORM_DIR" ] && [ -f "$TOOLCHAIN/plat-extract/android-35/android.jar" ]; then
    PLATFORM_DIR=$TOOLCHAIN/plat-extract/android-35
fi
if [ -z "$PLATFORM_DIR" ] && [ -n "$SDK" ] && [ -f "$SDK/platforms/android-35/android.jar" ]; then
    PLATFORM_DIR=$SDK/platforms/android-35
fi
[ -n "$PLATFORM_DIR" ] || { echo "missing Android platform android-35 (set S10ROOT_PLATFORM_DIR or ANDROID_HOME)" >&2; exit 1; }
ANDROID_JAR=$PLATFORM_DIR/android.jar

for cmd in zip unzip sha256sum; do
    command -v "$cmd" >/dev/null 2>&1 || { echo "missing build command: $cmd" >&2; exit 1; }
done
for tool in "$JDK/bin/javac" "$JDK/bin/java" "$JDK/bin/jar" "$JDK/bin/keytool" \
            "$BT/aapt2" "$BT/aidl" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$ANDROID_JAR"; do
    [ -e "$tool" ] || { echo "missing build tool: $tool" >&2; exit 1; }
done
export JAVA_HOME="$JDK"
export PATH="$JDK/bin:$PATH"

# Open-source port + built-in root daemon (no Magisk, no prebuilt exploit).
EXPLOIT="$PROJECT_ROOT/s10ghostlock-port/out/s10ghostlock_s10"
[ -f "$EXPLOIT" ] || { echo "missing exploit binary: $EXPLOIT (run s10ghostlock-port/build.sh first, or ./build.sh from the repo root)" >&2; exit 1; }
NDK=${S10ROOT_NDK:-${NDK_ROOT:-${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}}}
if [ -z "$NDK" ] && [ -x "$TOOLCHAIN/android-ndk-r27c/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android31-clang" ]; then
    NDK=$TOOLCHAIN/android-ndk-r27c
fi
NDK_CC=
if [ -n "$NDK" ]; then
    NDK_CC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android31-clang"
fi
[ -n "$NDK_CC" ] && [ -x "$NDK_CC" ] || { echo "missing NDK clang (set NDK_ROOT, ANDROID_NDK_HOME, or S10ROOT_NDK)" >&2; exit 1; }
"$NDK_CC" -O2 -o "$HERE/native/s10su" "$HERE/native/s10su.c"
"$NDK_CC" -static -O2 -s -o "$HERE/native/s10binmgr" "$HERE/native/s10binmgr.c"

PAYLOAD_FILES=(
    "$EXPLOIT:s10phys"
    "$HERE/native/s10su:s10su"
    "$HERE/native/s10binmgr:s10binmgr"
    "$HERE/payload/rootd_setup.sh:rootd_setup.sh"
)
for spec in "${PAYLOAD_FILES[@]}"; do
    src=${spec%%:*}
    [ -f "$src" ] || { echo "missing payload source: $src" >&2; exit 1; }
done

BUILD="$HERE/build"
OUT="$HERE/s10root.apk"
rm -rf "$BUILD"
mkdir -p "$BUILD"/{gen,classes,dex,res,payload,assets,apk}

# ---------------------------------------------------------------- payload zip

for spec in "${PAYLOAD_FILES[@]}"; do
    src=${spec%%:*}
    rel=${spec#*:}
    mkdir -p "$BUILD/payload/$(dirname "$rel")"
    cp "$src" "$BUILD/payload/$rel"
done

(
    cd "$BUILD/payload"
    find . -type f ! -name manifest.txt | sed 's|^\./||' | LC_ALL=C sort | \
    while IFS= read -r rel; do
        hash=$(sha256sum "$rel" | awk '{print $1}')
        size=$(stat -c %s "$rel")
        printf '%s  %s  %s\n' "$hash" "$size" "$rel"
    done
) > "$BUILD/manifest.txt"
mv "$BUILD/manifest.txt" "$BUILD/payload/manifest.txt"

(
    cd "$BUILD/payload"
    find . -type f | sed 's|^\./||' | LC_ALL=C sort | \
        zip -q -X "$BUILD/assets/payload.zip" -@
)

# ---------------------------------------------------------------- aidl + resources

"$BT/aidl" --lang=java -I"$HERE/aidl" -o"$BUILD/gen" \
    "$HERE/aidl/com/beyond1q/s10root/IS10RootCallback.aidl" \
    "$HERE/aidl/com/beyond1q/s10root/IS10RootShell.aidl"

"$BT/aapt2" compile --dir "$HERE/res" -o "$BUILD/res/res.zip"
"$BT/aapt2" link \
    -o "$BUILD/apk/unsigned.apk" \
    -I "$ANDROID_JAR" \
    --manifest "$HERE/AndroidManifest.xml" \
    -R "$BUILD/res/res.zip" \
    -A "$BUILD/assets" \
    --java "$BUILD/gen" \
    --auto-add-overlay

# ---------------------------------------------------------------- java + dex

find "$HERE/java" "$BUILD/gen" -name '*.java' | LC_ALL=C sort > "$BUILD/sources.txt"
"$JDK/bin/javac" \
    -source 8 -target 8 -Xlint:-options \
    -encoding UTF-8 \
    -classpath "$ANDROID_JAR:$HERE/libs/*" \
    -d "$BUILD/classes" \
    @"$BUILD/sources.txt"

"$JDK/bin/jar" cf "$BUILD/classes.jar" -C "$BUILD/classes" .

"$BT/d8" \
    --min-api 31 \
    --lib "$ANDROID_JAR" \
    --output "$BUILD/dex" \
    "$BUILD/classes.jar" \
    "$HERE/libs/api-13.1.5.jar" \
    "$HERE/libs/provider-13.1.5.jar" \
    "$HERE/libs/aidl-13.1.5.jar" \
    "$HERE/libs/shared-13.1.5.jar" \
    "$HERE/libs/androidx-annotation-1.3.0.jar"

# ---------------------------------------------------------------- package + sign

cp "$BUILD/apk/unsigned.apk" "$BUILD/apk/unaligned.apk"
(
    cd "$BUILD/dex"
    zip -q -X "$BUILD/apk/unaligned.apk" classes*.dex
)

"$BT/zipalign" -f -p 4 "$BUILD/apk/unaligned.apk" "$BUILD/apk/aligned.apk"

KEYSTORE="$HERE/debug.keystore"
if [ ! -f "$KEYSTORE" ]; then
    "$JDK/bin/keytool" -genkeypair \
        -keystore "$KEYSTORE" \
        -storepass android -keypass android \
        -alias s10root -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=S10 Root Debug,O=Beyond1Q,C=US" >/dev/null 2>&1
fi

"$BT/apksigner" sign \
    --ks "$KEYSTORE" --ks-key-alias s10root \
    --ks-pass pass:android --key-pass pass:android \
    --min-sdk-version 31 \
    --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
    --out "$OUT" \
    "$BUILD/apk/aligned.apk"

unzip -Z1 "$OUT" > "$BUILD/apk/entries.txt"
grep -qx 'classes.dex' "$BUILD/apk/entries.txt" || { echo "missing classes.dex in APK" >&2; exit 1; }
grep -qx 'assets/payload.zip' "$BUILD/apk/entries.txt" || { echo "missing assets/payload.zip in APK" >&2; exit 1; }
ACTUAL_PAYLOAD=$(unzip -Z1 "$BUILD/assets/payload.zip" | LC_ALL=C sort)
EXPECTED_PAYLOAD=$({
    for spec in "${PAYLOAD_FILES[@]}"; do
        printf '%s\n' "${spec#*:}"
    done
    printf '%s\n' manifest.txt
} | LC_ALL=C sort)
[ "$ACTUAL_PAYLOAD" = "$EXPECTED_PAYLOAD" ] || {
    echo "payload.zip entries do not match PAYLOAD_FILES" >&2
    exit 1
}
UNEXPECTED_SHIZUKU=$(unzip -Z1 "$BUILD/assets/payload.zip" | grep -i 'shizuku' | grep -vxE 'shizuku_(setup|root)\.sh' || true)
if [ -n "$UNEXPECTED_SHIZUKU" ]; then
    echo "unexpected Shizuku payload entry: $UNEXPECTED_SHIZUKU" >&2
    exit 1
fi

"$BT/zipalign" -c -p 4 "$OUT" >/dev/null || { echo "zipalign check failed" >&2; exit 1; }
"$BT/apksigner" verify --verbose --print-certs "$OUT"
echo "built: $OUT"
