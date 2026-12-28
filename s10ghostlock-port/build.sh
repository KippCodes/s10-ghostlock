#!/usr/bin/env bash
set -euo pipefail
HERE=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
NDK_ROOT=${NDK_ROOT:-${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-$HOME/.cache/s10root-toolchain/android-ndk-r27c}}}
API=${API:-31}
CC="$NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android${API}-clang"
[ -x "$CC" ] || { echo "missing NDK clang: $CC (set NDK_ROOT or ANDROID_NDK_HOME)" >&2; exit 1; }
mkdir -p "$HERE/out"

CFLAGS=(
  -O2 -pipe -fPIC -fno-plt
  -Wall -Wextra -Wno-unused-parameter -Wno-unused-function
  -DANDROID
  -Isrc
)

LDFLAGS=(
  -static
  -Wl,--gc-sections
)

SRCS=(
  "$HERE/src/main.c"
  "$HERE/src/target.c"
  "$HERE/src/slide.c"
  "$HERE/src/ashmem_probe.c"
  "$HERE/src/ashmem.c"
  "$HERE/src/cfg_rw.c"
  "$HERE/src/exploit.c"
  "$HERE/src/stage2_s10.c"
  "$HERE/src/s10phy.c"
)

LDFLAGS+=(-pthread)

echo "[*] building s10ghostlock_s10"
"$CC" "${CFLAGS[@]}" "${SRCS[@]}" -o "$HERE/out/s10ghostlock_s10" "${LDFLAGS[@]}"
echo "[+] built $HERE/out/s10ghostlock_s10"
