#ifndef S10_TARGET_H
#define S10_TARGET_H

#include <stdint.h>

#define S10_DIRECT_BASE UINT64_C(0xffffffc000000000)

/*
 * Per-build kernel data for the Samsung 4.14.190 targets.
 * link_* values are link-time kernel VAs from the matching vmlinux.
 * win_* values are perf IP windows relative to link_text_base.
 */
typedef struct {
    const char *model;
    const char *build;
    const char *kernel_release;

    uint64_t link_text_base;
    uint64_t link_init_task;
    uint64_t link_init_cred;
    uint64_t link_init_mm;
    uint64_t link_init_nsproxy;
    uint64_t link_swapper_pg_dir;
    uint64_t link_empty_zero_page;
    uint64_t link_memstart_addr;
    uint64_t link_kimage_voffset;
    uint64_t link_tasklist_lock;
    uint64_t link_selinux_enforcing;
    uint64_t link_selinux_state;
    uint64_t link_security_hook_heads;
    uint64_t link_commit_creds;
    uint64_t link_prepare_kernel_cred;
    uint64_t link_configfs_read_file;
    uint64_t link_configfs_write_bin_file;
    uint64_t link_noop_llseek;
    uint64_t link_ashmem_ioctl;
    uint64_t link_ashmem_compat_ioctl;
    uint64_t link_ashmem_mmap;
    uint64_t link_ashmem_open;
    uint64_t link_ashmem_fops;
    uint64_t link_ashmem_misc;
    uint64_t link_anon_pipe_buf_ops;
    uint64_t link_modprobe_path;
    uint64_t link_core_pattern;
    uint64_t link_root_task_group;

    uint64_t win_file_w1_lo;
    uint64_t win_file_w1_hi;
    uint64_t win_file_w2_lo;
    uint64_t win_file_w2_hi;
    uint64_t win_page_w1_lo;
    uint64_t win_page_w1_hi;
    uint64_t win_page_rb_lo;
    uint64_t win_page_rb_hi;
} s10_target_t;

extern const s10_target_t *g_s10_target;

const s10_target_t *s10_target_for_release(const char *release);
const s10_target_t *s10_default_target(void);

/* Read /proc/version, pick the matching target, and store it in g_s10_target. */
const s10_target_t *s10_select_target(void);

#endif
