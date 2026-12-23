#!/system/bin/sh
# Built-in root manager setup (no Magisk, no KernelSU).
# Uses static s10binmgr to add /system/bin/su via a memory-only tmpfs mirror,
# starts the daemon, and installs /system_ext/bin/su as a second wrapper.
T=/vendor/bin/toybox_vendor
D=/dev/.s10root
STAGE=/data/local/tmp/.s10root-app
ORIG=/system_ext/bin/.s10orig
DHOST=/system/bin/fsck.exfat
CHOST=/system/bin/mkfs.exfat
MHOST=/system/bin/blkid

is_mounted_tmpfs() {
  $T grep -q " $1 tmpfs " /proc/mounts
}

if ! mkdir /dev/.s10root.lock 2>/dev/null; then
  echo "rootd: another setup run is active"
  exit 1
fi
trap 'rmdir /dev/.s10root.lock 2>/dev/null' EXIT

mkdir -p "$D" || { echo "rootd: mkdir failed"; exit 1; }
chmod 755 "$D" 2>/dev/null
$T cp -f "$STAGE/s10su" "$D/s10su" || { echo "rootd: copy s10su failed"; exit 1; }
$T cp -f "$STAGE/s10binmgr" "$D/s10binmgr" || { echo "rootd: copy s10binmgr failed"; exit 1; }
chmod 755 "$D/s10su" "$D/s10binmgr" || { echo "rootd: chmod failed"; exit 1; }

if [ -f "$D/su.pid" ]; then
  OLD=$($T cat "$D/su.pid" 2>/dev/null)
  case "$OLD" in ''|*[!0-9]*) ;; *) kill "$OLD" 2>/dev/null ;; esac
fi

# Unmount old per-file host binds from earlier builds, if still mounted.
for mf in su_host su_client_host; do
  if [ -f "$D/$mf" ]; then
    OLDH=$($T cat "$D/$mf" 2>/dev/null)
    case "$OLDH" in
      /system/bin/*)
        if $T grep -q " $OLDH " /proc/mounts; then
          $T umount -l "$OLDH" 2>/dev/null
        fi
        ;;
    esac
  fi
done

# Mirror the stock /system_ext/bin on tmpfs so su can be added there too.
if ! is_mounted_tmpfs /system/system_ext/bin; then
  $T rm -rf /dev/su_bak
  mkdir -p /dev/su_bak
  $T cp -f /system_ext/bin/* /dev/su_bak/ 2>/dev/null
  $T mount -t tmpfs sebin /system_ext/bin || { echo "rootd: mount /system_ext/bin failed"; exit 1; }
  $T cp -f /dev/su_bak/* /system_ext/bin/ 2>/dev/null
fi
chmod 755 /system_ext/bin 2>/dev/null

MIRRORED=0
if is_mounted_tmpfs /system/bin; then
  MIRRORED=1
fi

if [ "$MIRRORED" = "0" ]; then
  $T mount --bind "$D/s10binmgr" "$MHOST" || { echo "rootd: bind mirror helper failed"; exit 1; }
  "$MHOST" --setup "$ORIG" "$MHOST"
  RC=$?
  $T umount -l "$MHOST" 2>/dev/null
  if [ "$RC" != "0" ]; then
    echo "rootd: /system/bin mirror failed rc=$RC"
    exit 1
  fi
  if ! /system/bin/sh -c 'echo rootd_mounted_shell_ok' 2>&1; then
    echo "rootd: mounted shell check failed"
    "$D/s10binmgr" --revert 2>/dev/null
    exit 1
  fi
fi
# Restore the stock blkid under the helper bind slot in the init mirror.
$T umount -l "$MHOST" 2>/dev/null
$T mount --bind "$ORIG/blkid" "$MHOST" 2>/dev/null

$T cp -f "$D/s10su" "$DHOST" || { echo "rootd: copy daemon host failed"; exit 1; }
$T cp -f "$D/s10su" "$CHOST" || { echo "rootd: copy client host failed"; exit 1; }
chmod 755 "$DHOST" "$CHOST" || { echo "rootd: chmod hosts failed"; exit 1; }
printf '#!/system/bin/sh\nexec %s --su "$@"\n' "$CHOST" > /system/bin/su || { echo "rootd: write /system/bin/su failed"; exit 1; }
chmod 755 /system/bin/su

printf '%s\n' "$DHOST" > "$D/su_host"
printf '%s\n' "$CHOST" > "$D/su_client_host"

rm -f "$D/su.pid"
setsid "$DHOST" --daemon </dev/null >/dev/null 2>&1 &
sleep 2
if [ ! -s "$D/su.pid" ]; then
  echo "rootd: daemon failed to start"
  exit 1
fi
DPID=$($T cat "$D/su.pid" 2>/dev/null)
case "$DPID" in
  ''|*[!0-9]*) echo "rootd: bad daemon pid"; exit 1 ;;
esac
if ! kill -0 "$DPID" 2>/dev/null; then
  echo "rootd: daemon exited"
  exit 1
fi

printf '#!/system/bin/sh\nexec %s --su "$@"\n' "$CHOST" > /system_ext/bin/su
chmod 755 /system_ext/bin/su
if [ ! -s /system_ext/bin/su ]; then
  echo "rootd: su wrapper missing"
  exit 1
fi
if [ ! -x /system/bin/su ]; then
  echo "rootd: /system/bin/su missing"
  exit 1
fi

# Give app processes the same mirror: enter each zygote mount namespace
# (new apps copy it at fork) so /system/bin/su and the client are visible.
# Run the helper via the stock-named blkid slot (DEFEX kills other paths).
$T mount --bind "$D/s10binmgr" "$MHOST" || { echo "rootd: bind ns helper failed"; exit 1; }
for zp in $($T pidof zygote64) $($T pidof zygote); do
  case "$zp" in ''|*[!0-9]*) continue ;; esac
  "$MHOST" --ns "$zp" /dev/.s10mgr/orig "$D/s10su"
  echo "rootd: zygote ns $zp rc=$?"
done
$T umount -l "$MHOST" 2>/dev/null
$T mount --bind "$ORIG/blkid" "$MHOST" 2>/dev/null
echo "rootd: restart apps that were already running before root"

echo "rootd: daemon pid $DPID, client at $CHOST"
echo rootd_setup_done
