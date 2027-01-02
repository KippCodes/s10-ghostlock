# s10 ghostlock

[![Latest release](https://img.shields.io/github/v/release/KippCodes/s10-ghostlock?style=flat-square&label=release)](https://github.com/KippCodes/s10-ghostlock/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/KippCodes/s10-ghostlock/total?style=flat-square)](https://github.com/KippCodes/s10-ghostlock/releases)
[![License](https://img.shields.io/github/license/KippCodes/s10-ghostlock?style=flat-square)](LICENSE)
[![Android 12+](https://img.shields.io/badge/android-12%2B-3ddc84?style=flat-square&logo=android&logoColor=white)](#requirements)
[![Discord](https://img.shields.io/badge/Discord-join-5865F2?style=flat-square&logo=discord&logoColor=white)](https://discord.gg/YgpPRYHmFy)

temporary root for the samsung galaxy s10 (`SM-G973U1`, `SM-G973U`) and s10e (`SM-G970U`), on four exact firmware builds. it's a port of the GhostLock chain (CVE-2026-43499), with an Android app and its own su daemon. root lives in memory only; a reboot restores stock. this repo has the app and the open-source exploit port it runs.

> **warning:** this is security research software. a kernel exploit can crash or reboot your phone. use it only on the exact models and builds below, and only on a phone you own and can recover. nothing is flashed. a reboot restores stock.

## screenshots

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
  - `SM-G973U1` (`beyond1qlteue`), build
    `SP1A.210812.016.G973U1UEU9IXJ1`, kernel
    `4.14.190-25741239-abG973U1UEU9IXJ1`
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
- The `SM-G973U1` `G973U1UEU9IXJ1` target, added in v1.2.3, uses offsets from
  its stock boot image. Its kernel config, exploit-used symbols, task layout,
  and perf windows match `G973U1UEU9IXE1`. It was confirmed on a phone running
  this build.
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
## status

- `SM-G973U1` (`beyond1qlteue`), build `SP1A.210812.016.G973U1UEU9IXE1`, kernel `4.14.190-25741239-abG973U1UEU9IXE1`.
- `SM-G973U1` (`beyond1qlteue`), build `SP1A.210812.016.G973U1UEU9IXJ1`, kernel `4.14.190-25741239-abG973U1UEU9IXJ1`.
- `SM-G973U` (`beyond1qlte`), build `SP1A.210812.016.G973USQU9IXE2`, kernel `4.14.190-25741239-abG973USQU9IXE2`.
- `SM-G970U` (`beyond0qlte`), build `SP1A.210812.016.G970USQU9IXE2`, kernel `4.14.190-25741239-abG970USQU9IXE2`.
- experimental. it builds, and the one-tap root flow works on the `SM-G973U1` target (v1.2.0). s10e support is in the normal build from v1.2.1. the s10e result is a tester report from [jedederrick-hash](https://github.com/jedederrick-hash) on [#1](https://github.com/KippCodes/s10-ghostlock/issues/1); i haven't tested an s10e myself. the `G973U1UEU9IXJ1` target, added in v1.2.3, uses offsets from its stock boot image; its exploit-used symbols and layout match `G973U1UEU9IXE1`, and it is confirmed on a phone.
- other models, builds, and kernels aren't supported.
- deep suspend, repeated reboots, and the Allow/Deny prompt return were tested on the `SM-G973U1` for v1.2.0 (see [tested behavior](#tested-behavior)). root attempts can still miss at random and reboot the phone, and long-run stability isn't verified. see [`s10ghostlock-port/README.md`](s10ghostlock-port/README.md) and [safety and limitations](#safety-and-limitations).

## repository layout

| path | contents |
| --- | --- |
| `s10root/` | Android app (Kotlin, Jetpack Compose, Miuix): root and superuser UI, Shizuku shell service, built-in Temp Root manager (`s10su`), and `/system/bin` mirror helper (`s10binmgr`). |
| `s10ghostlock-port/` | open-source C port of the GhostLock chain for the target kernel. |
| `docs/screenshots/` | app screenshots used in this readme. |
| `build.sh` | builds the exploit port, then the app. |

## how it works

1. start Shizuku in shell mode through **Wireless debugging** and grant the app access.
2. the app runs the exploit as uid 2000 through Shizuku. SELinux blocks the kernel primitives it needs in the normal app domain.
3. the exploit starts a root helper. the app then runs `rootd_setup.sh` to start `s10su --daemon`.
4. `s10binmgr` builds a tmpfs mirror of `/system/bin` in the init and zygote mount namespaces, and in the running S10 Root app process. it adds `su` wrappers without changing real system files.
5. other apps ask for root through `s10su`. unknown apps get the Allow/Deny prompt.

no closed exploit binary, Magisk, or KernelSU is used.

## requirements

### to build

- linux x86_64
- bash, `zip`, `unzip`, `sha256sum`, and standard coreutils
- JDK 21 or newer
- Android NDK r27c (`27.2.12479018`)
- Android SDK build-tools 36.1.0 (`aapt2`, `zipalign`, `apksigner`)
- Android SDK platform 37.0 (`platforms;android-37.0`)
- Gradle 9.7.0 (the included `s10root/gradlew` wrapper downloads it on first build)

### to run

- Samsung Galaxy S10 `SM-G973U1` with build
  `SP1A.210812.016.G973U1UEU9IXE1` and kernel
  `4.14.190-25741239-abG973U1UEU9IXE1`
- Samsung Galaxy S10 `SM-G973U1` with build
  `SP1A.210812.016.G973U1UEU9IXJ1` and kernel
  `4.14.190-25741239-abG973U1UEU9IXJ1`
- Samsung Galaxy S10 `SM-G973U` with build
  `SP1A.210812.016.G973USQU9IXE2` and kernel
  `4.14.190-25741239-abG973USQU9IXE2`
- Samsung Galaxy S10e `SM-G970U` with build
  `SP1A.210812.016.G970USQU9IXE2` and kernel
  `4.14.190-25741239-abG970USQU9IXE2`
- samsung galaxy s10 `SM-G973U1` with build `SP1A.210812.016.G973U1UEU9IXE1` and kernel `4.14.190-25741239-abG973U1UEU9IXE1`, samsung galaxy s10 `SM-G973U1` with build `SP1A.210812.016.G973U1UEU9IXJ1` and kernel `4.14.190-25741239-abG973U1UEU9IXJ1`, or samsung galaxy s10e `SM-G970U` with build `SP1A.210812.016.G970USQU9IXE2` and kernel `4.14.190-25741239-abG970USQU9IXE2`
- Android 12 or newer
- [Shizuku](https://shizuku.rikka.app/) installed and started in shell mode from **Wireless debugging**
- **All files access** enabled for S10 Root (see [install and use](#install-and-use))
- `adb` to install the apk (optional)

## build

clone the repo and run the top-level script:

```bash
git clone https://github.com/KippCodes/s10-ghostlock.git
cd s10-ghostlock
./build.sh
```

it builds:

1. `s10ghostlock-port/out/s10ghostlock_s10`
2. `s10root/native/s10su` and `s10root/native/s10binmgr`
3. `s10root/s10root.apk` from the Gradle/Compose/Miuix app project, then aligns and signs it

the build workflow in `.github/workflows/build.yml` runs the same clean-clone build on pushes and pull requests and uploads a debug-signed apk artifact.

### toolchain settings

both build scripts find the NDK with `NDK_ROOT`, `ANDROID_NDK_HOME`, `ANDROID_NDK_ROOT`, or `$HOME/.cache/s10root-toolchain/android-ndk-r27c`. the app script also uses `ANDROID_HOME` (or `ANDROID_SDK_ROOT`) and `JAVA_HOME` (JDK 21+), and checks the portable folder `$HOME/.cache/s10root-toolchain` (override with `S10ROOT_TOOLCHAIN`) for `jdk21/`, `gradle-9.7.0/`, and `sdk/`. individual app tool paths can be set with `S10ROOT_JDK`, `S10ROOT_BUILD_TOOLS`, and `S10ROOT_NDK`. `S10ROOT_VERSION_NAME` and `S10ROOT_VERSION_CODE` override the app version. without a release keystore, the build uses a local debug key.

## releases

the release workflow in `.github/workflows/release.yml` builds, signs, and publishes a GitHub release when you push a version tag such as `v1.1.0`. the tag sets the app version: `v1.1.0` gives version name `1.1.0` and version code `10100` (`major * 10000 + minor * 100 + patch`; minor and patch are 0-99). each release contains `s10root-<version>.apk` and `SHA256SUMS`.

release builds use the repository secrets `RELEASE_KEYSTORE_BASE64` (a Base64-encoded PKCS12 or JKS keystore), `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD`. the job fails if a secret is missing. keep a safe backup of the keystore and passwords; without the same key, future apks can't update an installed copy. for local release builds, set `S10ROOT_KEYSTORE`, `S10ROOT_KEYSTORE_PASSWORD`, `S10ROOT_KEY_ALIAS`, and `S10ROOT_KEY_PASSWORD` before you run `./build.sh`.

## install and use

[**download the latest apk**](https://github.com/KippCodes/s10-ghostlock/releases/latest) from the [releases page](https://github.com/KippCodes/s10-ghostlock/releases), or [build it from source](#build) (`s10root/s10root.apk`). install it with:

```bash
adb install -r <apk-file>
```

the package id is `com.beyond1q.s10root`.

1. open Shizuku and start it from **Wireless debugging** (shell mode).
2. open **S10 Root** and grant the Shizuku permission request.
3. enable **All files access** for **S10 Root** in Android settings. Android doesn't show a runtime prompt for this. on stock Android 12, open **Settings > Apps > Special app access > All files access > S10 Root**. the app needs this to read the grant store under `/sdcard/.s10root-su` and to save Allow/Deny responses.
4. tap **Root this phone** on the home screen.
5. when the app shows **Root active**, open the **Root** screen to run commands or open **Superuser** to manage grants.
6. when another app asks for root, S10 Root opens an Allow/Deny prompt. pick a duration (10 minutes to 24 hours, or **Forever**), then tap **Grant** or **Deny**.
7. reboot the phone to drop root and remove all mounts. tap **Reboot to remove root** on the home screen and confirm, or do a normal reboot.

you can also grant all-files access over adb:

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
- v1.2.2 adds a guard that refuses to start the exploit when root is already
  active, keeps the app on **Root active** after a successful flow, and adds
  the app's own process to the su mirror. These fixes are pending an S10e
  test.
- Deep suspend, repeated attempts, and long-run stability were not tested on
  the S10e.

On the `SM-G973U1` build `G973U1UEU9IXJ1`:

- Confirmed in v1.2.3 on a phone: one-tap root completed and reached **Root
  active**, `su` returned `uid=0(root)`, SELinux was Permissive, the bootloader
  stayed locked, verified boot stayed green, and the Knox warranty bit stayed
  0. A reboot returned to enforcing stock. The stock kernel config,
  exploit-used symbols, task offsets, and perf windows match
  `G973U1UEU9IXE1`.

These results come from one `SM-G973U1` device and one tester `SM-G970U`
device; the `SM-G973U` target and the `G973U1UEU9IXJ1` target have also been
tested on a phone and rooted successfully. These results are not a guarantee
for other devices or long-term stability.

## Known issues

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
apps that were already running before root may need a restart to see `su`.

## tested behavior

on the target `SM-G973U1`:

- one-tap root from a clean boot completes and starts the built-in daemon.
- root shell commands run as `uid=0(root)` in the shell SELinux domain, so Binder-backed commands (`pm`, `am`, `settings`, and similar) work.
- `adb shell` then `su` gives an interactive root shell with a controlling TTY, job control, and working Ctrl-C. exit codes pass back to the shell.
- Root Checker triggers the Allow prompt and passes its root check after you tap **Grant**.
- RFM Radio 0.11.0 (`com.vlad805.fmradio`) passes its root check and runs its native hardware probe from app-private storage.
- concurrent `su` calls from one app share one prompt and one decision.
- **Reboot to remove root** reboots the phone. root, the daemon, and all mounts are gone after reboot.
- java `Runtime.exec("su")` from an app process returns `uid=0(root)` after the zygote namespace mirror is built.
- v1.2.0: the Allow/Deny prompt opens in its own task. after **Grant** or **Deny**, Android returns to the app that asked for root, not S10 Root (tested with Root Checker Pro, including after a fresh boot).
- v1.2.0: reboots (the **Reboot to remove root** button, a normal `adb reboot`, and reboots after a missed exploit run) came back clean each time they were checked: SELinux enforcing, no `su`, no daemon, and no mounts.
- v1.2.0 deep sleep: with root active, on battery, screen off, and the exploit's helper sysctls restored (see [known issues](#known-issues)), the phone completed 91 deep suspend/resume cycles in about 3 minutes with no kernel panic and no reboot (`/sys/power/suspend_stats/success=91`, `suspend_stats.fail=33` in total, including the earlier freeze aborts and Wi-Fi wakeup aborts; `PM: suspend entry (deep)` and `PM: suspend exit` in dmesg). the cycles were short (about 0.5 s asleep) because Wi-Fi and modem PCIe wake IRQs fired about once per second. after resume, the daemon was alive and `su` returned `uid=0(root)`.
- v1.2.0 root attempts: 2 of 9 attempts succeeded, each on the first attempt of a fresh boot. 5 missed and rebooted the phone; 2 missed without a reboot and parked the exploit until the app timed out. a miss could repeat on the next boot; a later fresh-boot attempt worked.

on the `SM-G970U` (tester report by [jedederrick-hash](https://github.com/jedederrick-hash) on [#1](https://github.com/KippCodes/s10-ghostlock/issues/1); not tested on an s10e by the maintainer):

- v1.2.1 (merged from the `s10e-test-1` test build): one-tap root from a clean boot completed on the first try with `uid=0(root)` and SELinux permissive. the bootloader stayed locked, the Knox warranty bit stayed 0, verified boot stayed green, and vbmeta and the firmware build stayed unchanged.
- pressing **Root this phone** again while the root session was active rebooted the phone. the phone booted back to clean stock: uid 2000, SELinux enforcing, bootloader locked, Knox warranty bit 0, verified boot green, and original vbmeta unchanged. both boot-reason properties reported "reboot".
- v1.2.2 adds a guard for that second press and keeps the app on **Root active**; both fixes are pending an s10e test.
- deep suspend, repeated attempts, and long-run stability were not tested on the s10e.

these results come from one `SM-G973U1` device and one tester `SM-G970U` device. they aren't a guarantee for other devices or long-term stability.

## known issues

- root attempts are unreliable: the exploit fire step can miss at random. a miss either reboots the phone or parks the exploit until the app times out ("root helper did not come up"). reboot the phone and run **Root this phone** again.
- while root is active, the exploit points `/proc/sys/kernel/modprobe` and `/proc/sys/kernel/core_pattern` at `/data/local/tmp/m.sh`, a helper script that never exits. a module autoload can then block the calling thread (seen in SystemServer) and deep suspend aborts with "tasks refusing to freeze". to test deep sleep with root active, restore the sysctls as root (for example, `echo /sbin/modprobe > /proc/sys/kernel/modprobe` and `echo core > /proc/sys/kernel/core_pattern`), kill leftover `m.sh` processes, and turn the screen off. a reboot resets all of this.
- samsung DEFEX SafePlace still kills a uid-0 process that directly executes a binary or script outside its path allowlist, such as running `/data/local/tmp/script.sh` directly. run scripts with `sh <script>`. the root shell prelude defines functions for DEFEX-protected wrapper commands such as `pm`, `am`, and `settings`, so call them by plain name, not absolute path. root shells also load `/dev/.s10root/s10exec.so` through `LD_PRELOAD`; it sends `exec` and direct runs of `/data/*` binaries through the whitelisted `/system/bin/e2fsck` path in a private mount namespace.
- RFM Radio 0.11.0 reports this phone's `rtc6213n-fmtuner` FM driver as unsupported after its root check passes. its allowlist accepts `iris`, `tavarua`, `rtc6226`, and samsung `s610` only.

## safety and limitations

- use only the exact models, builds, and kernels listed above. a wrong offset can panic the kernel.
- nothing is flashed and the bootloader stays locked, but a kernel bug can still cause data loss or a boot loop. back up important data.
- don't use this as a daily-driver root solution while testing is incomplete.
- root attempts can reboot the phone at random, and deep suspend with root active needs the manual steps in [known issues](#known-issues).
- the app and exploit need Shizuku in shell mode. they can't run from the normal app domain on this firmware.
- SELinux is set permissive while root is active. reboot to restore enforcing mode.
- the superuser grant store is on shared storage. `/sdcard/.s10root-su` and its `req`, `resp`, and `grants.db` entries are created with modes 0777 and 0666. any app with All files access can edit `grants.db` and grant itself root, so the Allow/Deny prompt isn't a security boundary against those apps.

## community

join the [Discord server](https://discord.gg/YgpPRYHmFy) for help and updates. there's an [XDA thread](https://xdaforums.com/t/temporary-root-for-samsung-galaxy-s10-snapdragon.4814430/) too.

## license

licensed under the [Apache License 2.0](LICENSE). see [NOTICE](NOTICE), [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), and [`LICENSES/`](LICENSES/) for bundled third-party components and credits.
