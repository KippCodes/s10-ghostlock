// s10binmgr — build a memory-only /system/bin mirror with su, without Magisk.
// Static helper: mounts tmpfs on /system/bin, binds the stock dir at ORIG,
// then binds each stock file/dir onto its own /system/bin/<name> path
// (symlinks are recreated). Bind mounts keep the exec path under
// /system/bin, which Samsung DEFEX allows; symlinks to .orig do not
// (DEFEX kills them with SIGKILL). Checks that /system/bin/sh and
// /vendor/bin/toybox_vendor run; reverts on fail.
//
// Mode --ns PID ORIG S10SU also enters the mount namespace of PID (zygote)
// and builds the same mirror there, plus the su wrapper and s10su client,
// so app processes forked from zygote see /system/bin/su.
#define _GNU_SOURCE
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mount.h>
#include <sys/stat.h>
#ifndef MS_PRIVATE
#define MS_PRIVATE (1 << 18)
#endif
#ifndef MS_REC
#define MS_REC 16384
#endif
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>

static const char *g_host = NULL;
static const char *g_orig = NULL;

static void revert_mirror(void) {
    umount2("/system/bin", MNT_DETACH);
    umount2(g_orig ? g_orig : "/system_ext/bin/.s10orig", MNT_DETACH);
    if (g_host) umount2(g_host, MNT_DETACH);
}

static int run_ok(const char *path, const char *arg1, const char *arg2) {
    pid_t pid = fork();
    if (pid < 0) return 0;
    if (pid == 0) {
        int devnull = open("/dev/null", O_RDWR);
        if (devnull >= 0) {
            dup2(devnull, STDIN_FILENO);
            dup2(devnull, STDOUT_FILENO);
            if (devnull > STDERR_FILENO) close(devnull);
        }
        execl(path, path, arg1, arg2, (char *)NULL);
        perror(path);
        _exit(127);
    }
    int status = 0;
    while (waitpid(pid, &status, 0) < 0) {
        if (errno != EINTR) return 0;
    }
    if (!(WIFEXITED(status) && WEXITSTATUS(status) == 0))
        fprintf(stderr, "binmgr: run %s %s status=%04x\n", path, arg1 ? arg1 : "", status);
    return WIFEXITED(status) && WEXITSTATUS(status) == 0;
}

static int copy_file(const char *src, const char *dst) {
    int in = open(src, O_RDONLY);
    if (in < 0) return -1;
    int out = open(dst, O_WRONLY | O_CREAT | O_TRUNC, 0755);
    if (out < 0) { close(in); return -1; }
    char buf[65536];
    ssize_t n;
    int ok = 0;
    while ((n = read(in, buf, sizeof(buf))) > 0) {
        ssize_t off = 0;
        while (off < n) {
            ssize_t w = write(out, buf + off, (size_t)(n - off));
            if (w <= 0) { ok = -1; break; }
            off += w;
        }
        if (ok) break;
    }
    if (n < 0) ok = -1;
    close(in);
    close(out);
    if (ok == 0) chmod(dst, 0755);
    return ok;
}

/* Build the mirror in the current mount namespace. orig is a directory on a
 * writable mount (e.g. /system_ext/bin/.s10orig in init ns, or
 * /dev/.s10mgr/orig in a zygote namespace). */
static int build_mirror(const char *orig, const char *setup_su_src) {
    if (mount(NULL, "/", NULL, MS_REC | MS_PRIVATE, NULL) != 0)
        perror("make-private");
    if (mount(NULL, "/", NULL, MS_REC | MS_PRIVATE, NULL) != 0)
        perror("make-private");
    struct stat st;
    if (stat(orig, &st) != 0 && mkdir(orig, 0755) != 0) {
        perror("mkdir orig");
        return 1;
    }
    /* Drop stale binds left on orig by an earlier run. */
    while (umount2(orig, MNT_DETACH) == 0) { }
    if (mount("/system/bin", orig, NULL, MS_BIND, NULL) != 0) {
        perror("bind orig");
        return 1;
    }
    if (mount("binmirror", "/system/bin", "tmpfs", 0, "mode=755") != 0) {
        perror("mount tmpfs");
        revert_mirror();
        return 1;
    }
    DIR *d = opendir(orig);
    if (!d) {
        perror("opendir");
        revert_mirror();
        return 1;
    }
    int linked = 0, failed = 0;
    struct dirent *de;
    char src[4096], dst[4096], target[4096];
    while ((de = readdir(d)) != NULL) {
        const char *n = de->d_name;
        if (strcmp(n, ".") == 0 || strcmp(n, "..") == 0) continue;
        if (strcmp(n, "su") == 0 || strcmp(n, ".orig") == 0) continue;
        /* Host names for the daemon/client copies; leave them free so
         * rootd_setup.sh (or this tool) can write s10su there. */
        if (strcmp(n, "fsck.exfat") == 0 || strcmp(n, "mkfs.exfat") == 0) continue;
        snprintf(src, sizeof(src), "%s/%s", orig, n);
        snprintf(dst, sizeof(dst), "/system/bin/%s", n);
        struct stat est;
        if (lstat(src, &est) != 0) {
            failed++;
            if (failed <= 5) fprintf(stderr, "lstat %s failed: %s\n", n, strerror(errno));
            continue;
        }
        unlink(dst);
        int ok = -1;
        if (S_ISLNK(est.st_mode)) {
            ssize_t len = readlink(src, target, sizeof(target) - 1);
            if (len > 0) {
                target[len] = 0;
                ok = symlink(target, dst);
            }
        } else {
            if (S_ISDIR(est.st_mode)) {
                ok = (mkdir(dst, 0755) == 0 || errno == EEXIST) ? 0 : -1;
            } else {
                int fd = open(dst, O_CREAT | O_WRONLY | O_TRUNC, 0644);
                ok = fd < 0 ? -1 : 0;
                if (fd >= 0) close(fd);
            }
            if (ok == 0) ok = mount(src, dst, NULL, MS_BIND, NULL);
        }
        if (ok == 0) {
            linked++;
        } else {
            failed++;
            if (failed <= 8) fprintf(stderr, "binmgr: fail %s: %s\n", n, strerror(errno));
        }
    }
    closedir(d);
    printf("binmgr: linked=%d failed=%d\n", linked, failed);

    int sh_ok = run_ok("/system/bin/sh", "-c", "echo rootd_mirror_shell_ok");
    int tb_ok = run_ok("/vendor/bin/toybox_vendor", "true", NULL);
    int ok = sh_ok && tb_ok;
    if (!ok) {
        fprintf(stderr, "binmgr: verification failed, reverting\n");
        revert_mirror();
        return 1;
    }

    if (setup_su_src) {
        if (copy_file(setup_su_src, "/system/bin/mkfs.exfat") != 0 ||
            copy_file(setup_su_src, "/system/bin/fsck.exfat") != 0) {
            perror("copy s10su");
            revert_mirror();
            return 1;
        }
        int fd = open("/system/bin/su", O_WRONLY | O_CREAT | O_TRUNC, 0755);
        if (fd < 0) {
            perror("write su");
            revert_mirror();
            return 1;
        }
        const char *line = "#!/system/bin/sh\nexec /system/bin/mkfs.exfat --su \"$@\"\n";
        if (write(fd, line, strlen(line)) != (ssize_t)strlen(line)) {
            perror("write su body");
            close(fd);
            revert_mirror();
            return 1;
        }
        close(fd);
        chmod("/system/bin/su", 0755);
    }
    printf("binmgr: mirror ready\n");
    return 0;
}

int main(int argc, char **argv) {
    if (argc >= 2 && strcmp(argv[1], "--revert") == 0) {
        revert_mirror();
        printf("binmgr: reverted\n");
        return 0;
    }
    if (argc >= 5 && strcmp(argv[1], "--ns") == 0) {
        /* --ns PID ORIG S10SU : enter PID's mount namespace, mirror there. */
        int pid = atoi(argv[2]);
        const char *orig = argv[3];
        const char *s10su = argv[4];
        char nspath[64];
        snprintf(nspath, sizeof(nspath), "/proc/%d/ns/mnt", pid);
        int nsfd = open(nspath, O_RDONLY);
        if (nsfd < 0) {
            fprintf(stderr, "binmgr: open %s: %s\n", nspath, strerror(errno));
            return 1;
        }
        if (setns(nsfd, CLONE_NEWNS) != 0) {
            fprintf(stderr, "binmgr: setns %s: %s\n", nspath, strerror(errno));
            close(nsfd);
            return 1;
        }
        close(nsfd);
        g_orig = orig;
        g_host = NULL;   /* never unmount anything in a foreign namespace */
        char parent[4096];
        snprintf(parent, sizeof(parent), "%s", orig);
        char *slash = strrchr(parent, '/');
        if (slash && slash != parent) {
            *slash = 0;
            mkdir(parent, 0755);
            /* Private tmpfs for the mirror source; the mount is visible
             * only in this namespace (the /dev dentry is shared). */
            mount("s10mgr", parent, "tmpfs", 0, "mode=700");
            mkdir(orig, 0755);
        }
        int rc = build_mirror(orig, s10su);
        printf("binmgr: ns pid=%d rc=%d\n", pid, rc);
        return rc;
    }
    if (argc < 3 || strcmp(argv[1], "--setup") != 0) {
        fprintf(stderr, "usage: s10binmgr --setup ORIG_DIR [HOST] | --revert | --ns PID ORIG S10SU\n");
        return 2;
    }
    const char *orig = argv[2];
    if (argc >= 4) g_host = argv[3];
    g_orig = orig;
    return build_mirror(orig, NULL);
}
