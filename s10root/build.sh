#!/usr/bin/env bash
# Build s10root.apk with Gradle, Jetpack Compose, and Miuix.
# Uses ANDROID_HOME, NDK_ROOT/ANDROID_NDK_HOME, JAVA_HOME (JDK 21+), or the
# portable toolchain in $HOME/.cache/s10root-toolchain (see README).
# S10 Root: open-source port run through Shizuku shell, then a built-in
# memory-only root daemon (no Magisk). Requires Shizuku started from Wireless debugging.
set -euo pipefail

HERE=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
PROJECT_ROOT=$(cd -- "$HERE/.." && pwd)

TOOLCHAIN=${S10ROOT_TOOLCHAIN:-$HOME/.cache/s10root-toolchain}
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$TOOLCHAIN/sdk}}
[ -d "$SDK" ] || { echo "missing Android SDK (set ANDROID_HOME)" >&2; exit 1; }
export ANDROID_HOME="$SDK"
export ANDROID_SDK_ROOT="$SDK"

JDK=""
for candidate in "${S10ROOT_JDK:-}" "${JAVA_HOME:-}" "$TOOLCHAIN/jdk21" "$TOOLCHAIN/jdk"; do
    [ -n "$candidate" ] && [ -x "$candidate/bin/javac" ] && [ -x "$candidate/bin/java" ] || continue
    major=$("$candidate/bin/java" -version 2>&1 | awk -F'"' '/version/ { split($2, v, "."); print v[1]; exit }')
    if [ "${major:-0}" -ge 21 ] 2>/dev/null; then
        JDK=$candidate
        break
    fi
done
[ -n "$JDK" ] || { echo "JDK 21 or newer required (set JAVA_HOME or S10ROOT_JDK)" >&2; exit 1; }
export JAVA_HOME="$JDK"
export PATH="$JDK/bin:$PATH"

BT=${S10ROOT_BUILD_TOOLS:-$SDK/build-tools/36.1.0}
[ -x "$BT/aapt2" ] || { echo "missing Android build-tools 36.1.0 (set S10ROOT_BUILD_TOOLS or ANDROID_HOME)" >&2; exit 1; }
if [ ! -f "$SDK/platforms/android-37.0/android.jar" ] && [ ! -f "$SDK/platforms/android-37/android.jar" ]; then
    echo "missing Android platform 37 (install platforms;android-37.0)" >&2
    exit 1
fi

for cmd in zip unzip sha256sum; do
    command -v "$cmd" >/dev/null 2>&1 || { echo "missing build command: $cmd" >&2; exit 1; }
done
for tool in "$JDK/bin/java" "$JDK/bin/keytool" "$BT/zipalign" "$BT/apksigner"; do
    [ -e "$tool" ] || { echo "missing build tool: $tool" >&2; exit 1; }
done

VERSION_ARGS=()
if [ -n "${S10ROOT_VERSION_NAME:-}" ]; then
    VERSION_ARGS+=("-Ps10rootVersionName=$S10ROOT_VERSION_NAME")
fi
if [ -n "${S10ROOT_VERSION_CODE:-}" ]; then
    case "$S10ROOT_VERSION_CODE" in
        ''|*[!0-9]*) echo "S10ROOT_VERSION_CODE must be a positive integer" >&2; exit 1 ;;
    esac
    VERSION_ARGS+=("-Ps10rootVersionCode=$S10ROOT_VERSION_CODE")
fi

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
"$NDK_CC" -shared -fPIC -O2 -s -o "$HERE/native/s10exec.so" "$HERE/native/s10exec.c" -ldl

PAYLOAD_FILES=(
    "$EXPLOIT:s10phys"
    "$HERE/native/s10su:s10su"
    "$HERE/native/s10binmgr:s10binmgr"
    "$HERE/native/s10exec.so:s10exec.so"
    "$HERE/payload/rootd_setup.sh:rootd_setup.sh"
)
for spec in "${PAYLOAD_FILES[@]}"; do
    src=${spec%%:*}
    [ -f "$src" ] || { echo "missing payload source: $src" >&2; exit 1; }
done

STAGE="$HERE/build-payload"
ASSETS="$HERE/payload-assets"
OUT="$HERE/s10root.apk"
rm -rf "$STAGE" "$ASSETS" "$HERE/build"
mkdir -p "$STAGE/payload" "$ASSETS"

# ---------------------------------------------------------------- payload zip

for spec in "${PAYLOAD_FILES[@]}"; do
    src=${spec%%:*}
    rel=${spec#*:}
    mkdir -p "$STAGE/payload/$(dirname "$rel")"
    cp "$src" "$STAGE/payload/$rel"
done

(
    cd "$STAGE/payload"
    find . -type f ! -name manifest.txt | sed 's|^\./||' | LC_ALL=C sort | \
    while IFS= read -r rel; do
        hash=$(sha256sum "$rel" | awk '{print $1}')
        size=$(stat -c %s "$rel")
        printf '%s  %s  %s\n' "$hash" "$size" "$rel"
    done
) > "$STAGE/manifest.txt"
mv "$STAGE/manifest.txt" "$STAGE/payload/manifest.txt"

(
    cd "$STAGE/payload"
    find . -type f | sed 's|^\./||' | LC_ALL=C sort | \
        zip -q -X "$STAGE/payload.zip" -@
)
cp "$STAGE/payload.zip" "$ASSETS/payload.zip"

# ---------------------------------------------------------------- Gradle app build

GRADLE="$HERE/gradlew"
if [ -x "$TOOLCHAIN/gradle-9.7.0/bin/gradle" ]; then
    GRADLE="$TOOLCHAIN/gradle-9.7.0/bin/gradle"
fi
"$GRADLE" -p "$HERE" --console=plain "${VERSION_ARGS[@]}" :assembleRelease

UNSIGNED="$HERE/build/outputs/apk/release/s10root-release-unsigned.apk"
[ -f "$UNSIGNED" ] || { echo "missing Gradle release output: $UNSIGNED" >&2; exit 1; }

# ---------------------------------------------------------------- align + sign

"$BT/zipalign" -f -p 4 "$UNSIGNED" "$STAGE/aligned.apk"

if [ -n "${S10ROOT_KEYSTORE:-}" ]; then
    KEYSTORE=$S10ROOT_KEYSTORE
    [ -f "$KEYSTORE" ] || { echo "missing release keystore: $KEYSTORE" >&2; exit 1; }
    [ -n "${S10ROOT_KEYSTORE_PASSWORD:-}" ] || { echo "missing S10ROOT_KEYSTORE_PASSWORD for release signing" >&2; exit 1; }
    [ -n "${S10ROOT_KEY_ALIAS:-}" ] || { echo "missing S10ROOT_KEY_ALIAS for release signing" >&2; exit 1; }
    KEY_ALIAS=$S10ROOT_KEY_ALIAS
    KS_PASS_ARG="env:S10ROOT_KEYSTORE_PASSWORD"
    if [ -n "${S10ROOT_KEY_PASSWORD:-}" ]; then
        KEY_PASS_ARG="env:S10ROOT_KEY_PASSWORD"
    else
        KEY_PASS_ARG="$KS_PASS_ARG"
    fi
else
    KEYSTORE="$HERE/debug.keystore"
    KEY_ALIAS=s10root
    if [ ! -f "$KEYSTORE" ]; then
        "$JDK/bin/keytool" -genkeypair \
            -keystore "$KEYSTORE" \
            -storepass android -keypass android \
            -alias s10root -keyalg RSA -keysize 2048 -validity 10000 \
            -dname "CN=S10 Root Debug,O=Beyond1Q,C=US" >/dev/null 2>&1
    fi
    KS_PASS_ARG="pass:android"
    KEY_PASS_ARG="pass:android"
fi

"$BT/apksigner" sign \
    --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
    --ks-pass "$KS_PASS_ARG" --key-pass "$KEY_PASS_ARG" \
    --min-sdk-version 31 \
    --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
    --out "$OUT" \
    "$STAGE/aligned.apk"

# ---------------------------------------------------------------- verify APK

unzip -Z1 "$OUT" > "$STAGE/entries.txt"
grep -qE '^classes[0-9]*\.dex$' "$STAGE/entries.txt" || { echo "missing classes.dex in APK" >&2; exit 1; }
grep -qx 'assets/payload.zip' "$STAGE/entries.txt" || { echo "missing assets/payload.zip in APK" >&2; exit 1; }
unzip -p "$OUT" assets/payload.zip > "$STAGE/packaged-payload.zip"
cmp -s "$ASSETS/payload.zip" "$STAGE/packaged-payload.zip" || { echo "packaged payload.zip differs from staged payload" >&2; exit 1; }
ACTUAL_PAYLOAD=$(unzip -Z1 "$STAGE/packaged-payload.zip" | LC_ALL=C sort)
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
UNEXPECTED_SHIZUKU=$(unzip -Z1 "$STAGE/packaged-payload.zip" | grep -i 'shizuku' | grep -vxE 'shizuku_(setup|root)\.sh' || true)
if [ -n "$UNEXPECTED_SHIZUKU" ]; then
    echo "unexpected Shizuku payload entry: $UNEXPECTED_SHIZUKU" >&2
    exit 1
fi

"$BT/zipalign" -c -p 4 "$OUT" >/dev/null || { echo "zipalign check failed" >&2; exit 1; }
"$BT/apksigner" verify --verbose --print-certs "$OUT"
echo "built: $OUT"
