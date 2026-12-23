# S10 GhostLock

Experimental, memory-only root for the Samsung Galaxy S10 (`SM-G973U1`) on one
exact firmware build. This repository contains an Android app and the
open-source exploit port it runs.

> **Warning:** This is security research software. A kernel exploit can crash
> or reboot your phone. Use it only on the exact model and build below, and
> only on a phone you own and can recover. Nothing is flashed. A reboot
> restores stock.

## Status

- Target: `SM-G973U1` (`beyond1qlteue`), build
  `SP1A.210812.016.G973U1UEU9IXE1`, kernel
  `4.14.190-25741239-abG973U1UEU9IXE1`.
- Experimental. It builds, and the one-tap root flow works on the target
  device.
- Other models, builds, and kernels are not supported.
- Deep suspend and long-run stability are still under test. See
  [`s10ghostlock-port/README.md`](s10ghostlock-port/README.md).

## Repository layout

| Path | Contents |
| --- | --- |
| `s10root/` | Android app: diagnostic UI, Shizuku shell service, built-in memory-only root manager (`s10su`), and `/system/bin` mirror helper (`s10binmgr`). |
| `s10ghostlock-port/` | Open-source C port of the GhostLock chain for the target kernel. |
| `build.sh` | Builds the exploit port and then the app. |

## How it works

1. Start Shizuku in shell mode through **Wireless debugging** and grant the app
   access.
2. The app runs the exploit as uid 2000 through Shizuku. SELinux blocks the
   needed kernel primitives in the normal app domain.
3. The exploit starts a root helper. The app then runs `rootd_setup.sh` to
   start `s10su --daemon`.
4. `s10binmgr` builds a tmpfs mirror of `/system/bin` in the init and zygote
   mount namespaces. It adds `su` wrappers without changing real system files.
5. Other apps ask for root through `s10su`. Unknown apps get an Allow/Deny
   prompt.

No closed exploit binary, Magisk, or KernelSU is used. Root, mounts, and daemon
state stay in memory only.

## Requirements

### To build

- Linux x86_64
- Bash, `zip`, `unzip`, `sha256sum`, and standard coreutils
- JDK 17 or newer
- Android NDK r27c (`27.2.12479018`)
- Android SDK build-tools 35 (`aapt2`, `aidl`, `d8`, `zipalign`, `apksigner`)
- Android SDK platform 35 (`android.jar`)

### To run

- Samsung Galaxy S10 `SM-G973U1` with build
  `SP1A.210812.016.G973U1UEU9IXE1` and kernel
  `4.14.190-25741239-abG973U1UEU9IXE1`
- Android 12 or newer
- [Shizuku](https://shizuku.rikka.app/) installed and started in shell mode
  from **Wireless debugging**
- **All files access** enabled for S10 Root (see [Install and use](#install-and-use))
- `adb` to install the APK (optional)

## Build

Clone the repository and run the top-level build script:

```bash
git clone https://github.com/KippCodes/s10-ghostlock.git
cd s10-ghostlock
./build.sh
```

The script builds:

1. `s10ghostlock-port/out/s10ghostlock_s10`
2. `s10root/s10root.apk`

A GitHub Actions workflow in `.github/workflows/build.yml` runs the same
clean-clone build on pushes and pull requests.

### Toolchain settings

The build scripts accept these environment variables:

| Variable | Purpose |
| --- | --- |
| `ANDROID_HOME` or `ANDROID_SDK_ROOT` | Android SDK root. The app script prefers `build-tools/35.0.0/` and `platforms/android-35/`. |
| `ANDROID_NDK_HOME` or `ANDROID_NDK_ROOT` | Android NDK r27c root. |
| `JAVA_HOME` | JDK root. |
| `NDK_ROOT` | NDK root for both build scripts. It takes priority over `ANDROID_NDK_HOME` and `ANDROID_NDK_ROOT`. |
| `S10ROOT_TOOLCHAIN` | Portable toolchain folder. Default: `$HOME/.cache/s10root-toolchain`. |
| `S10ROOT_JDK`, `S10ROOT_BUILD_TOOLS`, `S10ROOT_PLATFORM_DIR`, `S10ROOT_NDK` | Explicit paths for individual app build tools. |

The app script also accepts this portable toolchain layout:

```text
$HOME/.cache/s10root-toolchain/
├── jdk/
├── bt-extract/android-15/
├── plat-extract/android-35/
└── android-ndk-r27c/
```

If `ANDROID_HOME`, `ANDROID_NDK_HOME`, and `JAVA_HOME` are set, you do not need
this layout.

## Install and use

```bash
adb install -r s10root/s10root.apk
```

The package ID is `com.beyond1q.s10root`. If you installed an earlier preview
build, uninstall it first. Android installs this as a separate app and does not
upgrade the old one in place.

1. Open Shizuku and start it from **Wireless debugging** (shell mode).
2. Open **S10 Root** and grant the Shizuku permission request.
3. Enable **All files access** for **S10 Root** in Android Settings. Android
   does not show a runtime prompt for this permission. On stock Android 12,
   open **Settings > Apps > Special app access > All files access > S10 Root**.
   The app needs this permission to read the grant store under
   `/sdcard/.s10root-su` and to save Allow/Deny responses.
4. Tap **Root this phone** on the Home screen.
5. When the app shows **Rooted**, open the **Root** screen to run commands or
   manage superuser grants.
6. Reboot the phone to drop root and remove all mounts.

You can also grant all-files access over adb:

```bash
adb shell appops set com.beyond1q.s10root MANAGE_EXTERNAL_STORAGE allow
```

Apps that were already running before root may need a restart to see `su`.

## Tested behavior

On the target `SM-G973U1`:

- One-tap root from a clean boot completes and starts the built-in daemon.
- Root shell commands return `uid=0(root)`.
- Root Checker Basic triggers the Allow/Deny prompt. Granting access lets it
  pass the root check.
- Java `Runtime.exec("su")` from an app process returns `uid=0(root)` after the
  zygote namespace mirror is built.
- Revoking a grant rewrites the grant store.

These results come from one device and one firmware build. They are not a
guarantee for other devices or long-term stability.

## Safety and limitations

- Use only the exact model, build, and kernel listed above. A wrong offset can
  panic the kernel.
- Nothing is flashed and the bootloader stays locked, but a kernel bug can
  still cause data loss or a boot loop. Back up important data.
- Do not use this as a daily-driver root solution while testing is incomplete.
- Deep suspend and repeated root/reboot cycles are not fully verified yet.
- The app and exploit need Shizuku in shell mode. They cannot run from the
  normal app domain on this firmware.
- SELinux is set permissive while root is active. Reboot to restore enforcing
  mode.

## License

Licensed under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE),
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), and [`LICENSES/`](LICENSES/)
for bundled third-party components and credits.
