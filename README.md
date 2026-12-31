# S10 GhostLock

[![Latest release](https://img.shields.io/github/v/release/KippCodes/s10-ghostlock?style=flat-square&label=release)](https://github.com/KippCodes/s10-ghostlock/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/KippCodes/s10-ghostlock/total?style=flat-square)](https://github.com/KippCodes/s10-ghostlock/releases)
[![License](https://img.shields.io/github/license/KippCodes/s10-ghostlock?style=flat-square)](LICENSE)
[![Android 12+](https://img.shields.io/badge/android-12%2B-3ddc84?style=flat-square&logo=android&logoColor=white)](#requirements)
[![Discord](https://img.shields.io/badge/Discord-join-5865F2?style=flat-square&logo=discord&logoColor=white)](https://discord.gg/YgpPRYHmFy)

Experimental Temp Root for the Samsung Galaxy S10 (`SM-G973U1` and
`SM-G973U`) and Galaxy S10e (`SM-G970U`) on three exact firmware builds. Root
lives in memory only; a reboot restores stock. This repository contains an
Android app and the open-source exploit port it runs.

> **Warning:** This is security research software. A kernel exploit can crash
> or reboot your phone. Use it only on the exact model and build below, and
> only on a phone you own and can recover. Nothing is flashed. A reboot
> restores stock.
>
> **S10e warning:** Do not press **Root this phone** again while root is
> already active. On the S10e this can reboot the phone. This will be fixed in
> the next update.

## Screenshots

<table>
<tr>
<td align="center"><img src="docs/screenshots/home.png" width="300" alt="S10 Root Home screen"><br>Home</td>
<td align="center"><img src="docs/screenshots/root.png" width="300" alt="Root shell"><br>Root shell</td>
</tr>
<tr>
<td align="center"><img src="docs/screenshots/prompt.png" width="300" alt="Superuser request prompt"><br>Superuser request</td>
<td align="center"><img src="docs/screenshots/superuser.png" width="300" alt="Superuser grants"><br>Superuser</td>
</tr>
</table>

## Status

- Targets:
  - `SM-G973U1` (`beyond1qlteue`), build
    `SP1A.210812.016.G973U1UEU9IXE1`, kernel
    `4.14.190-25741239-abG973U1UEU9IXE1`
  - `SM-G973U` (`beyond1qlte`), build
    `SP1A.210812.016.G973USQU9IXE2`, kernel
    `4.14.190-25741239-abG973USQU9IXE2`
  - `SM-G970U` (`beyond0qlte`), build
    `SP1A.210812.016.G970USQU9IXE2`, kernel
    `4.14.190-25741239-abG970USQU9IXE2`
- Experimental. It builds, and the one-tap root flow works on the `SM-G973U1`
  target (v1.2.0) and the `SM-G973U` target (`G973USQU9IXE2`, tested on a
  phone and rooted successfully). `SM-G970U` support is in the normal build
  starting with v1.2.1. The S10e result is tester reported by
  [jedederrick-hash](https://github.com/jedederrick-hash) on
  [#1](https://github.com/KippCodes/s10-ghostlock/issues/1); it has not been
  tested on an S10e by the maintainer.
- Other models, builds, and kernels are not supported.
- Deep suspend, repeated reboots, and the Allow/Deny prompt return were tested
  on the `SM-G973U1` target device for v1.2.0 (see
  [Tested behavior](#tested-behavior)).
  Root attempts can still miss at random and reboot the phone, and long-run
  stability is not verified. See
  [`s10ghostlock-port/README.md`](s10ghostlock-port/README.md) and
  [Safety and limitations](#safety-and-limitations).

## Repository layout

| Path | Contents |
| --- | --- |
| `s10root/` | Android app (Kotlin, Jetpack Compose, Miuix): root and superuser UI, Shizuku shell service, built-in Temp Root manager (`s10su`), and `/system/bin` mirror helper (`s10binmgr`). |
| `s10ghostlock-port/` | Open-source C port of the GhostLock chain for the target kernel. |
| `docs/screenshots/` | App screenshots used in this README. |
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

No closed exploit binary, Magisk, or KernelSU is used.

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
  `4.14.190-25741239-abG973U1UEU9IXE1`, Samsung Galaxy S10 `SM-G973U` with
  build `SP1A.210812.016.G973USQU9IXE2` and kernel
  `4.14.190-25741239-abG973USQU9IXE2`, or Samsung Galaxy S10e `SM-G970U`
  with build `SP1A.210812.016.G970USQU9IXE2` and kernel
  `4.14.190-25741239-abG970USQU9IXE2`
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

### Toolchain settings

Both build scripts find the NDK with `NDK_ROOT`, `ANDROID_NDK_HOME`,
`ANDROID_NDK_ROOT`, or `$HOME/.cache/s10root-toolchain/android-ndk-r27c`. The
app script also uses `ANDROID_HOME` (or `ANDROID_SDK_ROOT`) and `JAVA_HOME`
(JDK 21+), and checks the portable folder `$HOME/.cache/s10root-toolchain`
(override with `S10ROOT_TOOLCHAIN`) for `jdk21/`, `gradle-9.7.0/`, and `sdk/`.
Individual app tool paths can be set with `S10ROOT_JDK`,
`S10ROOT_BUILD_TOOLS`, and `S10ROOT_NDK`. `S10ROOT_VERSION_NAME` and
`S10ROOT_VERSION_CODE` override the app version. Without a release keystore,
the build uses a local debug key.

## Releases

The Release workflow in `.github/workflows/release.yml` builds, signs, and
publishes a GitHub Release when you push a version tag such as `v1.1.0`. The
tag sets the app version: `v1.1.0` gives version name `1.1.0` and version code
`10100` (`major * 10000 + minor * 100 + patch`; minor and patch are 0-99).
Each release contains `s10root-<version>.apk` and `SHA256SUMS`.

Release builds use the repository secrets `RELEASE_KEYSTORE_BASE64` (a
Base64-encoded PKCS12 or JKS keystore), `RELEASE_KEYSTORE_PASSWORD`,
`RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD`. The job fails if a secret is
missing. Keep a safe backup of the keystore and
passwords; without the same key, future APKs cannot update an installed copy.
For local release builds, set `S10ROOT_KEYSTORE`, `S10ROOT_KEYSTORE_PASSWORD`,
`S10ROOT_KEY_ALIAS`, and `S10ROOT_KEY_PASSWORD` before you run `./build.sh`.

## Install and use

[**Download the latest APK**](https://github.com/KippCodes/s10-ghostlock/releases/latest)
from the [Releases page](https://github.com/KippCodes/s10-ghostlock/releases), or
[build it from source](#build) (`s10root/s10root.apk`). Install it with:

```bash
adb install -r <apk-file>
```

The package ID is `com.beyond1q.s10root`.

1. Open Shizuku and start it from **Wireless debugging** (shell mode).
2. Open **S10 Root** and grant the Shizuku permission request.
3. Enable **All files access** for **S10 Root** in Android Settings. Android
   does not show a runtime prompt for this permission. On stock Android 12,
   open **Settings > Apps > Special app access > All files access > S10 Root**.
   The app needs this permission to read the grant store under
   `/sdcard/.s10root-su` and to save Allow/Deny responses.
4. Tap **Root this phone** on the Home screen. On an S10e, do not tap it
   again while root is already active; this can reboot the phone (see
   [Known issues](#known-issues)).
5. When the app shows **Root active**, open the **Root** screen to run commands
   or open **Superuser** to manage grants.
6. When another app asks for root, S10 Root opens an Allow/Deny prompt. Pick a
   duration (10 minutes to 24 hours, or **Forever**), then tap **Grant** or
   **Deny**.
7. Reboot the phone to drop root and remove all mounts. Tap **Reboot to remove
   root** on the Home screen and confirm, or use a normal reboot.

You can also grant all-files access over adb:

```bash
adb shell appops set com.beyond1q.s10root MANAGE_EXTERNAL_STORAGE allow
```

Apps that were already running before root may need a restart to see `su`.

## Tested behavior

On the target `SM-G973U1`:

- One-tap root from a clean boot completes and starts the built-in daemon.
- Root shell commands run as `uid=0(root)` in the shell SELinux domain, so
  Binder-backed commands (`pm`, `am`, `settings`, and similar) work.
- `adb shell` then `su` gives an interactive root shell with a controlling
  TTY, job control, and working Ctrl-C. Exit codes pass back to the shell.
- Root Checker triggers the Allow prompt and passes its root check after you
  tap **Grant**.
- RFM Radio 0.11.0 (`com.vlad805.fmradio`) passes its root check and runs its
  native hardware probe from app-private storage.
- Concurrent `su` calls from one app share one prompt and one decision.
- **Reboot to remove root** reboots the phone. Root, the daemon, and all
  mounts are gone after reboot.
- Java `Runtime.exec("su")` from an app process returns `uid=0(root)` after the
  zygote namespace mirror is built.
- v1.2.0: the Allow/Deny prompt opens in its own task. After **Grant** or
  **Deny**, Android returns to the app that asked for root, not to S10 Root
  (tested with Root Checker Pro, including after a fresh boot).
- v1.2.0: reboots (the **Reboot to remove root** button, a normal `adb
  reboot`, and reboots after a missed exploit run) came back clean each time
  they were checked: SELinux enforcing, no `su`, no daemon, and no mounts.
- v1.2.0 deep sleep: with root active, on battery, screen off, and the
  exploit's helper sysctls restored (see [Known issues](#known-issues)), the
  phone completed 91 deep suspend/resume cycles in about 3 minutes with no
  kernel panic and no reboot (`/sys/power/suspend_stats/success=91`,
  `suspend_stats.fail=33` in total, including the earlier freeze aborts and
  Wi-Fi wakeup aborts; `PM: suspend entry (deep)` and `PM: suspend exit` in
  dmesg). The cycles were short (about 0.5 s asleep) because Wi-Fi and modem
  PCIe wake IRQs fired about once per second. After resume, the daemon was
  alive and `su` returned `uid=0(root)`.
- v1.2.0 root attempts: 2 of 9 attempts succeeded, each on the first attempt
  of a fresh boot. 5 missed and rebooted the phone; 2 missed without a reboot
  and parked the exploit until the app timed out. A miss could repeat on the
  next boot; a later fresh-boot attempt worked.

On the `SM-G970U` (tester report by
[jedederrick-hash](https://github.com/jedederrick-hash) on
[#1](https://github.com/KippCodes/s10-ghostlock/issues/1); not tested on an
S10e by the maintainer):

- v1.2.1 (merged from the `s10e-test-1` test build): one-tap root from a
  clean boot completed on the first try with `uid=0(root)` and SELinux
  permissive. The bootloader stayed locked, the Knox warranty bit stayed 0,
  verified boot stayed green, and vbmeta and the firmware build stayed
  unchanged.
- Pressing **Root this phone** again while the root session was active
  rebooted the phone. The phone booted back to clean stock: uid 2000, SELinux
  enforcing, bootloader locked, Knox warranty bit 0, verified boot green, and
  original vbmeta unchanged. Both boot-reason properties reported "reboot".
- Deep suspend, repeated attempts, and long-run stability were not tested on
  the S10e.

These results come from one `SM-G973U1` device and one tester `SM-G970U`
device; the `SM-G973U` target has also been tested on a phone and rooted
successfully. These results are not a guarantee for other devices or
long-term stability.

## Known issues

- S10e: do not press **Root this phone** again while root is already active.
  It can reboot the phone; the phone boots back to clean stock. Reboot to
  remove root first, or leave the active session alone. This will be fixed in
  the next update.
- Root attempts are unreliable: the exploit fire step can miss at random. A
  miss either reboots the phone or parks the exploit until the app times out
  ("root helper did not come up"). Reboot the phone and run **Root this
  phone** again.
- While root is active, the exploit points `/proc/sys/kernel/modprobe` and
  `/proc/sys/kernel/core_pattern` at `/data/local/tmp/m.sh`, a helper script
  that never exits. A module autoload can then block the calling thread (seen
  in SystemServer) and deep suspend aborts with "tasks refusing to freeze".
  To test deep sleep with root active, restore the sysctls as root (for
  example, `echo /sbin/modprobe > /proc/sys/kernel/modprobe` and `echo core >
  /proc/sys/kernel/core_pattern`), kill leftover `m.sh` processes, and turn
  the screen off. A reboot resets all of this.
- Right after a fresh-boot root flow, S10 Root can show **Ready to start**
  while root is active, because the app process started before the su mirror
  existed. Close and reopen S10 Root to refresh the status. On an S10e, do
  not press **Root this phone** again in this state; it can reboot the phone
  (see the S10e bullet above).
- Samsung DEFEX SafePlace still kills a uid-0 process that directly executes
  a binary or script outside its path allowlist, such as running
  `/data/local/tmp/script.sh` directly. Run scripts with `sh <script>`. The
  root shell prelude defines functions for DEFEX-protected wrapper commands
  such as `pm`, `am`, and `settings`, so call them by plain name, not
  absolute path. Root shells also load `/dev/.s10root/s10exec.so` through
  `LD_PRELOAD`; it sends `exec` and direct runs of `/data/*` binaries through
  the whitelisted `/system/bin/e2fsck` path in a private mount namespace.
- RFM Radio 0.11.0 reports this phone's `rtc6213n-fmtuner` FM driver as
  unsupported after its root check passes. Its allowlist accepts `iris`,
  `tavarua`, `rtc6226`, and Samsung `s610` only.

## Safety and limitations

- Use only the exact model, build, and kernel listed above. A wrong offset can
  panic the kernel.
- Nothing is flashed and the bootloader stays locked, but a kernel bug can
  still cause data loss or a boot loop. Back up important data.
- Do not use this as a daily-driver root solution while testing is incomplete.
- On the S10e, pressing **Root this phone** again during an active root
  session reboots the phone. Do not do this; a fix will come in the next
  update.
- Root attempts can reboot the phone at random, and deep suspend with root
  active needs the manual steps in [Known issues](#known-issues).
- The app and exploit need Shizuku in shell mode. They cannot run from the
  normal app domain on this firmware.
- SELinux is set permissive while root is active. Reboot to restore enforcing
  mode.
- The superuser grant store is on shared storage. `/sdcard/.s10root-su` and
  its `req`, `resp`, and `grants.db` entries are created with modes 0777 and
  0666. Any app with All files access can edit `grants.db` and grant itself
  root, so the Allow/Deny prompt is not a security boundary against those
  apps.

## Community

Join the [Discord server](https://discord.gg/YgpPRYHmFy) for help and updates.

## License

Licensed under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE),
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), and [`LICENSES/`](LICENSES/)
for bundled third-party components and credits.
