# S10 GhostLock

Experimental Temp Root for the Samsung Galaxy S10 (`SM-G973U1`) on one exact
firmware build. Root lives in memory only; a reboot restores stock. This
repository contains an Android app and the open-source exploit port it runs.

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
  [`s10ghostlock-port/README.md`](s10ghostlock-port/README.md) and
  [Known issues](#known-issues).

## Repository layout

| Path | Contents |
| --- | --- |
| `s10root/` | Android app (Kotlin, Jetpack Compose, Miuix): root and superuser UI, Shizuku shell service, built-in Temp Root manager (`s10su`), and `/system/bin` mirror helper (`s10binmgr`). |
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
- JDK 21 or newer
- Android NDK r27c (`27.2.12479018`)
- Android SDK build-tools 36.1.0 (`aapt2`, `zipalign`, `apksigner`)
- Android SDK platform 37.0 (`platforms;android-37.0`)
- Gradle 9.7.0 (downloaded by the included `s10root/gradlew` wrapper on first build)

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
2. `s10root/native/s10su` and `s10root/native/s10binmgr`
3. `s10root/s10root.apk` from the Gradle/Compose/Miuix app project, then aligns and signs it

The Build workflow in `.github/workflows/build.yml` runs the same clean-clone
build on pushes and pull requests and uploads a debug-signed APK artifact.
The Release workflow in `.github/workflows/release.yml` publishes a signed
GitHub Release when you push a version tag.

### Toolchain settings

The build scripts accept these environment variables:

| Variable | Purpose |
| --- | --- |
| `ANDROID_HOME` or `ANDROID_SDK_ROOT` | Android SDK root. The app needs `platforms/android-37.0` and `build-tools/36.1.0`. |
| `ANDROID_NDK_HOME` or `ANDROID_NDK_ROOT` | Android NDK r27c root. |
| `JAVA_HOME` | JDK 21+ root. Older JDKs are skipped if the portable JDK 21 is present. |
| `NDK_ROOT` | NDK root for both build scripts. It takes priority over `ANDROID_NDK_HOME` and `ANDROID_NDK_ROOT`. |
| `S10ROOT_TOOLCHAIN` | Portable toolchain folder. Default: `$HOME/.cache/s10root-toolchain`. |
| `S10ROOT_JDK`, `S10ROOT_BUILD_TOOLS`, `S10ROOT_NDK` | Explicit paths for individual app build tools. |
| `S10ROOT_VERSION_NAME`, `S10ROOT_VERSION_CODE` | Optional version overrides for the app. |
| `S10ROOT_KEYSTORE`, `S10ROOT_KEYSTORE_PASSWORD`, `S10ROOT_KEY_ALIAS`, `S10ROOT_KEY_PASSWORD` | Optional release signing settings. Without them, the build uses a local debug key. |

The app script also accepts this portable toolchain layout:

```text
$HOME/.cache/s10root-toolchain/
├── jdk21/
├── gradle-9.7.0/          (optional; otherwise gradlew downloads it)
├── sdk/
│   ├── platforms/android-37.0/
│   └── build-tools/36.1.0/
└── android-ndk-r27c/
```

If `ANDROID_HOME`, `ANDROID_NDK_HOME`, and `JAVA_HOME` are set, you do not need
this layout.

## Releases

Push a version tag to build and publish a signed GitHub Release:

```bash
git tag v1.0.0
git push origin v1.0.0
```

Tags must look like `vMAJOR.MINOR.PATCH`. The tag sets the app version. For
example, `v1.0.0` gives version name `1.0.0` and version code `10000`
(`major * 10000 + minor * 100 + patch`). Minor and patch must be 0-99, and
the version code must fit the Android limit.

The release workflow builds the exploit and app, signs the APK, checks the
package name and version, and uploads `s10root-<version>.apk` and
`SHA256SUMS` to the GitHub Release.

### Release signing

Release builds use repository secrets:

| Secret | Purpose |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | Base64-encoded PKCS12 or JKS release keystore |
| `RELEASE_KEYSTORE_PASSWORD` | Keystore password |
| `RELEASE_KEY_ALIAS` | Key alias in the keystore |
| `RELEASE_KEY_PASSWORD` | Key password |

If a secret is missing, the release job fails. Keep a safe backup of the
keystore and passwords. Without the same key, future APKs cannot update an
installed copy in place.

For local release testing, set `S10ROOT_KEYSTORE`, `S10ROOT_KEYSTORE_PASSWORD`,
`S10ROOT_KEY_ALIAS`, and `S10ROOT_KEY_PASSWORD` before you run `./build.sh`.
Set `S10ROOT_VERSION_NAME` and `S10ROOT_VERSION_CODE` to override the manifest
version.

## Install and use

Download the latest signed APK (`s10root-<version>.apk`) from the
[Releases page](https://github.com/KippCodes/s10-ghostlock/releases), or
[build it from source](#build) and run:

```bash
adb install -r s10root/s10root.apk
```

The package ID is `com.beyond1q.s10root`. If you installed an earlier preview
build signed with a different key, uninstall it first; Android cannot update
it in place.

1. Open Shizuku and start it from **Wireless debugging** (shell mode).
2. Open **S10 Root** and grant the Shizuku permission request.
3. Enable **All files access** for **S10 Root** in Android Settings. Android
   does not show a runtime prompt for this permission. On stock Android 12,
   open **Settings > Apps > Special app access > All files access > S10 Root**.
   The app needs this permission to read the grant store under
   `/sdcard/.s10root-su` and to save Allow/Deny responses.
4. Tap **Root this phone** on the Home screen.
5. When the app shows **Root active**, open the **Root** screen to run commands
   or open **Superuser** to manage grants.
6. When another app asks for root, S10 Root opens an Allow/Deny prompt. Pick a
   duration (10 minutes to 24 hours, or **Forever**), then tap **Grant** or
   **Deny**.
7. Reboot the phone to drop root and remove all mounts. A normal reboot works.
   The Home screen also has a **Reboot to remove root** button (see
   [Known issues](#known-issues)).

You can also grant all-files access over adb:

```bash
adb shell appops set com.beyond1q.s10root MANAGE_EXTERNAL_STORAGE allow
```

Apps that were already running before root may need a restart to see `su`.

## Tested behavior

On the target `SM-G973U1`:

- One-tap root from a clean boot completes and starts the built-in daemon.
- The Home screen shows the device cards, target check, and Shizuku bridge.
  **Copy details** copies the full device details to the clipboard.
- The **Root** screen runs commands as `uid=0(root)` (`id` works), clears the
  command field, and disables **Run command** when the field is empty.
- Unknown apps trigger the Allow/Deny prompt. A grant appears in the
  **Superuser** screen with its expiry time, and **Revoke** removes it.
- Concurrent `su` calls from one app share one prompt and one decision. With
  four waiting Root Checker calls, one prompt opened and the grant store got
  one row.
- Java `Runtime.exec("su")` from an app process returns `uid=0(root)` after the
  zygote namespace mirror is built.

These results come from one device and one firmware build. They are not a
guarantee for other devices or long-term stability.

## Known issues

- Root Checker Basic triggers the Allow prompt and the grant is saved, but
  after you tap **Grant** it still shows "Sorry! Root access is not properly
  installed on this device." The cause is not yet known.
- After the Allow/Deny prompt closes, Android can return to S10 Root instead
  of the app that asked for root.
- A real button-triggered reboot with **Reboot to remove root** has not been
  confirmed yet. Use a normal phone reboot to remove root.
- Some secondary actions, such as Logs copy, terminal error output, and the
  prompt timeout, are not verified yet.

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
- The superuser grant store is on shared storage. `/sdcard/.s10root-su` and
  its `req`, `resp`, and `grants.db` entries are created with modes 0777 and
  0666. Any app with All files access can edit `grants.db` and grant itself
  root, so the Allow/Deny prompt is not a security boundary against those
  apps.

## License

Licensed under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE),
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), and [`LICENSES/`](LICENSES/)
for bundled third-party components and credits.
