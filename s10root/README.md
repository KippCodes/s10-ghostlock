# S10 Root

Android app for temporary, memory-only root on the Samsung Galaxy S10
(`SM-G973U1`). It runs the open-source exploit in `../s10ghostlock-port`
through Shizuku and starts its own root daemon (`s10su`).

Nothing is flashed. The bootloader stays locked. A reboot restores stock.

For target requirements, All files access setup, toolchain settings, and test
results, see the [root README](../README.md).

## UI

The app has a dark, graphite diagnostic UI with three bottom-nav screens:

- **Home**: root-state panel with plain-language status and **Root this phone**,
  compact device summary with expandable/copyable **Device details**, a separate
  Shizuku bridge area, and a latest-event preview.
- **Root**: built-in root manager status, root shell, and superuser grants with
  **Revoke**. No Magisk, no KernelSU.
- **Logs**: the full diagnostic activity log with **Copy**.

## Flow

The app needs Shizuku in shell mode (uid 2000) and **All files access** enabled
for **S10 Root** in Android Settings. The normal app domain cannot run the
exploit: SELinux blocks `/dev/ashmem`, `perf_event_open`, and tracefs there.

- Tap **Root this phone**.
- The app stages `assets/payload.zip` and binds `ShellUserService` through
  Shizuku. The service runs the open-source port as uid 2000, waits for the
  root helper, then runs `rootd_setup.sh`.
- `rootd_setup.sh` starts `s10su --daemon` as uid 0 and builds a tmpfs mirror
  of `/system/bin` with the static helper `s10binmgr`: each stock entry is
  bind-mounted back onto its own path (symlinks to the backup are killed by
  DEFEX), the stock `blkid` path is used to run the helper, and two unused
  stock host names (`/system/bin/fsck.exfat` for the daemon,
  `/system/bin/mkfs.exfat` for the client) hold the `s10su` binary.
  `/system/bin/su` and `/system_ext/bin/su` are small shell wrappers that
  `exec /system/bin/mkfs.exfat --su "$@"`.
- App processes run in per-app mount namespaces copied from `zygote`, so
  `s10binmgr --ns` enters the `zygote64` and `zygote` mount namespaces and
  builds the same mirror (tmpfs, binds, `su` wrapper, client) there. Apps that
  were already running before root must be restarted to get the new namespace.
- The daemon listens on abstract socket `@s10su`, uses `SO_PEERCRED`, and
  forks `/system/bin/sh` as uid 0 with passed stdin/stdout/stderr/cwd fds.
- Auto-allowed: root, shell (2000), the S10 Root app UID, and the Shizuku app
  UID. Other UIDs are checked against `/sdcard/.s10root-su/grants.db`; unknown
  apps open `SuperuserRequestActivity` for Allow/Deny, and the decision is
  written to `/sdcard/.s10root-su/resp/<nonce>`. The daemon launches the
  prompt with `toybox_vendor runcon u:r:shell:s0 cmd activity start-activity`
  because it runs in the kernel SELinux domain, where `cmd activity` is not
  reachable directly.
- `ShellUserService` verifies `/system_ext/bin/su -c id` (uid 0, kernel
  context), reports SELinux/bootloader state, and the app shows `Rooted`.
- The **Root** screen checks root with `/system_ext/bin/su -c id` from the
  app process, runs root shell commands, lists grant rows from `grants.db`, and
  rewrites the file on **Revoke**.
- The root helper loop claims `/sdcard/cmd.sh` atomically with `mv` to
  `/sdcard/cmd.run`, and `rootd_setup.sh` holds `/dev/.s10root.lock`, so only
  one setup run executes even if two helper loops are alive.
- Reboot removes root, the daemon, and all mounts.

No closed exploit binary, Magisk, or KernelSU is bundled or used.

## Files

- `native/s10su.c`: root manager daemon and `su` client.
- `native/s10binmgr.c`: static `/system/bin` mirror helper (init namespace and
  zygote mount namespaces).
- `payload/rootd_setup.sh`: stages and starts the daemon, builds the mirror in
  the init and zygote namespaces, and installs the `su` wrappers.
- `java/com/beyond1q/s10root/MainActivity.java`: Home, Root, and Logs UI.
- `java/com/beyond1q/s10root/ShellUserService.java`: Shizuku shell payload
  runner.
- `java/com/beyond1q/s10root/SuperuserRequestActivity.java`: Allow/Deny
  prompt; `android:exported="true"` so the daemon can launch it.

## Build

Run `./build.sh` from the repository root to build the exploit port and then
the app:

```bash
./build.sh
# -> s10root/s10root.apk
```

To build only the APK, build `s10ghostlock-port` first, then run:

```bash
./s10root/build.sh
```

See the [root README](../README.md) for toolchain requirements and environment
variables. The build compiles `native/s10su.c` and `native/s10binmgr.c`,
packages the exploit port as `s10phys` in `assets/payload.zip`, and creates a
local debug signing key if `debug.keystore` is missing.
