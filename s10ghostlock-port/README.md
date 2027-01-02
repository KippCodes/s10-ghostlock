# S10 GhostLock port

Open-source C port of the GhostLock (CVE-2026-43499) exploit chain for four
Samsung Galaxy S10/S10e firmware builds. One binary selects the target at
runtime from the kernel release string in `/proc/version`.

Targets (exact):

- Galaxy S10: model `SM-G973U1` (`beyond1qlteue`), build
  `SP1A.210812.016.G973U1UEU9IXE1`, kernel
  `4.14.190-25741239-abG973U1UEU9IXE1` (May 9 2024 KST)
- Galaxy S10: model `SM-G973U1` (`beyond1qlteue`), build
  `SP1A.210812.016.G973U1UEU9IXJ1`, kernel
  `4.14.190-25741239-abG973U1UEU9IXJ1` (Oct 3 2024 KST)
- Galaxy S10: model `SM-G973U` (`beyond1qlte`), build
  `SP1A.210812.016.G973USQU9IXE2`, kernel
  `4.14.190-25741239-abG973USQU9IXE2` (May 9 2024 KST)
- Galaxy S10e: model `SM-G970U` (`beyond0qlte`), build
  `SP1A.210812.016.G970USQU9IXE2`, kernel
  `4.14.190-25741239-abG970USQU9IXE2` (May 9 2024 KST)

Other models, builds, and kernels are not supported. A mismatch can panic the
kernel.

## Status

**Experimental.** The `phy 0 sx` route is implemented in `src/s10phy.c`:

- futex PI handshake and SIGUSR1 setxattr stack overwrite
- perf file and page leaks
- fake `file_operations` plant
- `cfg_rw` kernel read/write
- SELinux permissive mode
- root helper script and `modprobe_path` / `core_pattern` trigger

On the S10 target device, one clean-boot run rooted successfully without a
panic. It leaked the file and page, repaired the hijacked file, wrote
`/sdcard/root_ok` (`ROOT_HELPER`, `uid=0(root)`, `Permissive`, `READY`), and
the helper executed `/sdcard/cmd.sh` as root with output in `/sdcard/cmd.out`.

The S10e target was tested on a phone by jedederrick-hash on GitHub issue #1
with the `s10e-test-1` build (`SM-G970U`, `G970USQU9IXE2`): temporary root
worked on the first try with uid 0, SELinux permissive, bootloader locked,
Knox 0, verified boot green, and vbmeta unchanged. This is a tester report;
the maintainer has not tested an S10e. Pressing Root again while a root
session was active rebooted the phone in v1.2.1. v1.2.2 makes the shell
service refuse to start the exploit when root is already active and keeps the
app on Root active; this is not yet confirmed on an S10e. Deep suspend and
long-run stability were not tested on the S10e. Its symbols and perf windows were extracted from the
stock `G970USQU9IXE2` boot image. The S10e kernel config differs from S10
only in device drivers, so the task struct layout and KASLR anchors are
shared; the symbol table and `rb_insert_color` perf window differ.

The `SM-G973U` target has been tested on a phone and rooted successfully. Its
symbols were extracted from the matching `G973USQU9IXE2` vmlinux; its symbol
layout and perf windows match the `SM-G973U1` builds.

The `SM-G973U1` `G973U1UEU9IXJ1` target (added in v1.2.3) has symbols and perf
windows extracted from the stock `G973U1UEU9IXJ1` boot image. Its kernel config,
exploit-used symbols, task offsets, and perf windows match `G973U1UEU9IXE1`.
It was confirmed on a phone running this build: one-tap root reached **Root
active**, `su` returned `uid=0(root)`, and a reboot restored stock.

Repeated runs are unreliable: the fire step misses at random, and a miss
either reboots the phone or parks in "fire missed; parking". On battery with
the helper sysctls restored (see Reliability notes), repeated deep
suspend/resume cycles ran without a panic or reboot. Long-term stability is
not verified. Do not treat this port as a stable daily-driver root solution.

## What it does

- Runs from Android shell context (uid 2000), for example through Shizuku or
  `adb shell`. On this firmware, SELinux blocks `/dev/ashmem`,
  `perf_event_open`, and tracefs for the normal app domain.
- `phy 0 sx` runs the full chain and starts a root helper.
- The helper contract with the app:
  - writes `/sdcard/root_ok` containing `READY`
  - polls `/sdcard/cmd.sh`, executes it, and writes stdout/stderr to
    `/sdcard/cmd.out`
  - renames the command marker to `/sdcard/cmd.done`
  - leaves a root-capable shell context that can run the app's setup script

The matching kernel symbols are recorded in
`src/offsets_s10_g973u1ueu9ixe1.h` (S10 SM-G973U1 IXE1),
`src/offsets_s10_g973u1ueu9ixj1.h` (S10 SM-G973U1 IXJ1),
`src/offsets_s10_g973usqu9ixe2.h` (S10 SM-G973U), and
`src/offsets_s10e_g970usqu9ixe2.h` (S10e). Per-target runtime data is in
`src/target.c`.

## Provenance

This port replaces an earlier closed exploit binary used by the S10 Root app
for this firmware with rebuildable source. Some interfaces, structure offsets, and
protocol details were documented from the behavior and layout of that binary
on the target device, alongside public GhostLock research. The SM-G973U
symbols and perf windows were taken from the matching `G973USQU9IXE2`
vmlinux, the SM-G973U1 IXJ1 symbols and perf windows from the stock
`G973U1UEU9IXJ1` boot image, and the S10e symbols and perf windows from the
stock `G970USQU9IXE2` boot image. No closed binary, firmware image, or
decompiler output is included in this repository.

## Build

From the repository root, run `./build.sh` to build the exploit port and the
app. To build only the exploit:

```bash
cd s10ghostlock-port
./build.sh
# -> out/s10ghostlock_s10
```

Requirements:

- Android NDK r27c (`27.2.12479018`)
- `aarch64-linux-android31-clang`
- Bash

`build.sh` finds the NDK in this order:

1. `NDK_ROOT`
2. `ANDROID_NDK_HOME`
3. `ANDROID_NDK_ROOT`
4. `$HOME/.cache/s10root-toolchain/android-ndk-r27c`

The output is a static aarch64 executable for API 31.

## Usage

The app builds this binary from `out/` and packages it as `s10phys` in its
payload. For manual diagnostics from a shell context:

```bash
./out/s10ghostlock_s10 --check
./out/s10ghostlock_s10 phy 0 sx
```

Use the full chain only on the exact target builds above. Keep a recovery
path and back up important data first.

## Reliability notes

A suspend panic was observed after a root run. The `s10phy_new` thread woke
from `futex_lock_pi`; `remove_waiter` followed a stale `task->pi_blocked_on`
pointer at `task+0x948` and walked a corrupt tree during suspend.

Fix in `src/s10phy.c`:

- `clear_pi_blocked_on` finds the `s10phy_new` leader in the task list, walks
  its threads through `signal->thread_head`, and clears `task+0x948` after
  `cfg_rw` works and before root install.
- `on_usr1` parks with `nanosleep(1 s)` instead of a busy `yield`.

Verified after the fix:

- The port builds.
- A fresh boot run roots and the root helper reports `READY`.
- Three cgroup freezer freeze/thaw cycles reached `FROZEN` without a panic or
  a new boot history entry.

Still open:

- Real deep suspend and long-run stability. With USB connected, active wakeup
  sources stop suspend before freezing. On battery, screen off, after
  restoring `modprobe_path`/`core_pattern` and stopping the leftover `m.sh`
  helper loops, the phone completed repeated deep suspend/resume cycles
  without a panic or reboot. Left as-is, the never-exiting helper script
  blocks module autoloads and suspend aborts with "tasks refusing to
  freeze".

## Safety and test rules

- Never flash. Never unlock the bootloader. Never weaken verified boot.
- Test only on the exact S10/S10e targets above.
- Capture `getprop sys.boot.reason.last`, `getprop ro.boot.bootreason`, and an
  `adb bugreport` after any spontaneous reboot.
- After reboot, verify clean stock: SELinux Enforcing, no root daemon, no
  mounts, and no `/sdcard/root_ok`.

## Credits

This port builds on public GhostLock research and device-port projects,
including GhostLock-Galaxy, ghostlock-cve-2026-43499-4.19-k40, ghostlock-z3q,
mrx-w09-ghostlock, and the Root My Galaxy payload work. See
[THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md).
