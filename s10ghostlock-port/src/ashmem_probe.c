#define _GNU_SOURCE
#include "util.h"
#include "koffsets.h"
#include <dirent.h>
#include <sys/stat.h>

static int try_open_path(const char *p) {
    int fd = open(p, O_RDWR | O_CLOEXEC);
    int e = errno;
    if (fd >= 0) {
        printf("open(%s)=fd %d\n", p, fd);
        return fd;
    }
    printf("open(%s)=-1 errno=%d (%s)\n", p, e, strerror(e));
    return -1;
}

int do_ashmem_open_probe(void) {
    /* Mirrors closed binary behavior: try /dev/ashmem, read name, try named
     * node, then scan /dev for same inode/dev ashmem node. */
    int fd = try_open_path("/dev/ashmem");
    if (fd >= 0) {
        char name[256] = {0};
        ssize_t n = read(fd, name, sizeof(name) - 1);
        printf("read_name=%zd name='%s'\n", n, name);
        struct stat st;
        if (fstat(fd, &st) == 0) {
            printf("ashmem_ino=%lu dev=%lu rdev=%lu\n", (unsigned long)st.st_ino,
                   (unsigned long)st.st_dev, (unsigned long)st.st_rdev);
            DIR *d = opendir("/dev");
            struct dirent *e;
            char path[320] = {0};
            if (d) {
                while ((e = readdir(d)) != NULL) {
                    if (strncmp(e->d_name, "ashmem", 6) != 0 || e->d_name[6] == 0) continue;
                    char p[320];
                    snprintf(p, sizeof(p), "/dev/%s", e->d_name);
                    struct stat st2;
                    if (stat(p, &st2) == 0 && st2.st_ino == st.st_ino && st2.st_dev == st.st_dev) {
                        snprintf(path, sizeof(path), "%s", p);
                        break;
                    }
                }
                closedir(d);
            }
            if (path[0]) {
                printf("matched_path=%s\n", path);
                int fd2 = try_open_path(path);
                if (fd2 >= 0) close(fd2);
            }
        }
        close(fd);
        return 0;
    }

    DIR *d = opendir("/dev");
    struct dirent *e;
    int ok = -1;
    if (d) {
        while ((e = readdir(d)) != NULL) {
            if (strncmp(e->d_name, "ashmem", 6) != 0) continue;
            char p[320];
            snprintf(p, sizeof(p), "/dev/%s", e->d_name);
            int x = try_open_path(p);
            if (x >= 0) { close(x); ok = 0; }
        }
        closedir(d);
    }
    return ok;
}
