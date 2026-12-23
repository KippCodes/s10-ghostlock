#!/usr/bin/env bash
# Build the open-source exploit port and then the Android app.
set -euo pipefail

ROOT=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)

"$ROOT/s10ghostlock-port/build.sh"
"$ROOT/s10root/build.sh"

echo "[+] APK: $ROOT/s10root/s10root.apk"
