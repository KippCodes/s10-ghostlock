// s10su — tiny memory-only root manager for S10 Root.
// One binary: "--daemon" listens on an abstract unix socket; "--su" is the
// client placed at /system_ext/bin/su. No Magisk, no KernelSU.
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <pty.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <linux/keyctl.h>
#include <sched.h>
#include <sys/file.h>
#include <sys/ioctl.h>
#include <sys/mount.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/types.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <termios.h>
#include <time.h>
#include <unistd.h>

#define SOCK_NAME "s10su"
#define STORE_DIR "/sdcard/.s10root-su"
#define GRANTS_FILE STORE_DIR "/grants.db"
#define REQ_DIR STORE_DIR "/req"
#define RESP_DIR STORE_DIR "/resp"
#define PKGLIST "/data/system/packages.list"
#define SELF_PKG "com.beyond1q.s10root"
#define SHIZUKU_PKG "moe.shizuku.privileged.api"
#define REQ_MAGIC 0x53313053U
#define MAX_ARGS 128
#define MAX_STR 8192
#define PASS_FDS 4
#define PRELUDE_PATH "/dev/.s10root/su.env"
#define FLAG_PTY 0x80000000U

static int write_full(int fd, const void *buf, size_t len) {
    const char *p = buf;
    while (len > 0) {
        ssize_t n = write(fd, p, len);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return 0;
        p += n;
        len -= (size_t)n;
    }
    return 1;
}

static int read_full(int fd, void *buf, size_t len) {
    char *p = buf;
    while (len > 0) {
        ssize_t n = read(fd, p, len);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) return 0;
        p += n;
        len -= (size_t)n;
    }
    return 1;
}

static const char prelude_script[] =
    "pm() { /system/bin/sh /system/bin/pm \"$@\"; }\n"
    "am() { /system/bin/sh /system/bin/am \"$@\"; }\n"
    "settings() { /system/bin/sh /system/bin/settings \"$@\"; }\n"
    "wm() { /system/bin/sh /system/bin/wm \"$@\"; }\n"
    "svc() { /system/bin/sh /system/bin/svc \"$@\"; }\n"
    "input() { /system/bin/sh /system/bin/input \"$@\"; }\n"
    "content() { /system/bin/sh /system/bin/content \"$@\"; }\n"
    "appops() { /system/bin/sh /system/bin/appops \"$@\"; }\n"
    "ime() { /system/bin/sh /system/bin/ime \"$@\"; }\n"
    "bu() { /system/bin/sh /system/bin/bu \"$@\"; }\n"
    "bmgr() { /system/bin/sh /system/bin/bmgr \"$@\"; }\n"
    "dpm() { /system/bin/sh /system/bin/dpm \"$@\"; }\n"
    "locksettings() { /system/bin/sh /system/bin/locksettings \"$@\"; }\n"
    "uiautomator() { /system/bin/sh /system/bin/uiautomator \"$@\"; }\n"
    "appwidget() { /system/bin/sh /system/bin/appwidget \"$@\"; }\n"
    "requestsync() { /system/bin/sh /system/bin/requestsync \"$@\"; }\n"
    "telecom() { /system/bin/sh /system/bin/telecom \"$@\"; }\n"
    "device_config() { /system/bin/sh /system/bin/device_config \"$@\"; }\n"
    "sm() { /system/bin/sh /system/bin/sm \"$@\"; }\n"
    "vr() { /system/bin/sh /system/bin/vr \"$@\"; }\n"
    "aod() { /system/bin/sh /system/bin/aod \"$@\"; }\n"
    "mw() { /system/bin/sh /system/bin/mw \"$@\"; }\n"
    "hid() { /system/bin/sh /system/bin/hid \"$@\"; }\n"
    "uinput() { /system/bin/sh /system/bin/uinput \"$@\"; }\n"
    "mm_events() { /system/bin/sh /system/bin/mm_events \"$@\"; }\n"
    "abx() { /system/bin/sh /system/bin/abx \"$@\"; }\n"
    "abx2xml() { /system/bin/sh /system/bin/abx2xml \"$@\"; }\n"
    "xml2abx() { /system/bin/sh /system/bin/xml2abx \"$@\"; }\n"
    "ldd() { /system/bin/sh /system/bin/ldd \"$@\"; }\n"
    "su() { /system/bin/sh /system/bin/su \"$@\"; }\n";

static const char prelude_prefix[] = ". " PRELUDE_PATH " 2>/dev/null\n";

static int with_prelude(const char *cmd, char *out, size_t outsz) {
    size_t plen = sizeof(prelude_prefix) - 1;
    size_t clen = strlen(cmd);
    if (plen + clen >= outsz) return 0;
    memcpy(out, prelude_prefix, plen);
    memcpy(out + plen, cmd, clen + 1);
    return 1;
}

static void write_prelude(void) {
    mkdir("/dev/.s10root", 0755);
    int fd = open(PRELUDE_PATH, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0644);
    if (fd < 0) return;
    write_full(fd, prelude_script, sizeof(prelude_script) - 1);
    close(fd);
    chmod(PRELUDE_PATH, 0644);
}

static void put_u32(unsigned char *p, uint32_t v) {
    p[0] = (unsigned char)(v & 0xff);
    p[1] = (unsigned char)((v >> 8) & 0xff);
    p[2] = (unsigned char)((v >> 16) & 0xff);
    p[3] = (unsigned char)((v >> 24) & 0xff);
}

static uint32_t get_u32(const unsigned char *p) {
    return (uint32_t)p[0] | ((uint32_t)p[1] << 8) |
           ((uint32_t)p[2] << 16) | ((uint32_t)p[3] << 24);
}

static long keyctl5(int op, unsigned long a2, unsigned long a3,
                    unsigned long a4, unsigned long a5) {
    return syscall(SYS_keyctl, op, a2, a3, a4, a5);
}

/* The uid-2000 shell session keyring holds the fscrypt keyring that unlocks
 * app-private files. Apps run under a seccomp filter that kills keyctl, so
 * this runs once at setup from a shell process and writes a courier keyring
 * serial (with open link permissions) for the root daemon to adopt. */
static uint32_t make_sharing_keyring(void) {
    long ses = keyctl5(KEYCTL_GET_KEYRING_ID, KEY_SPEC_SESSION_KEYRING, 1, 0, 0);
    if (ses < 0) return 0;
    long user = keyctl5(KEYCTL_GET_KEYRING_ID, KEY_SPEC_USER_KEYRING, 0, 0, 0);
    long uses = keyctl5(KEYCTL_GET_KEYRING_ID, KEY_SPEC_USER_SESSION_KEYRING, 0, 0, 0);
    long proc = keyctl5(KEYCTL_GET_KEYRING_ID, KEY_SPEC_PROCESS_KEYRING, 0, 0, 0);
    long rings[4] = { ses, user, uses, proc };
    long fscrypt = -1;
    for (size_t i = 0; i < 4; i++) {
        if (rings[i] < 0) continue;
        long r = keyctl5(KEYCTL_SEARCH, (unsigned long)rings[i],
                         (unsigned long)"keyring", (unsigned long)"fscrypt", 0);
        if (r >= 0) {
            fscrypt = r;
            break;
        }
    }
    if (fscrypt < 0) return 0;

    char name[32];
    snprintf(name, sizeof(name), "s10root_fs_%u", (unsigned)getuid());
    long courier = keyctl5(KEYCTL_SEARCH, (unsigned long)ses,
                           (unsigned long)"keyring", (unsigned long)name, 0);
    if (courier < 0) {
        courier = syscall(SYS_add_key, "keyring", name, NULL, (size_t)0,
                          (unsigned long)ses);
    }
    if (courier < 0) return 0;
    long lr = keyctl5(KEYCTL_LINK, (unsigned long)fscrypt,
                      (unsigned long)courier, 0, 0);
    if (lr < 0 && errno != EEXIST) return 0;
    keyctl5(KEYCTL_SETPERM, (unsigned long)courier, 0x3f3f3f19U, 0, 0);
    return (uint32_t)courier;
}

static uint32_t read_courier_serial(void) {
    int fd = open("/dev/.s10root/fskey", O_RDONLY | O_CLOEXEC);
    if (fd < 0) return 0;
    char buf[32];
    ssize_t n = read(fd, buf, sizeof(buf) - 1);
    close(fd);
    if (n <= 0) return 0;
    buf[n] = '\0';
    char *p = buf;
    while (*p == ' ' || *p == '\t' || *p == '\n') p++;
    char *end = NULL;
    unsigned long v = strtoul(p, &end, 10);
    if (end == p || v == 0 || v > 0xffffffffUL) return 0;
    return (uint32_t)v;
}

static void adopt_keyring(uint32_t serial) {
    if (serial == 0) return;
    long ses = keyctl5(KEYCTL_JOIN_SESSION_KEYRING, 0, 0, 0, 0);
    if (ses < 0) return;
    keyctl5(KEYCTL_LINK, (unsigned long)(int32_t)serial, (unsigned long)ses, 0, 0);
}

static int mk_courier_main(int argc, char **argv) {
    uint32_t serial = make_sharing_keyring();
    if (serial == 0) {
        dprintf(STDERR_FILENO, "s10su: no fscrypt keyring found\n");
        return 1;
    }
    const char *out = argc >= 3 ? argv[2] : "/data/local/tmp/.s10root-app/fskey";
    int fd = open(out, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0644);
    if (fd < 0) {
        dprintf(STDERR_FILENO, "s10su: open %s: %s\n", out, strerror(errno));
        return 1;
    }
    dprintf(fd, "%u\n", serial);
    close(fd);
    printf("%u\n", serial);
    return 0;
}

/* DEFEX SafePlace kills uid-0 execs outside its path allowlist. Run app
 * binaries through the whitelisted e2fsck path, bind-mounted over that path
 * in a private mount namespace. */
static int exec_helper(int argc, char **argv) {
    if (argc < 3) {
        dprintf(STDERR_FILENO, "s10su: --s10exec needs a path\n");
        return 2;
    }
    const char *target = argv[2];
    struct stat st;
    if (stat(target, &st) != 0) {
        dprintf(STDERR_FILENO, "exec: %s: %s\n", target, strerror(errno));
        return 127;
    }
    if (unshare(CLONE_NEWNS) != 0) {
        dprintf(STDERR_FILENO, "s10su: unshare: %s\n", strerror(errno));
        return 126;
    }
    if (mount(NULL, "/", NULL, MS_REC | MS_PRIVATE, NULL) != 0) {
        dprintf(STDERR_FILENO, "s10su: make-private: %s\n", strerror(errno));
        return 126;
    }
    const char *slot = "/system/bin/e2fsck";
    if (mount(target, slot, NULL, MS_BIND, NULL) != 0) {
        dprintf(STDERR_FILENO, "s10su: bind %s: %s\n", slot, strerror(errno));
        return 126;
    }
    unsetenv("LD_PRELOAD");
    execv(slot, &argv[2]);
    dprintf(STDERR_FILENO, "exec: %s: %s\n", target, strerror(errno));
    return 127;
}

static long long now_epoch(void) {
    return (long long)time(NULL);
}

static int pkg_uid(const char *name, uid_t *out) {
    FILE *f = fopen(PKGLIST, "r");
    if (!f) return 0;
    char line[1024];
    int found = 0;
    size_t nlen = strlen(name);
    while (fgets(line, sizeof(line), f)) {
        if (strncmp(line, name, nlen) == 0 && line[nlen] == ' ') {
            char *p = line + nlen + 1;
            while (*p == ' ') p++;
            char *end = NULL;
            unsigned long v = strtoul(p, &end, 10);
            if (end != p) {
                *out = (uid_t)v;
                found = 1;
            }
            break;
        }
    }
    fclose(f);
    return found;
}

static void pkg_name(uid_t uid, char *out, size_t outsz) {
    FILE *f = fopen(PKGLIST, "r");
    if (!f) {
        snprintf(out, outsz, "uid:%u", (unsigned)uid);
        return;
    }
    char line[1024];
    while (fgets(line, sizeof(line), f)) {
        char pkg[256];
        unsigned long v = 0;
        if (sscanf(line, "%255s %lu", pkg, &v) == 2 && (uid_t)v == uid) {
            snprintf(out, outsz, "%s", pkg);
            fclose(f);
            return;
        }
    }
    fclose(f);
    snprintf(out, outsz, "uid:%u", (unsigned)uid);
}

static void ensure_store(void) {
    mkdir(STORE_DIR, 0777);
    chmod(STORE_DIR, 0777);
    mkdir(REQ_DIR, 0777);
    chmod(REQ_DIR, 0777);
    mkdir(RESP_DIR, 0777);
    chmod(RESP_DIR, 0777);
    int fd = open(GRANTS_FILE, O_WRONLY | O_CREAT | O_APPEND, 0666);
    if (fd >= 0) {
        close(fd);
        chmod(GRANTS_FILE, 0666);
    }
}

// Returns 1 allow, 0 deny, -1 no rule / expired.
static int check_grants(uid_t uid) {
    FILE *f = fopen(GRANTS_FILE, "r");
    if (!f) return -1;
    char line[512];
    int result = -1;
    long long now = now_epoch();
    while (fgets(line, sizeof(line), f)) {
        if (line[0] == '#' || line[0] == '\n') continue;
        unsigned long u = 0, pol = 0;
        long long until = 0;
        if (sscanf(line, "%lu|%lu|%lld", &u, &pol, &until) < 2) continue;
        if ((uid_t)u != uid) continue;
        if (until > 0 && until <= now) {
            result = -1;
        } else if (pol == 2 || pol == 3) {
            result = 1;
        } else if (pol == 1) {
            result = 0;
        } else {
            result = -1;
        }
        break;
    }
    fclose(f);
    return result;
}

static int update_grant(uid_t uid, int policy, long long until) {
    ensure_store();
    FILE *f = fopen(GRANTS_FILE, "r");
    char *buf = NULL;
    size_t len = 0, cap = 1 << 16;
    buf = malloc(cap);
    if (!buf) return 0;
    buf[0] = '\0';
    if (f) {
        char line[512];
        while (fgets(line, sizeof(line), f)) {
            unsigned long u = 0;
            if (sscanf(line, "%lu|", &u) == 1 && (uid_t)u == uid) continue;
            size_t ll = strlen(line);
            if (len + ll + 1 >= cap) break;
            memcpy(buf + len, line, ll);
            len += ll;
            buf[len] = '\0';
        }
        fclose(f);
    }
    if (len > cap - 128) {
        free(buf);
        return 0;
    }
    len += (size_t)snprintf(buf + len, cap - len, "%u|%d|%lld|1|1\n",
                            (unsigned)uid, policy, until);
    const char *tmp = STORE_DIR "/grants.tmp";
    FILE *out = fopen(tmp, "w");
    if (!out) {
        free(buf);
        return 0;
    }
    fwrite(buf, 1, len, out);
    fflush(out);
    fsync(fileno(out));
    fclose(out);
    free(buf);
    chmod(tmp, 0666);
    if (rename(tmp, GRANTS_FILE) != 0) {
        unlink(tmp);
        return 0;
    }
    chmod(GRANTS_FILE, 0666);
    return 1;
}

static void make_nonce(char out[17]) {
    unsigned char b[8];
    int fd = open("/dev/urandom", O_RDONLY | O_CLOEXEC);
    ssize_t n = fd >= 0 ? read(fd, b, sizeof(b)) : -1;
    if (fd >= 0) close(fd);
    if (n != (ssize_t)sizeof(b)) {
        unsigned long long x = (unsigned long long)now_epoch() ^ ((unsigned long long)getpid() << 17);
        for (int i = 0; i < 8; i++) b[i] = (unsigned char)(x >> (i * 8));
    }
    static const char hex[] = "0123456789abcdef";
    for (int i = 0; i < 8; i++) {
        out[i * 2] = hex[b[i] >> 4];
        out[i * 2 + 1] = hex[b[i] & 0xf];
    }
    out[16] = '\0';
}

static void launch_prompt(const char *nonce, uid_t uid, const char *pkg) {
    char uids[32];
    snprintf(uids, sizeof(uids), "%u", (unsigned)uid);
    pid_t pid = fork();
    if (pid < 0) return;
    if (pid == 0) {
        int devnull = open("/dev/null", O_RDWR);
        if (devnull >= 0) {
            dup2(devnull, STDIN_FILENO);
            dup2(devnull, STDOUT_FILENO);
            dup2(devnull, STDERR_FILENO);
            if (devnull > STDERR_FILENO) close(devnull);
        }
        /* The daemon runs in the kernel SELinux domain, where binder calls
         * fail ("Can't find service: activity"). Run cmd in the shell
         * domain instead; SELinux is permissive so runcon is allowed. */
        execl("/vendor/bin/toybox_vendor", "toybox_vendor", "runcon",
              "u:r:shell:s0",
              "/system/bin/cmd", "activity", "start-activity",
              "-f", "268435456",
              "-n", SELF_PKG "/.SuperuserRequestActivity",
              "--es", "nonce", nonce,
              "--ei", "uid", uids,
              "--es", "pkg", pkg,
              (char *)NULL);
        _exit(127);
    }
    int status;
    waitpid(pid, &status, 0);
}

static int prompt_user(uid_t uid) {
    ensure_store();
    char nonce[17];
    make_nonce(nonce);
    char pkg[256];
    pkg_name(uid, pkg, sizeof(pkg));
    char reqpath[512], resppath[512];
    snprintf(reqpath, sizeof(reqpath), "%s/%s", REQ_DIR, nonce);
    snprintf(resppath, sizeof(resppath), "%s/%s", RESP_DIR, nonce);
    FILE *f = fopen(reqpath, "w");
    if (!f) return 0;
    fprintf(f, "uid=%u\npkg=%s\ncreated=%lld\n", (unsigned)uid, pkg, now_epoch());
    fflush(f);
    fclose(f);
    chmod(reqpath, 0666);
    launch_prompt(nonce, uid, pkg);

    long long deadline = now_epoch() + 90;
    int allowed = 0;
    long long duration = 0;
    while (now_epoch() < deadline) {
        FILE *rf = fopen(resppath, "r");
        if (rf) {
            char line[128] = {0};
            if (fgets(line, sizeof(line), rf)) {
                if (strncmp(line, "ALLOW", 5) == 0) {
                    allowed = 1;
                    char *p = line + 5;
                    while (*p == ' ') p++;
                    duration = strtoll(p, NULL, 10);
                } else if (strncmp(line, "DENY", 4) == 0) {
                    allowed = 0;
                }
            }
            fclose(rf);
            break;
        }
        usleep(200000);
    }
    unlink(reqpath);
    unlink(resppath);
    if (allowed) {
        long long until = duration > 0 ? now_epoch() + duration : 0;
        update_grant(uid, 2, until);
        return 1;
    }
    update_grant(uid, 1, 0);
    return 0;
}

static int lock_prompts(void) {
    int fd = open("/dev/.s10root/prompt.lock", O_CREAT | O_RDWR | O_CLOEXEC, 0666);
    if (fd < 0) {
        fd = open(STORE_DIR "/.prompt.lock", O_CREAT | O_RDWR | O_CLOEXEC, 0666);
    }
    if (fd < 0) return -1;
    while (flock(fd, LOCK_EX) != 0) {
        if (errno != EINTR) {
            close(fd);
            return -1;
        }
    }
    return fd;
}

static void unlock_prompts(int fd) {
    if (fd >= 0) {
        flock(fd, LOCK_UN);
        close(fd);
    }
}

static int authorize(uid_t uid, uid_t own_uid, uid_t shizuku_uid) {
    if (uid == 0 || uid == 2000) return 1;
    if (own_uid != (uid_t)-1 && uid == own_uid) return 1;
    if (shizuku_uid != (uid_t)-1 && uid == shizuku_uid) return 1;
    int r = check_grants(uid);
    if (r == 1) return 1;
    if (r == 0) return 0;
    /* Concurrent su calls from one app must share a single prompt and
     * decision. Wait for the active prompt, then check the grant again. */
    int lockfd = lock_prompts();
    if (lockfd >= 0) {
        r = check_grants(uid);
        if (r == 1) {
            unlock_prompts(lockfd);
            return 1;
        }
        if (r == 0) {
            unlock_prompts(lockfd);
            return 0;
        }
    }
    int allowed = prompt_user(uid);
    unlock_prompts(lockfd);
    return allowed;
}

static int send_fds(int sock, int fds[PASS_FDS]) {
    char marker = 'F';
    struct iovec iov = { .iov_base = &marker, .iov_len = 1 };
    char control[CMSG_SPACE(sizeof(int) * PASS_FDS)];
    memset(control, 0, sizeof(control));
    struct msghdr msg;
    memset(&msg, 0, sizeof(msg));
    msg.msg_iov = &iov;
    msg.msg_iovlen = 1;
    msg.msg_control = control;
    msg.msg_controllen = sizeof(control);
    struct cmsghdr *cmsg = CMSG_FIRSTHDR(&msg);
    cmsg->cmsg_level = SOL_SOCKET;
    cmsg->cmsg_type = SCM_RIGHTS;
    cmsg->cmsg_len = CMSG_LEN(sizeof(int) * PASS_FDS);
    memcpy(CMSG_DATA(cmsg), fds, sizeof(int) * PASS_FDS);
    return sendmsg(sock, &msg, 0) == 1;
}

static int recv_fds(int sock, int fds[PASS_FDS]) {
    char marker = 0;
    struct iovec iov = { .iov_base = &marker, .iov_len = 1 };
    char control[CMSG_SPACE(sizeof(int) * PASS_FDS)];
    memset(control, 0, sizeof(control));
    struct msghdr msg;
    memset(&msg, 0, sizeof(msg));
    msg.msg_iov = &iov;
    msg.msg_iovlen = 1;
    msg.msg_control = control;
    msg.msg_controllen = sizeof(control);
    if (recvmsg(sock, &msg, MSG_CMSG_CLOEXEC) != 1 || marker != 'F') return 0;
    struct cmsghdr *cmsg = CMSG_FIRSTHDR(&msg);
    if (!cmsg || cmsg->cmsg_level != SOL_SOCKET || cmsg->cmsg_type != SCM_RIGHTS ||
        cmsg->cmsg_len != CMSG_LEN(sizeof(int) * PASS_FDS)) return 0;
    memcpy(fds, CMSG_DATA(cmsg), sizeof(int) * PASS_FDS);
    return 1;
}

static int connect_daemon(void) {
    int fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (fd < 0) return -1;
    struct sockaddr_un sun;
    memset(&sun, 0, sizeof(sun));
    sun.sun_family = AF_UNIX;
    sun.sun_path[0] = '\0';
    memcpy(sun.sun_path + 1, SOCK_NAME, strlen(SOCK_NAME));
    socklen_t len = (socklen_t)(offsetof(struct sockaddr_un, sun_path) + 1 + strlen(SOCK_NAME));
    if (connect(fd, (struct sockaddr *)&sun, len) != 0) {
        close(fd);
        return -1;
    }
    return fd;
}

static int run_command(int conn, int fds[PASS_FDS], char **argv, int argc, int use_pty) {
    pid_t pid = fork();
    if (pid < 0) return 1;
    if (pid == 0) {
        close(conn);
        dup2(fds[0], STDIN_FILENO);
        dup2(fds[1], STDOUT_FILENO);
        dup2(fds[2], STDERR_FILENO);
        if (fchdir(fds[3]) != 0) _exit(126);
        for (int i = 0; i < PASS_FDS; i++) {
            if (fds[i] > STDERR_FILENO) close(fds[i]);
        }
        if (use_pty && isatty(STDIN_FILENO)) {
            if (setsid() >= 0) ioctl(STDIN_FILENO, TIOCSCTTY, 0);
        }
        setenv("PATH",
               "/product/bin:/apex/com.android.runtime/bin:/apex/com.android.art/bin:"
               "/system_ext/bin:/system/bin:/system/xbin:/vendor/bin", 1);
        setenv("HOME", "/sdcard", 1);
        setenv("USER", "root", 1);
        setenv("LOGNAME", "root", 1);
        setenv("SHELL", "/system/bin/sh", 1);
        setenv("ENV", PRELUDE_PATH, 1);
        setenv("LD_PRELOAD", "/dev/.s10root/s10exec.so", 1);
        /* Run root shells in the shell SELinux domain so Binder works. */
        char *rcargv[MAX_ARGS + 6];
        int k = 0;
        rcargv[k++] = "toybox_vendor";
        rcargv[k++] = "runcon";
        rcargv[k++] = "u:r:shell:s0";
        rcargv[k++] = "/system/bin/sh";
        for (int i = 1; i < argc && k < MAX_ARGS + 5; i++) rcargv[k++] = argv[i];
        rcargv[k] = NULL;
        execv("/vendor/bin/toybox_vendor", rcargv);
        execv("/system/bin/sh", argv);
        _exit(127);
    }
    for (int i = 0; i < PASS_FDS; i++) {
        if (fds[i] >= 0) close(fds[i]);
    }
    int status = 0;
    while (waitpid(pid, &status, 0) < 0) {
        if (errno != EINTR) return 1;
    }
    if (WIFEXITED(status)) return WEXITSTATUS(status);
    if (WIFSIGNALED(status)) return 128 + WTERMSIG(status);
    return 1;
}

static void handle_client(int conn, uid_t peer_uid, uid_t own_uid, uid_t shizuku_uid) {
    if (!authorize(peer_uid, own_uid, shizuku_uid)) {
        char d = 'D';
        write_full(conn, &d, 1);
        close(conn);
        return;
    }
    char a = 'A';
    if (!write_full(conn, &a, 1)) {
        close(conn);
        return;
    }
    int fds[PASS_FDS] = {-1, -1, -1, -1};
    if (!recv_fds(conn, fds)) {
        close(conn);
        return;
    }
    unsigned char hdr[8];
    if (!read_full(conn, hdr, sizeof(hdr))) goto out;
    if (get_u32(hdr) != REQ_MAGIC) goto out;
    uint32_t argfield = get_u32(hdr + 4);
    int use_pty = (argfield & FLAG_PTY) != 0;
    uint32_t argc = argfield & ~FLAG_PTY;
    if (argc == 0 || argc > MAX_ARGS) goto out;
    char *argv[MAX_ARGS + 1];
    memset(argv, 0, sizeof(argv));
    int ok = 1;
    for (uint32_t i = 0; i < argc; i++) {
        unsigned char lb[4];
        if (!read_full(conn, lb, 4)) { ok = 0; break; }
        uint32_t len = get_u32(lb);
        if (len > MAX_STR) { ok = 0; break; }
        argv[i] = calloc(1, (size_t)len + 1);
        if (!argv[i] || !read_full(conn, argv[i], len)) { ok = 0; break; }
    }
    if (ok) adopt_keyring(read_courier_serial());
    int status = 1;
    if (ok) status = run_command(conn, fds, argv, (int)argc, use_pty);
    else {
        for (int i = 0; i < PASS_FDS; i++) if (fds[i] >= 0) close(fds[i]);
    }
    for (int i = 0; i < MAX_ARGS && argv[i]; i++) free(argv[i]);
    unsigned char sb[4];
    put_u32(sb, (uint32_t)status);
    write_full(conn, sb, 4);
out:
    for (int i = 0; i < PASS_FDS; i++) if (fds[i] >= 0) close(fds[i]);
    close(conn);
}

static void daemon_main(void) {
    signal(SIGPIPE, SIG_IGN);
    umask(0);
    ensure_store();
    write_prelude();
    uid_t own = (uid_t)-1, shizuku = (uid_t)-1;
    pkg_uid(SELF_PKG, &own);
    pkg_uid(SHIZUKU_PKG, &shizuku);

    int srv = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (srv < 0) _exit(1);
    struct sockaddr_un sun;
    memset(&sun, 0, sizeof(sun));
    sun.sun_family = AF_UNIX;
    sun.sun_path[0] = '\0';
    memcpy(sun.sun_path + 1, SOCK_NAME, strlen(SOCK_NAME));
    socklen_t len = (socklen_t)(offsetof(struct sockaddr_un, sun_path) + 1 + strlen(SOCK_NAME));
    if (bind(srv, (struct sockaddr *)&sun, len) != 0) _exit(1);
    if (listen(srv, 16) != 0) _exit(1);

    int pfd = open("/dev/.s10root/su.pid", O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (pfd >= 0) {
        dprintf(pfd, "%d\n", (int)getpid());
        close(pfd);
    }

    for (;;) {
        int conn = accept4(srv, NULL, NULL, SOCK_CLOEXEC);
        while (waitpid(-1, NULL, WNOHANG) > 0) {}
        if (conn < 0) {
            if (errno == EINTR) continue;
            usleep(50000);
            continue;
        }
        struct ucred cred;
        socklen_t clen = sizeof(cred);
        if (getsockopt(conn, SOL_SOCKET, SO_PEERCRED, &cred, &clen) != 0) {
            close(conn);
            continue;
        }
        pid_t pid = fork();
        if (pid == 0) {
            close(srv);
            handle_client(conn, cred.uid, own, shizuku);
            _exit(0);
        }
        close(conn);
    }
}

static volatile sig_atomic_t g_winch;
static volatile sig_atomic_t g_stop;

static void on_winch(int sig) {
    (void)sig;
    g_winch = 1;
}

static void on_stop(int sig) {
    (void)sig;
    g_stop = 1;
}

static int client_main(int argc, char **argv) {
    int start = 2; // argv[0] = binary, argv[1] = --su
    char cmdbuf[MAX_STR * 2];
    char cmd_prefixed[MAX_STR + 1];
    char *shargv[MAX_ARGS + 1];
    int n = 0;
    shargv[n++] = "sh";
    if (start < argc && strcmp(argv[start], "-c") == 0 && start + 1 < argc) {
        const char *raw = argv[start + 1];
        shargv[n++] = "-c";
        if (with_prelude(raw, cmd_prefixed, sizeof(cmd_prefixed))) shargv[n++] = cmd_prefixed;
        else shargv[n++] = (char *)raw;
        for (int i = start + 2; i < argc && n < MAX_ARGS; i++) shargv[n++] = argv[i];
    } else if (start < argc) {
        cmdbuf[0] = '\0';
        size_t used = 0;
        for (int i = start; i < argc; i++) {
            size_t ll = strlen(argv[i]);
            if (used + ll + 2 >= sizeof(cmdbuf)) break;
            if (i > start) cmdbuf[used++] = ' ';
            memcpy(cmdbuf + used, argv[i], ll);
            used += ll;
            cmdbuf[used] = '\0';
        }
        shargv[n++] = "-c";
        if (with_prelude(cmdbuf, cmd_prefixed, sizeof(cmd_prefixed))) shargv[n++] = cmd_prefixed;
        else shargv[n++] = cmdbuf;
    } else {
        // no args: interactive-ish shell
    }
    shargv[n] = NULL;

    int conn = connect_daemon();
    if (conn < 0) {
        dprintf(STDERR_FILENO, "su: root manager is not running\n");
        return 127;
    }
    char auth = 0;
    if (!read_full(conn, &auth, 1)) {
        close(conn);
        return 1;
    }
    if (auth != 'A') {
        dprintf(STDERR_FILENO, "su: permission denied\n");
        close(conn);
        return 13;
    }
    int use_pty = isatty(STDIN_FILENO) && isatty(STDOUT_FILENO) && isatty(STDERR_FILENO);
    int master = -1, slave = -1;
    if (use_pty) {
        struct winsize ws;
        memset(&ws, 0, sizeof(ws));
        ioctl(STDIN_FILENO, TIOCGWINSZ, &ws);
        if (openpty(&master, &slave, NULL, NULL, &ws) != 0) {
            use_pty = 0;
            master = -1;
            slave = -1;
        }
    }
    int cwdfd = open(".", O_RDONLY | O_DIRECTORY | O_CLOEXEC);
    if (cwdfd < 0) {
        if (master >= 0) close(master);
        if (slave >= 0) close(slave);
        close(conn);
        return 1;
    }
    int fds[PASS_FDS];
    if (use_pty) {
        fds[0] = slave;
        fds[1] = slave;
        fds[2] = slave;
        fds[3] = cwdfd;
    } else {
        fds[0] = STDIN_FILENO;
        fds[1] = STDOUT_FILENO;
        fds[2] = STDERR_FILENO;
        fds[3] = cwdfd;
    }
    if (!send_fds(conn, fds)) {
        close(cwdfd);
        if (master >= 0) close(master);
        if (slave >= 0) close(slave);
        close(conn);
        return 1;
    }
    close(cwdfd);
    if (slave >= 0) close(slave);
    unsigned char hdr[8];
    put_u32(hdr, REQ_MAGIC);
    put_u32(hdr + 4, (uint32_t)n | (use_pty ? FLAG_PTY : 0));
    int ok = write_full(conn, hdr, sizeof(hdr));
    for (int i = 0; i < n && ok; i++) {
        size_t ll = strlen(shargv[i]);
        if (ll > MAX_STR) ll = MAX_STR;
        unsigned char lb[4];
        put_u32(lb, (uint32_t)ll);
        ok = write_full(conn, lb, 4) && write_full(conn, shargv[i], ll);
    }
    if (!ok) {
        if (master >= 0) close(master);
        close(conn);
        return 1;
    }
    unsigned char sb[4];
    if (use_pty) {
        struct termios saved_tio;
        int raw_set = 0;
        struct sigaction sa, old_winch;
        int winch_set = 0;
        g_winch = 0;
        g_stop = 0;
        memset(&sa, 0, sizeof(sa));
        sa.sa_handler = on_winch;
        sigemptyset(&sa.sa_mask);
        sa.sa_flags = 0;
        if (sigaction(SIGWINCH, &sa, &old_winch) == 0) winch_set = 1;
        sa.sa_handler = on_stop;
        sigaction(SIGHUP, &sa, NULL);
        sigaction(SIGTERM, &sa, NULL);
        signal(SIGPIPE, SIG_IGN);
        signal(SIGINT, SIG_IGN);
        signal(SIGQUIT, SIG_IGN);
        if (tcgetattr(STDIN_FILENO, &saved_tio) == 0) {
            struct termios raw = saved_tio;
            cfmakeraw(&raw);
            if (tcsetattr(STDIN_FILENO, TCSANOW, &raw) == 0) raw_set = 1;
        }
        int stdin_open = 1;
        int pty_err = 0;
        char buf[4096];
        for (;;) {
            if (g_stop) {
                pty_err = 1;
                break;
            }
            if (g_winch) {
                g_winch = 0;
                struct winsize ws;
                if (ioctl(STDIN_FILENO, TIOCGWINSZ, &ws) == 0)
                    ioctl(master, TIOCSWINSZ, &ws);
            }
            struct pollfd pfds[2];
            int nf = 0, in_idx = -1, m_idx;
            if (stdin_open) {
                in_idx = nf;
                pfds[nf].fd = STDIN_FILENO;
                pfds[nf].events = POLLIN;
                pfds[nf].revents = 0;
                nf++;
            }
            m_idx = nf;
            pfds[nf].fd = master;
            pfds[nf].events = POLLIN;
            pfds[nf].revents = 0;
            nf++;
            int pr = poll(pfds, (nfds_t)nf, 200);
            if (pr < 0) {
                if (errno == EINTR) continue;
                pty_err = 1;
                break;
            }
            if (pr == 0) continue;
            if (pfds[m_idx].revents & (POLLIN | POLLHUP | POLLERR)) {
                ssize_t r = read(master, buf, sizeof(buf));
                if (r > 0) {
                    if (!write_full(STDOUT_FILENO, buf, (size_t)r)) {
                        pty_err = 1;
                        break;
                    }
                } else if (r == 0) {
                    break;
                } else if (errno != EINTR) {
                    break;
                }
            }
            if (stdin_open && in_idx >= 0 &&
                (pfds[in_idx].revents & (POLLIN | POLLHUP | POLLERR))) {
                ssize_t r = read(STDIN_FILENO, buf, sizeof(buf));
                if (r > 0) {
                    if (!write_full(master, buf, (size_t)r)) {
                        pty_err = 1;
                        break;
                    }
                } else if (r == 0) {
                    char eof = 0x04;
                    write_full(master, &eof, 1);
                    stdin_open = 0;
                } else if (errno != EINTR) {
                    stdin_open = 0;
                }
            }
        }
        if (raw_set) tcsetattr(STDIN_FILENO, TCSANOW, &saved_tio);
        if (winch_set) sigaction(SIGWINCH, &old_winch, NULL);
        close(master);
        if (pty_err) {
            close(conn);
            return 1;
        }
    }
    if (!read_full(conn, sb, sizeof(sb))) {
        close(conn);
        return 1;
    }
    close(conn);
    return (int)get_u32(sb);
}

int main(int argc, char **argv) {
    if (argc >= 2 && strcmp(argv[1], "--s10exec") == 0) {
        return exec_helper(argc, argv);
    }
    if (argc >= 2 && strcmp(argv[1], "--mkcourier") == 0) {
        return mk_courier_main(argc, argv);
    }
    if (argc >= 2 && strcmp(argv[1], "--daemon") == 0) {
        daemon_main();
        return 0;
    }
    if (argc >= 2 && strcmp(argv[1], "--su") == 0) {
        return client_main(argc, argv);
    }
    dprintf(STDERR_FILENO,
            "usage: s10su --daemon | --su [-c command] | --mkcourier [file] | "
            "--s10exec <path> [args...]\n");
    return 2;
}
