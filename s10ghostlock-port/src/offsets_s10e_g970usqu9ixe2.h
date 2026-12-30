/*
 * offsets_s10e_g970usqu9ixe2.h
 *
 * Samsung Galaxy S10e SM-G970U (beyond0qlte), build G970USQU9IXE2
 * Kernel: Linux 4.14.190-25741239-abG970USQU9IXE2 #2 SMP PREEMPT Thu May 9 13:35:55 KST 2024
 * Toolchain: Android clang version 10.0.7
 *
 * Symbols below were extracted from the matching vmlinux ELF for build
 * G970USQU9IXE2. The kernel Image was taken from the stock boot.img in
 * AP_G970USQU9IXE2_G970USQU9IXE2_MQB80347608_REV00_user_low_ship_MULTI_CERT_meta_OS12.
 * Values are build-specific.
 */
#ifndef OFFSETS_S10E_G970USQU9IXE2_H
#define OFFSETS_S10E_G970USQU9IXE2_H

#define S10E_MODEL "SM-G970U"
#define S10E_BUILD "G970USQU9IXE2"
#define S10E_KERNEL_RELEASE "4.14.190-25741239-abG970USQU9IXE2"

/* link-time kernel VA base */
#define S10E_LINK_STEXT              UINT64_C(0xffffff8008080000)
#define S10E_LINK_TEXT               UINT64_C(0xffffff8008080000)

/* core symbols (nm vmlinux.elf) */
#define S10E_LINK_INIT_TASK          UINT64_C(0xffffff800aa29780)
#define S10E_LINK_INIT_CRED          UINT64_C(0xffffff800a28f0d0)
#define S10E_LINK_INIT_MM            UINT64_C(0xffffff800aa5be00)
#define S10E_LINK_INIT_NSPROXY       UINT64_C(0xffffff800aa38cf8)
#define S10E_LINK_SWAPPER_PGD        UINT64_C(0xffffff800a294000)
#define S10E_LINK_EMPTY_ZERO_PAGE    UINT64_C(0xffffff800a28c000)
#define S10E_LINK_MEMSTART_ADDR      UINT64_C(0xffffff800a277e70)
#define S10E_LINK_KIMAGE_VOFFSET     UINT64_C(0xffffff800a277e80)
#define S10E_LINK_TASKLIST_LOCK      UINT64_C(0xffffff800aa05080)
#define S10E_LINK_SELINUX_ENFORCING  UINT64_C(0xffffff800ae48ce8)
#define S10E_LINK_SELINUX_STATE      UINT64_C(0xffffff800ae48cc8)
#define S10E_LINK_SECURITY_HOOK_HEADS UINT64_C(0xffffff800a2784a8)

/* syscall/cred helpers */
#define S10E_LINK_COMMIT_CREDS       UINT64_C(0xffffff80080de6d4)
#define S10E_LINK_PREPARE_KERNEL_CRED UINT64_C(0xffffff80080dee5c)

/* fops/ashmem/configfs */
#define S10E_LINK_CONFIGFS_READ_FILE UINT64_C(0xffffff800833e7c4)
#define S10E_LINK_CONFIGFS_WRITE_BIN_FILE UINT64_C(0xffffff800833ecc4)
#define S10E_LINK_NOOP_LLSEEK        UINT64_C(0xffffff800828b474)
#define S10E_LINK_ASHMEM_IOCTL       UINT64_C(0xffffff80090c436c)
#define S10E_LINK_COMPAT_ASHMEM_IOCTL UINT64_C(0xffffff80090c4bc4)
#define S10E_LINK_ASHMEM_MMAP        UINT64_C(0xffffff80090c4c1c)
#define S10E_LINK_ASHMEM_OPEN        UINT64_C(0xffffff80090c4d8c)
#define S10E_LINK_ASHMEM_FOPS        UINT64_C(0xffffff8009a4ca60)
#define S10E_LINK_ASHMEM_MISC        UINT64_C(0xffffff800ac31750)
#define S10E_LINK_ANON_PIPE_BUF_OPS  UINT64_C(0xffffff8009821600)
#define S10E_LINK_MODPROBE_PATH      UINT64_C(0xffffff800aa393c0)
#define S10E_LINK_CORE_PATTERN       UINT64_C(0xffffff800aa66120)
#define S10E_LINK_ROOT_TASK_GROUP    UINT64_C(0xffffff800ad69e80)

/* perf/tracefs symbols (windows are derived in target.c) */
#define S10E_LINK_VFS_READ           UINT64_C(0xffffff800828bad4)
#define S10E_LINK_COPY_PAGE_TO_ITER  UINT64_C(0xffffff8008561f7c)
#define S10E_LINK_RB_INSERT_COLOR    UINT64_C(0xffffff80097666e4)

/*
 * task_struct offsets verified from S10e vmlinux disassembly.
 * The core task/cred/signal layout matches the S10 build: the two kernel
 * configs differ only in device drivers (panel, sensors, motor, camera).
 */
#define TASK_REAL_CRED_OFF_S10E      UINT64_C(0x850)  /* commit_creds: [current+0x850] */
#define TASK_CRED_OFF_S10E           UINT64_C(0x858)  /* commit_creds: [current+0x858] */
#define TASK_COMM_OFF_S10E           UINT64_C(0x860)  /* __set_task_comm strlcpy destination */
#define TASK_MM_OFF_S10E             UINT64_C(0x5f8)  /* get_task_mm: [task+0x5f8] */
#define TASK_TASKS_OFF_S10E          UINT64_C(0x5a8)  /* try_to_freeze_tasks: [task+0x5a8] */
#define TASK_GROUP_LEADER_OFF_S10E   UINT64_C(0x6e8)  /* __task_pid_nr_ns: [task+0x6e8] */
#define TASK_PID_LINKS_OFF_S10E      UINT64_C(0x720)  /* __task_pid_nr_ns / find_task_by_vpid */
#define TASK_PI_BLOCKED_ON_OFF_S10E  UINT64_C(0x948)  /* rt_mutex_adjust_pi / remove_waiter */
#define TASK_SIGNAL_OFF_S10E         UINT64_C(0x890)  /* do_exit / exit_signals / walk_process_tree */
#define TASK_SIGNAL_THREAD_HEAD_OFF_S10E UINT64_C(0x10)
#define TASK_THREAD_NODE_OFF_S10E    UINT64_C(0x768)  /* try_to_freeze_tasks: entry - 0x768 */
#define TASK_DEFEX_FLAG_OFF_S10E     UINT64_C(0x6a8)  /* task_defex_enforce: [task+0x6a8] */

/* cred layout */
#define CRED_UID_OFF_S10E        UINT64_C(0x4)
#define CRED_GID_OFF_S10E        UINT64_C(0x8)
#define CRED_SUID_OFF_S10E       UINT64_C(0xc)
#define CRED_SGID_OFF_S10E       UINT64_C(0x10)
#define CRED_EUID_OFF_S10E       UINT64_C(0x14)
#define CRED_EGID_OFF_S10E       UINT64_C(0x18)
#define CRED_FSUID_OFF_S10E      UINT64_C(0x1c)
#define CRED_FSGID_OFF_S10E      UINT64_C(0x20)
#define CRED_SECUREBITS_OFF_S10E UINT64_C(0x24)
#define CRED_CAP_INHERITABLE_OFF_S10E UINT64_C(0x28)
#define CRED_CAP_PERMITTED_OFF_S10E   UINT64_C(0x30)
#define CRED_CAP_EFFECTIVE_OFF_S10E   UINT64_C(0x38)
#define CRED_CAP_BSET_OFF_S10E        UINT64_C(0x40)
#define CRED_CAP_AMBIENT_OFF_S10E     UINT64_C(0x48)

#endif /* OFFSETS_S10E_G970USQU9IXE2_H */
