/*
 * offsets_s10_g973usqu9ixe2.h
 *
 * Samsung Galaxy S10 SM-G973U (beyond1qlte), build G973USQU9IXE2
 * Kernel: Linux 4.14.190-25741239-abG973USQU9IXE2 #2 SMP PREEMPT Thu May 9 15:50:47 KST 2024
 * Toolchain: clang version 10.0.7 for Android NDK
 *
 * Symbols below were extracted from the matching vmlinux ELF for build
 * G973USQU9IXE2. They are recorded here so the port can be rebuilt and
 * audited without external binaries. Values are build-specific.
 */
#ifndef OFFSETS_S10_G973USQU9IXE2_H
#define OFFSETS_S10_G973USQU9IXE2_H

#define S10U_MODEL "SM-G973U"
#define S10U_BUILD "G973USQU9IXE2"
#define S10U_KERNEL_RELEASE "4.14.190-25741239-abG973USQU9IXE2"

/* link-time kernel VA base */
#define S10U_LINK_STEXT              UINT64_C(0xffffff8008080000)
#define S10U_LINK_TEXT               UINT64_C(0xffffff8008080000)

/* core symbols (nm/readelf -Ws vmlinux.elf) */
#define S10U_LINK_INIT_TASK          UINT64_C(0xffffff800aa29780)
#define S10U_LINK_INIT_CRED          UINT64_C(0xffffff800a2950d0)
#define S10U_LINK_INIT_MM            UINT64_C(0xffffff800aa5be00)
#define S10U_LINK_INIT_NSPROXY       UINT64_C(0xffffff800aa38cf8)
#define S10U_LINK_SWAPPER_PGD        UINT64_C(0xffffff800a29a000)
#define S10U_LINK_EMPTY_ZERO_PAGE    UINT64_C(0xffffff800a292000)
#define S10U_LINK_MEMSTART_ADDR      UINT64_C(0xffffff800a27e218)
#define S10U_LINK_KIMAGE_VOFFSET     UINT64_C(0xffffff800a27e228)
#define S10U_LINK_TASKLIST_LOCK      UINT64_C(0xffffff800aa05080)
#define S10U_LINK_SELINUX_ENFORCING  UINT64_C(0xffffff800ae53ce8)
#define S10U_LINK_SELINUX_STATE      UINT64_C(0xffffff800ae53cc8)
#define S10U_LINK_SECURITY_HOOK_HEADS UINT64_C(0xffffff800a27e850)

/* syscall/cred helpers */
#define S10U_LINK_COMMIT_CREDS       UINT64_C(0xffffff80080de6d4)
#define S10U_LINK_PREPARE_KERNEL_CRED UINT64_C(0xffffff80080dee5c)

/* fops/ashmem/configfs */
#define S10U_LINK_CONFIGFS_READ_FILE UINT64_C(0xffffff800833e7c4)
#define S10U_LINK_CONFIGFS_WRITE_BIN_FILE UINT64_C(0xffffff800833ecc4)
#define S10U_LINK_NOOP_LLSEEK        UINT64_C(0xffffff800828b474)
#define S10U_LINK_ASHMEM_IOCTL       UINT64_C(0xffffff80090c6684)
#define S10U_LINK_COMPAT_ASHMEM_IOCTL UINT64_C(0xffffff80090c6edc)
#define S10U_LINK_ASHMEM_MMAP        UINT64_C(0xffffff80090c6f34)
#define S10U_LINK_ASHMEM_OPEN        UINT64_C(0xffffff80090c70a4)
#define S10U_LINK_ASHMEM_FOPS        UINT64_C(0xffffff8009a4cb78)
#define S10U_LINK_ASHMEM_MISC        UINT64_C(0xffffff800ac3b038)
#define S10U_LINK_ANON_PIPE_BUF_OPS  UINT64_C(0xffffff8009821680)
#define S10U_LINK_MODPROBE_PATH      UINT64_C(0xffffff800aa393c0)
#define S10U_LINK_CORE_PATTERN       UINT64_C(0xffffff800aa66120)
#define S10U_LINK_ROOT_TASK_GROUP    UINT64_C(0xffffff800ad74e80)
#define S10U_LINK_VFS_READ           UINT64_C(0xffffff800828bad4)
#define S10U_LINK_COPY_PAGE_TO_ITER  UINT64_C(0xffffff8008561f7c)
#define S10U_LINK_RB_INSERT_COLOR    UINT64_C(0xffffff8009780864)

/* task_struct offsets derived from vmlinux disassembly (4.14.190 S10) */
#define TASK_STACK_OFF_S10U          UINT64_C(0x8)      /* sp_el0 current points here-ish; verify */
#define TASK_PID_OFF_S10U            UINT64_C(0x748)    /* FILL: verify on-device before write use */
#define TASK_TGID_OFF_S10U           UINT64_C(0x74c)    /* FILL: verify on-device before write use */
#define TASK_REAL_CRED_OFF_S10U      UINT64_C(0x850)    /* commit_creds reads [current+0x850] as old real_cred */
#define TASK_CRED_OFF_S10U           UINT64_C(0x858)    /* commit_creds compares [current+0x858] to real_cred */
#define TASK_COMM_OFF_S10U           UINT64_C(0x860)    /* __set_task_comm strlcpy destination */
#define TASK_MM_OFF_S10U             UINT64_C(0x5f8)    /* get_task_mm reads [task+0x5f8] */
#define TASK_TASKS_OFF_S10U          UINT64_C(0x5a8)    /* try_to_freeze_tasks reads [task+0x5a8] */
#define TASK_GROUP_LEADER_OFF_S10U   UINT64_C(0x6e8)    /* __task_pid_nr_ns reads [task+0x6e8] as group leader */
#define TASK_PID_LINKS_OFF_S10U      UINT64_C(0x720)    /* __task_pid_nr_ns / find_task_by_vpid use +0x720 */
#define TASK_PI_BLOCKED_ON_OFF_S10U  UINT64_C(0x948)    /* rt_mutex_adjust_pi / remove_waiter */
#define TASK_SIGNAL_OFF_S10U         UINT64_C(0x890)    /* do_exit / exit_signals / walk_process_tree */
#define TASK_SIGNAL_THREAD_HEAD_OFF_S10U UINT64_C(0x10)
#define TASK_THREAD_NODE_OFF_S10U    UINT64_C(0x768)    /* try_to_freeze_tasks: entry - 0x768 */
#define TASK_DEFEX_FLAG_OFF_S10U     UINT64_C(0x6a8)    /* task_defex_enforce: [task+0x6a8] */

/* cred layout */
#define CRED_UID_OFF_S10U            UINT64_C(0x4)
#define CRED_GID_OFF_S10U            UINT64_C(0x8)
#define CRED_SUID_OFF_S10U           UINT64_C(0xc)
#define CRED_SGID_OFF_S10U           UINT64_C(0x10)
#define CRED_EUID_OFF_S10U           UINT64_C(0x14)
#define CRED_EGID_OFF_S10U           UINT64_C(0x18)
#define CRED_FSUID_OFF_S10U          UINT64_C(0x1c)
#define CRED_FSGID_OFF_S10U          UINT64_C(0x20)
#define CRED_SECUREBITS_OFF_S10U     UINT64_C(0x24)
#define CRED_CAP_INHERITABLE_OFF_S10U UINT64_C(0x28)
#define CRED_CAP_PERMITTED_OFF_S10U  UINT64_C(0x30)
#define CRED_CAP_EFFECTIVE_OFF_S10U  UINT64_C(0x38)
#define CRED_CAP_BSET_OFF_S10U       UINT64_C(0x40)
#define CRED_CAP_AMBIENT_OFF_S10U    UINT64_C(0x48)

/* futex constants (4.14) */
#define FUTEX_WAIT              0
#define FUTEX_WAKE              1
#define FUTEX_REQUEUE           3
#define FUTEX_CMP_REQUEUE       4
#define FUTEX_LOCK_PI           6
#define FUTEX_UNLOCK_PI         7
#define FUTEX_WAIT_REQUEUE_PI   11
#define FUTEX_CMP_REQUEUE_PI    12
#define FUTEX_PRIVATE_FLAG      128

#endif /* OFFSETS_S10_G973USQU9IXE2_H */
