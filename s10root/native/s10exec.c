// s10exec.so — LD_PRELOAD exec router for root shells.
// DEFEX SafePlace kills uid-0 execs outside its path allowlist. Root shells
// load this library, which sends /data/* execs to the whitelisted
// /system/bin/e2fsck helper. The helper bind-mounts the target over that path
// in a private mount namespace and execs it. Other execs pass through.
#define _GNU_SOURCE
#include <dlfcn.h>
#include <errno.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

typedef int (*execve_fn)(const char *, char *const [], char *const []);
typedef int (*execv_fn)(const char *, char *const []);
typedef int (*execvp_fn)(const char *, char *const []);
typedef int (*execvpe_fn)(const char *, char *const [], char *const []);

static int is_data_path(const char *path) {
    return path && strncmp(path, "/data/", 6) == 0;
}

static execve_fn next_execve(void) {
    return (execve_fn)dlsym(RTLD_NEXT, "execve");
}

static int exec_slot(const char *path, char *const argv[], char *const envp[]) {
    execve_fn real_execve = next_execve();
    if (!real_execve) {
        errno = ENOSYS;
        return -1;
    }
    size_t argc = 0;
    if (argv) {
        while (argv[argc]) argc++;
    }
    char **nargv = calloc(argc + 3, sizeof(char *));
    if (!nargv) {
        errno = ENOMEM;
        return -1;
    }
    nargv[0] = (char *)"e2fsck";
    nargv[1] = (char *)"--s10exec";
    nargv[2] = (char *)path;
    for (size_t i = 1; i < argc; i++) nargv[i + 2] = argv[i];
    nargv[argc + 2] = NULL;
    int r = real_execve("/system/bin/e2fsck", nargv, envp);
    int saved = errno;
    free(nargv);
    errno = saved;
    return r;
}

int execve(const char *path, char *const argv[], char *const envp[]) {
    if (is_data_path(path)) return exec_slot(path, argv, envp);
    execve_fn real_execve = next_execve();
    if (!real_execve) {
        errno = ENOSYS;
        return -1;
    }
    return real_execve(path, argv, envp);
}

int execv(const char *path, char *const argv[]) {
    if (is_data_path(path)) return exec_slot(path, argv, environ);
    execv_fn real_execv = (execv_fn)dlsym(RTLD_NEXT, "execv");
    if (!real_execv) {
        errno = ENOSYS;
        return -1;
    }
    return real_execv(path, argv);
}

int execvp(const char *file, char *const argv[]) {
    if (is_data_path(file)) return exec_slot(file, argv, environ);
    execvp_fn real_execvp = (execvp_fn)dlsym(RTLD_NEXT, "execvp");
    if (!real_execvp) {
        errno = ENOSYS;
        return -1;
    }
    return real_execvp(file, argv);
}

int execvpe(const char *file, char *const argv[], char *const envp[]) {
    if (is_data_path(file)) return exec_slot(file, argv, envp);
    execvpe_fn real_execvpe = (execvpe_fn)dlsym(RTLD_NEXT, "execvpe");
    if (!real_execvpe) {
        errno = ENOSYS;
        return -1;
    }
    return real_execvpe(file, argv, envp);
}
