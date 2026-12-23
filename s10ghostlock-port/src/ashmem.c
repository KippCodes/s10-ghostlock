#define _GNU_SOURCE
#include "util.h"
#include "koffsets.h"
#include <dirent.h>
#include <sys/stat.h>

static void strip_nl(char *s) {
    size_t n = strcspn(s, "\r\n");
    s[n] = 0;
}

int open_ashmem_compat(char *path_out, size_t path_out_sz) {
    if (path_out && path_out_sz) path_out[0] = 0;

    char boot_id[128] = {0};
    int fd = open("/proc/sys/kernel/random/boot_id", O_RDONLY | O_CLOEXEC);
    if (fd >= 0) {
        ssize_t n = read(fd, boot_id, sizeof(boot_id) - 1);
        close(fd);
        if (n > 0) {
            boot_id[n] = 0;
            strip_nl(boot_id);
            char path[256];
            snprintf(path, sizeof(path), "/dev/ashmem%s", boot_id);
            int afd = open(path, O_RDWR | O_CLOEXEC);
            if (afd >= 0) {
                if (path_out && path_out_sz) snprintf(path_out, path_out_sz, "%s", path);
                logx("[phy] ashmem path=%s", path);
                logx("[phy] ashmem fd=%d", afd);
                return afd;
            }
        }
    }

    struct stat want;
    if (stat("/dev/ashmem", &want) != 0) return -1;
    DIR *d = opendir("/dev");
    if (!d) return -1;
    struct dirent *e;
    char path[320];
    int out = -1;
    while ((e = readdir(d)) != NULL) {
        if (strncmp(e->d_name, "ashmem", 6) != 0) continue;
        snprintf(path, sizeof(path), "/dev/%s", e->d_name);
        struct stat st;
        if (stat(path, &st) != 0) continue;
        if (!S_ISCHR(st.st_mode)) continue;
        if (st.st_ino != want.st_ino || st.st_dev != want.st_dev) continue;
        out = open(path, O_RDWR | O_CLOEXEC);
        if (out >= 0) {
            if (path_out && path_out_sz) snprintf(path_out, path_out_sz, "%s", path);
            logx("[phy] ashmem path=%s", path);
            logx("[phy] ashmem fd=%d", out);
            break;
        }
    }
    closedir(d);
    return out;
}
