# S10 Root

Android app for Temp Root on the Samsung Galaxy S10 (`SM-G973U1`,
`SM-G973U`) and Galaxy S10e (`SM-G970U`) on the exact builds listed in the
[root README](../README.md).
It runs the open-source exploit in `../s10ghostlock-port` through Shizuku and
starts its own root daemon (`s10su`).

Nothing is flashed. The bootloader stays locked. A reboot restores stock.

The `SM-G970U` test result is tester reported; the `SM-G973U1`
`G973U1UEU9IXJ1` target (added in v1.2.3) has not been tested on a phone. See
the [root README](../README.md#tested-behavior).

For screenshots, target requirements, All files access setup, toolchain
settings, test results, and known issues, see the [root README](../README.md).

## UI

The app uses Kotlin, Jetpack Compose, and the Miuix component library
(`top.yukonga.miuix.kmp:miuix-ui-android` and `miuix-icons-android` 0.9.4,
Apache-2.0). The shell follows Aster's Miuix style: large-title top bars,
rounded cards, Miuix dialogs, and a floating pill navigation bar. It follows
the system light/dark theme and, on Android 12+, the system dynamic color
palette like Aster (`MonetSystem`). The Compose UI and layout code are
written for this project; no Aster source or assets are bundled.

The floating navigation bar has four tabs:

- **Home**: Miuix status card with plain-language root state and **Root this
  phone** or **Reboot to remove root**, device cards with expandable and
  copyable **Device details**, a Shizuku bridge card, and a
  latest-event preview.
- **Root**: root status card with daemon PID and refresh, plus a Miuix text
  field, **Run command**, and monospaced terminal output for the root shell.
- **Superuser**: apps that asked for root, with the grant policy, expiry, and
  **Revoke**. The Allow/Deny prompt uses a Miuix centered dialog with ten
  duration choices: **Forever**, 10 minutes, 20 minutes, 30 minutes, 1 hour,
  2 hours, 4 hours, 8 hours, 12 hours, and 24 hours. Concurrent requests from
  one app share one prompt.
- **Logs**: the full diagnostic activity log with **Copy** in the top bar.

The app project is built with Gradle 9.7.0, Android Gradle Plugin 9.3.1,
Kotlin 2.4.10, Compose BOM 2026.08.00, compile SDK 37, and JDK 21. The
`s10root/gradlew` wrapper downloads Gradle on first use.

## Flow

The app needs Shizuku in shell mode (uid 2000) and **All files access** enabled
for **S10 Root** in Android Settings. The normal app domain cannot run the
exploit: SELinux blocks `/dev/ashmem`, `perf_event_open`, and tracefs there.

- Tap **Root this phone**.
- The app stages `assets/payload.zip` and binds `ShellUserService` through
  Shizuku. The service runs as uid 2000, calls the staged
  `s10su --mkcourier` to create a courier keyring in the shell session
  keyring (which holds the `fscrypt` keyring) and writes its serial to
  `fskey`. This must happen outside an app-spawned process because the app
  seccomp filter kills `keyctl`. The service then runs the open-source port
  as uid 2000, waits for the root helper, and runs `rootd_setup.sh`.
- `rootd_setup.sh` copies `fskey` to `/dev/.s10root/fskey`, starts
  `s10su --daemon` as uid 0, and builds a tmpfs mirror of `/system/bin` with
  the static helper `s10binmgr`: each stock entry is bind-mounted back onto
  its own path (symlinks to the backup are killed by DEFEX), the stock
  `blkid` path is used to run the helper, and two unused stock host names
  (`/system/bin/fsck.exfat` for the daemon, `/system/bin/mkfs.exfat` for the
  client) hold the `s10su` binary. `/system/bin/su` and `/system_ext/bin/su`
  are small shell wrappers that `exec /system/bin/mkfs.exfat --su "$@"`.
  It copies `s10exec.so` to `/dev/.s10root/s10exec.so`, and binds `s10su`
  onto the DEFEX-whitelisted `/system/bin/e2fsck` path (replacing any
  earlier slot bind) for the shell exec helper.
- App processes run in per-app mount namespaces copied from `zygote`, so
  `s10binmgr --ns` enters the `zygote64` and `zygote` mount namespaces and
  builds the same mirror (tmpfs, binds, `su` wrapper, client) there. During
  setup, `rootd_setup.sh` also enters the running S10 Root app's mount
  namespace (using the PID in `/sdcard/.s10root-app.pid`). Other apps that
  were already running before root must be restarted to get the new namespace.
- The daemon listens on abstract socket `@s10su`, uses `SO_PEERCRED`, and
  forks `/system/bin/sh` as uid 0 in the shell SELinux domain
  (`toybox_vendor runcon u:r:shell:s0`), so Binder-backed commands work.
  Before each root shell it joins an anonymous session keyring and links the
  courier serial from `/dev/.s10root/fskey`, giving the root shell the shell
  session's `fscrypt` keyring so it can open app-private files. The app-side
  client never calls `keyctl`; it runs under the app seccomp filter.
- On start the daemon writes `/dev/.s10root/su.env`, a prelude of functions
  for DEFEX-protected `/system/bin` script wrappers (`pm`, `am`, `settings`,
  ...). Interactive shells load the prelude through `ENV`; command (`-c`)
  shells source it first. Each root shell also gets
  `LD_PRELOAD=/dev/.s10root/s10exec.so`. This shared library intercepts
  `execve` (and `execv`/`execvp`/`execvpe`) for `/data/*` targets and runs
  `/system/bin/e2fsck --s10exec <path> [args...]` instead; the helper
  unshares a private mount namespace, makes mounts private, bind-mounts the
  target over `/system/bin/e2fsck`, and `execv`s it. Other execs pass
  through, so piped stdin and redirection-only `exec` behave normally. When
  stdin, stdout, and stderr are TTYs, the client relays a private PTY and the
  daemon gives the shell a controlling TTY, so job control, `/dev/tty`,
  window size, and Ctrl-C work.
- Auto-allowed: root, shell (2000), the S10 Root app UID, and the Shizuku app
  UID. Other UIDs are checked against `/sdcard/.s10root-su/grants.db`; unknown
  apps open `SuperuserRequestActivity` for Allow/Deny, and the decision is
  written to `/sdcard/.s10root-su/resp/<nonce>`. Prompt handling is serialized
  with a lock file, and the grant is checked again after waiting, so concurrent
  `su` calls from one app share one prompt and decision. The daemon launches
  the prompt with
  `toybox_vendor runcon u:r:shell:s0 cmd activity start-activity`, because it
  runs in the kernel SELinux domain, where `cmd activity` is not reachable
  directly. `SuperuserRequestActivity` declares its own task affinity
  (`com.beyond1q.s10root.prompt`) and closes with `finishAndRemoveTask()`
  after Grant or Deny, so Android returns to the app that asked for root
  instead of S10 Root.
- `ShellUserService` verifies `/system_ext/bin/su -c id` (uid 0, shell
  context), reports SELinux/bootloader state, and the app shows `Root active`.
  If root is already active, it reports `root is already active` and exits 0
  before it kills `s10phys`, clears markers, or launches the exploit again.
- During setup, `rootd_setup.sh` also builds the `/system/bin` mirror in the
  running app's mount namespace (using the PID in `/sdcard/.s10root-app.pid`),
  so the app's own status check and root shell work without a restart. Other
  apps that were already running before root still need a restart.
- The app checks root with `/system_ext/bin/su -c id` from the app process
  (falling back to `/system/bin/su`), runs root shell commands, lists grant
  rows from `grants.db`, and rewrites the file on **Revoke**.
- The root helper loop claims `/sdcard/cmd.sh` atomically with `mv` to
  `/sdcard/cmd.run`, and `rootd_setup.sh` holds `/dev/.s10root.lock`, so only
  one setup run executes even if two helper loops are alive.
- On the Home screen, **Reboot to remove root** asks for confirmation and runs
  `toybox_vendor runcon u:r:shell:s0 /system/bin/setprop sys.powerctl reboot`
  through the root shell, because Samsung DEFEX blocks `/system/bin/reboot` in
  the root domain. The phone reboots, and root, the daemon, and all mounts are
  gone.

No closed exploit binary, Magisk, or KernelSU is bundled or used.

## Files

- `native/s10su.c`: root manager daemon and `su` client, plus
  `--mkcourier` (setup-time keyring courier) and `--s10exec` (private
  namespace exec helper).
- `native/s10exec.c`: `LD_PRELOAD` shim that routes `/data/*` execs through
  `/system/bin/e2fsck --s10exec`.
- `native/s10binmgr.c`: static `/system/bin` mirror helper (init namespace,
  zygote mount namespaces, and the running S10 Root app).
- `payload/rootd_setup.sh`: stages and starts the daemon, builds the mirror in
  the init, zygote, and S10 Root app namespaces, and installs the `su` wrappers.
- `java/com/beyond1q/s10root/MainActivity.kt`: Compose host activity.
- `java/com/beyond1q/s10root/S10RootUi.kt`: Compose/Miuix theme, shell, Home,
  Root, Superuser, Logs, and dialogs.
- `java/com/beyond1q/s10root/RootController.kt`: root state, Shizuku bridge,
  root shell, grants, and logs.
- `java/com/beyond1q/s10root/ShellUserService.java`: Shizuku shell payload
  runner.
- `java/com/beyond1q/s10root/SuperuserRequestActivity.kt`: Compose/Miuix
  Allow/Deny prompt in its own task (`com.beyond1q.s10root.prompt`);
  `finishAndRemoveTask()` after Grant or Deny returns to the requesting app;
  `android:exported="true"` so the daemon can launch it.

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
