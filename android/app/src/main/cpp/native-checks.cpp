#include <jni.h>
#include <fcntl.h>
#include <unistd.h>
#include <dlfcn.h>
#include <link.h>
#include <dirent.h>
#include <signal.h>
#include <setjmp.h>
#include <pthread.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/utsname.h>
#include <sys/prctl.h>
#include <sys/system_properties.h>
#include <limits.h>
#include <stdlib.h>
#include <cerrno>
#include <cstdint>
#include <cstring>
#include <string>
#include <sstream>
#include <vector>
#include <unordered_set>
#include <algorithm>
#include <ctime>
#include <cctype>

#ifndef O_PATH
#define O_PATH 010000000
#endif
#ifndef AT_SYMLINK_NOFOLLOW
#define AT_SYMLINK_NOFOLLOW 0x100
#endif
#ifndef STATX_BASIC_STATS
#define STATX_BASIC_STATS 0x07ffU
#endif
#ifndef __NR_faccessat2
#if defined(__aarch64__)
#define __NR_faccessat2 439
#elif defined(__arm__)
#define __NR_faccessat2 439
#endif
#endif
#ifndef __NR_statx
#if defined(__aarch64__)
#define __NR_statx 291
#elif defined(__arm__)
#define __NR_statx 397
#endif
#endif

namespace {

inline long raw_syscall6(long num, long a0, long a1, long a2, long a3, long a4, long a5) {
#if defined(__aarch64__)
    register long x8 __asm__("x8") = num;
    register long x0 __asm__("x0") = a0;
    register long x1 __asm__("x1") = a1;
    register long x2 __asm__("x2") = a2;
    register long x3 __asm__("x3") = a3;
    register long x4 __asm__("x4") = a4;
    register long x5 __asm__("x5") = a5;
    __asm__ volatile(
        "svc #0\n"
        : "+r"(x0)
        : "r"(x8), "r"(x1), "r"(x2), "r"(x3), "r"(x4), "r"(x5)
        : "memory", "cc"
    );
    return x0;
#else
    long r = syscall(num, a0, a1, a2, a3, a4, a5);
    return r == -1 ? -errno : r;
#endif
}

inline long raw_syscall4(long num, long a0, long a1, long a2, long a3) {
    return raw_syscall6(num, a0, a1, a2, a3, 0, 0);
}

// Some Android seccomp policies (e.g. HyperOS / MIUI on Android 15) kill the app
// with SIGSYS when it invokes newer syscalls such as faccessat2 (439) or statx.
// Guard those probes with a thread-local sigsetjmp/siglongjmp and treat a blocked
// syscall as ENOSYS so the remaining checks still run normally.
thread_local sigjmp_buf* g_sigsys_jmp = nullptr;

void sigsys_probe_handler(int sig, siginfo_t* info, void* uctx) {
    (void)info;
    (void)uctx;
    sigjmp_buf* jb = g_sigsys_jmp;
    if (jb != nullptr) {
        siglongjmp(*jb, 1);
    }
    // No active probe guard: restore the default action and re-raise.
    struct sigaction dfl{};
    dfl.sa_handler = SIG_DFL;
    sigemptyset(&dfl.sa_mask);
    sigaction(sig, &dfl, nullptr);
    raise(sig);
}

void install_sigsys_probe_handler() {
    struct sigaction sa{};
    sa.sa_sigaction = sigsys_probe_handler;
    sigemptyset(&sa.sa_mask);
    sa.sa_flags = SA_SIGINFO | SA_NODEFER;
    sigaction(SIGSYS, &sa, nullptr);
}

inline void ensure_sigsys_probe_handler() {
    static pthread_once_t once = PTHREAD_ONCE_INIT;
    pthread_once(&once, install_sigsys_probe_handler);
}

inline long guarded_raw_syscall6(long num, long a0, long a1, long a2, long a3, long a4, long a5) {
    ensure_sigsys_probe_handler();
    sigjmp_buf jb;
    sigjmp_buf* prev = g_sigsys_jmp;
    g_sigsys_jmp = &jb;
    if (sigsetjmp(jb, 1) != 0) {
        g_sigsys_jmp = prev;
        return -ENOSYS;
    }
    long r = raw_syscall6(num, a0, a1, a2, a3, a4, a5);
    g_sigsys_jmp = prev;
    return r;
}

inline long guarded_raw_syscall4(long num, long a0, long a1, long a2, long a3) {
    return guarded_raw_syscall6(num, a0, a1, a2, a3, 0, 0);
}

inline long raw_faccessat_ret(const char* path, int mode) {
    return raw_syscall4(__NR_faccessat, AT_FDCWD, reinterpret_cast<long>(path), mode, 0);
}

inline long raw_faccessat2_ret(const char* path, int mode, int flags) {
#ifdef __NR_faccessat2
    return guarded_raw_syscall4(__NR_faccessat2, AT_FDCWD, reinterpret_cast<long>(path), mode, flags);
#else
    (void)path; (void)mode; (void)flags;
    return -ENOSYS;
#endif
}

inline long raw_statx_ret(const char* path) {
#ifdef __NR_statx
    alignas(8) unsigned char buf[256] = {0};
    return guarded_raw_syscall6(__NR_statx, AT_FDCWD, reinterpret_cast<long>(path), AT_SYMLINK_NOFOLLOW, STATX_BASIC_STATS, reinterpret_cast<long>(buf), 0);
#else
    (void)path;
    return -ENOSYS;
#endif
}

inline long raw_uname_ret(struct utsname* u) {
#ifdef __NR_uname
    return raw_syscall4(__NR_uname, reinterpret_cast<long>(u), 0, 0, 0);
#else
    (void)u;
    return -ENOSYS;
#endif
}

inline long raw_newfstatat_ret(const char* path) {
    struct stat st{};
#ifdef __NR_newfstatat
    return raw_syscall4(__NR_newfstatat, AT_FDCWD, reinterpret_cast<long>(path), reinterpret_cast<long>(&st), AT_SYMLINK_NOFOLLOW);
#else
    (void)path; (void)st;
    return -ENOSYS;
#endif
}

inline long raw_readlinkat_ret(const char* path, char* buf, size_t sz) {
#ifdef __NR_readlinkat
    return raw_syscall4(__NR_readlinkat, AT_FDCWD, reinterpret_cast<long>(path), reinterpret_cast<long>(buf), static_cast<long>(sz));
#else
    (void)path; (void)buf; (void)sz;
    return -ENOSYS;
#endif
}

inline int64_t now_ns() {
    struct timespec ts{};
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return static_cast<int64_t>(ts.tv_sec) * 1000000000LL + ts.tv_nsec;
}

inline long raw_openat_ret(const char* path, int flags) {
    return raw_syscall4(__NR_openat, AT_FDCWD, reinterpret_cast<long>(path), flags, 0);
}

inline int raw_openat(const char* path, int flags) {
    return static_cast<int>(raw_openat_ret(path, flags));
}

inline ssize_t raw_read(int fd, void* buf, size_t count) {
    return static_cast<ssize_t>(raw_syscall4(__NR_read, fd, reinterpret_cast<long>(buf), static_cast<long>(count), 0));
}

inline int raw_close(int fd) {
    return static_cast<int>(raw_syscall4(__NR_close, fd, 0, 0, 0));
}

std::string read_file_raw(const char* path, size_t max_bytes = 512 * 1024) {
    int fd = raw_openat(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) return "";
    std::string out;
    out.reserve(4096);
    char buf[4096];
    while (out.size() < max_bytes) {
        ssize_t n = raw_read(fd, buf, sizeof(buf));
        if (n <= 0) break;
        out.append(buf, static_cast<size_t>(n));
    }
    raw_close(fd);
    return out;
}

std::string to_lower(std::string s) {
    std::transform(s.begin(), s.end(), s.begin(), [](unsigned char c) {
        return static_cast<char>(std::tolower(c));
    });
    return s;
}

std::string get_prop(const char* name) {
    char val[PROP_VALUE_MAX] = {0};
    int len = __system_property_get(name, val);
    return len > 0 ? std::string(val, static_cast<size_t>(len)) : "";
}

std::string trim(const std::string& s) {
    // Strip embedded NUL bytes (e.g. /proc/self/attr/current) so NewStringUTF(c_str()) never truncates key=value output
    std::string cleaned;
    cleaned.reserve(s.size());
    for (char c : s) {
        if (c != '\0') cleaned.push_back(c);
    }
    size_t a = cleaned.find_first_not_of(" \t\r\n");
    if (a == std::string::npos) return "";
    size_t b = cleaned.find_last_not_of(" \t\r\n");
    return cleaned.substr(a, b - a + 1);
}

void push_unique(std::vector<std::string>& v, const std::string& s) {
    if (std::find(v.begin(), v.end(), s) == v.end()) v.push_back(s);
}

bool starts_with_str(const std::string& s, const char* prefix) {
    size_t n = std::strlen(prefix);
    return s.size() >= n && s.compare(0, n, prefix) == 0;
}

// Only real read-only system/APEX paths are eligible for OEM COW calibration.
// A substring check is not enough: /data/local/tmp/system/libui.so would match.
bool is_trusted_system_lib_path(const std::string& path) {
    if (path.empty() || path[0] != '/') return false;
    if (path.find(" (deleted)") != std::string::npos) return false;
    const char* prefixes[] = {
        "/system/", "/system_ext/", "/product/", "/vendor/", "/apex/"
    };
    for (const char* p : prefixes) {
        if (starts_with_str(path, p)) return true;
    }
    return false;
}

std::string mapping_basename(std::string path) {
    const std::string deleted = " (deleted)";
    if (path.size() > deleted.size() &&
        path.compare(path.size() - deleted.size(), deleted.size(), deleted) == 0) {
        path.resize(path.size() - deleted.size());
    }
    size_t slash = path.rfind('/');
    return slash == std::string::npos ? path : path.substr(slash + 1);
}

bool is_protected_lib_basename(const std::string& name) {
    static const char* protected_libs[] = {
        "libc.so", "libbinder.so", "libandroid_runtime.so", "libkeystore2.so",
        "libkeystore2", "liblog.so", "libart.so", "linker64", "libnativehelper.so",
        "libdl.so", "app_process64", "libutils.so", "libui.so", "libgui.so",
        "server_configurable_flags.so", "libhidlbase.so", "libsqlite.so"
    };
    for (const char* p : protected_libs) {
        if (name == p) return true;
    }
    return false;
}

// The mapped file must still be a regular file on the same filesystem as its
// parent directory. This rejects a bind-mounted /system/lib64/libui.so that is
// actually a crafted file on /data or tmpfs.
bool path_file_integrity_ok(const std::string& path) {
    if (!is_trusted_system_lib_path(path)) return false;
    // Resolve legitimate symlinks (e.g. /system/lib64/libX.so -> /apex/.../libX.so)
    // before checking that the real file and its real parent live on the same mount.
    // A bind-mounted replacement from /data/tmpfs still resolves to the same path
    // but fails the parent st_dev check.
    char resolved_buf[PATH_MAX];
    if (realpath(path.c_str(), resolved_buf) == nullptr) return false;
    std::string resolved(resolved_buf);
    if (!is_trusted_system_lib_path(resolved)) return false;
    struct stat sf{}, sd{};
    if (stat(resolved.c_str(), &sf) != 0) return false;
    if (!S_ISREG(sf.st_mode)) return false;
    size_t slash = resolved.rfind('/');
    if (slash == std::string::npos || slash == 0) return false;
    std::string dir = resolved.substr(0, slash);
    if (stat(dir.c_str(), &sd) != 0) return false;
    return sf.st_dev == sd.st_dev;
}

struct SmapsMapHeader {
    std::string addr;
    std::string perms;
    std::string offset;
    std::string dev;
    std::string inode;
    std::string path;
};

bool parse_smaps_map_header(const std::string& line, SmapsMapHeader& out) {
    std::istringstream ls(line);
    if (!(ls >> out.addr >> out.perms >> out.offset >> out.dev >> out.inode)) return false;
    if (out.addr.find('-') == std::string::npos) return false;
    if (out.perms.size() < 3) return false;
    std::string rest;
    std::getline(ls, rest);
    out.path = trim(rest);
    return true;
}

bool is_exec_perms(const std::string& perms) {
    return perms.size() >= 3 && perms[2] == 'x';
}

// Check ARM64 prologue instructions for inline trampolines (Dobby / ShadowHook / And64InlineHook)
std::vector<std::string> check_libc_prologues() {
    std::vector<std::string> hooked;
#if defined(__aarch64__)
    const char* syms[] = {
        "access", "faccessat", "faccessat2", "fstatat", "stat", "statx",
        "open", "openat", "readlinkat", "dlopen", "android_dlopen_ext",
        "uname", "getpid", "prctl", "ptrace", "mmap", "mprotect",
        "__system_property_get", "__system_property_read_callback"
    };
    for (const char* name : syms) {
        void* addr = dlsym(RTLD_DEFAULT, name);
        if (!addr) continue;
        const uint32_t* insns = reinterpret_cast<const uint32_t*>(addr);
        uint32_t i0 = insns[0];
        uint32_t i1 = insns[1];
        uint32_t i2 = insns[2];
        // Unconditional immediate branch B (0x14xxxxxx..0x17xxxxxx) at function entry
        bool is_b = (i0 & 0xFC000000u) == 0x14000000u;
        // LDR x16/x17, #8 (0x58000050/51) followed by BR x16/x17 (0xD61F0200/0220)
        bool is_abs_br = ((i0 == 0x58000050u && i1 == 0xD61F0200u) ||
                          (i0 == 0x58000051u && i1 == 0xD61F0220u));
        // BR x16/x17 directly or ADRP + ADD + BR stub on first three instructions
        bool is_direct_br = (i0 == 0xD61F0200u || i0 == 0xD61F0220u);
        bool is_adrp_br = ((i0 & 0x9F000000u) == 0x90000000u) &&
                          ((i1 & 0xFFC00000u) == 0x91000000u) &&
                          (i2 == 0xD61F0200u || i2 == 0xD61F0220u);
        if (is_b || is_abs_br || is_direct_br || is_adrp_br) {
            hooked.emplace_back(name);
        }
    }
#endif
    return hooked;
}

std::string scan_maps_raw() {
    std::string maps = read_file_raw("/proc/self/maps", 1536 * 1024);
    if (maps.empty()) return "unreadable";
    std::istringstream iss(maps);
    std::string line;
    int rwx_anon = 0;
    int anon_rx = 0;
    int deleted_so_exec = 0;
    int memfd_exec = 0;
    std::vector<std::string> hits;
    const char* bad_tokens[] = {
        "zygisk", "zygisknext", "zygisk_next", "zygisksu", "rezygisk", "brezygisk", "csoloader", "riru",
        "lsposed", "edxp", "xposed", "lsplant", "jingmatrix", "zygisk_vector",
        "magisk", "frida", "linjector", "gadget", "substrate",
        "dobby", "shadowhook", "bytehook", "yahfa",
        "finasu", "uksu", "yukisu", "yukizygisk", "nyazygisk", "kazesu",
        "originsu", "resukisu", "bakasu", "sukisu", "wildksu", "folkpatch",
        "folkzygisk", "me.yuki.aster", "brene", "susdock", "susfs",
        "oh_my_keymint", "ohmykeymint", "trickystore", "tricky_store",
        "alwaysstrong", "always_strong", "playintegrityfix", "shamiko",
        "nohello", "treatwheel", "hma_oss"
    };

    while (std::getline(iss, line)) {
        std::string low = to_lower(line);
        bool is_exec = (line.find(" rwxp ") != std::string::npos) ||
                       (line.find(" r-xp ") != std::string::npos) ||
                       (line.find(" --xp ") != std::string::npos);

        if (line.find(" rwxp ") != std::string::npos) {
            if (line.find('/') == std::string::npos && line.find("[anon:dalvik") == std::string::npos) {
                rwx_anon++;
            }
        }
        if (is_exec && low.find(".so (deleted)") != std::string::npos) {
            deleted_so_exec++;
        }
        if (is_exec && low.find("memfd:") != std::string::npos && low.find("jit") == std::string::npos) {
            memfd_exec++;
        } else if (is_exec && line.find(" r-xp ") != std::string::npos) {
            // Count unnamed anonymous executable mappings (potential unmapped/hidden loader trampoline)
            bool has_known_backing = (line.find('/') != std::string::npos) ||
                                     (low.find("[vdso]") != std::string::npos) ||
                                     (low.find("[vsyscall]") != std::string::npos) ||
                                     (low.find("[vectors]") != std::string::npos) ||
                                     (low.find("[anon:dalvik") != std::string::npos) ||
                                     (low.find("jit") != std::string::npos);
            if (!has_known_backing) anon_rx++;
        }
        for (const char* tok : bad_tokens) {
            if (low.find(tok) != std::string::npos) {
                push_unique(hits, tok);
            }
        }
    }

    std::ostringstream res;
    res << "rwx_anon=" << rwx_anon
        << ";anon_rx=" << anon_rx
        << ";deleted_so=" << deleted_so_exec
        << ";memfd_exec=" << memfd_exec
        << ";hits=";
    for (size_t i = 0; i < hits.size(); ++i) {
        if (i > 0) res << ",";
        res << hits[i];
    }
    return res.str();
}

std::string scan_mounts_raw() {
    std::string data = read_file_raw("/proc/self/mountinfo", 1024 * 1024);
    bool is_mountinfo = !data.empty();
    if (data.empty()) data = read_file_raw("/proc/self/mounts", 1024 * 1024);
    if (data.empty()) return "unreadable";

    std::istringstream iss(data);
    std::string line;
    int suspicious = 0;
    int overlay_sys = 0;
    int orphan_parents = 0;
    int dup_sys = 0;
    std::unordered_set<int> mount_ids;
    std::vector<int> parent_ids;
    std::unordered_set<std::string> seen_sys_targets;
    std::vector<std::string> hits;

    const char* bad_tokens[] = {
        "magisk", "kernelsu", "uksu", "yukisu", "kazesu", "originsu",
        "resukisu", "bakasu", "sukisu", "wildksu", "finasu", "folkpatch",
        "ksud", "ksu_driver", "ksu_fdwrapper", "ksu_file", "susfs4ksu",
        "/data/adb/ksu", "apatch", "susfs", "brene", "susdock", "zygisk", "zygisknext",
        "zygisksu", "rezygisk", "brezygisk", "yukizygisk", "nyazygisk", "folkzygisk",
        "worker", "debug_ramdisk", "shamiko", "nohello", "treatwheel", "modules",
        "oh_my_keymint", "trickystore", "tricky_store", "alwaysstrong", "playintegrityfix"
    };
    const char* sys_paths[] = {" /system ", " /vendor ", " /product ", " /system_ext ", " /apex/"};

    int mount_lines = 0;
    while (std::getline(iss, line)) {
        if (line.empty()) continue;
        mount_lines++;
        std::string low = to_lower(line);

        if (is_mountinfo) {
            std::istringstream ls(line);
            int mid = -1, pid = -1;
            std::string dev, root, mp;
            if (ls >> mid >> pid >> dev >> root >> mp) {
                mount_ids.insert(mid);
                if (mp != "/" && pid > 0) {
                    parent_ids.push_back(pid);
                }
                if (mp == "/system" || mp == "/vendor" || mp == "/product" || mp == "/system_ext") {
                    if (!seen_sys_targets.insert(mp).second) {
                        dup_sys++;
                    }
                }
            }
        }

        bool over_sys = false;
        for (const char* sp : sys_paths) {
            if (low.find(sp) != std::string::npos) {
                over_sys = true;
                break;
            }
        }
        if (over_sys && (low.find(" overlay ") != std::string::npos || low.find(" - overlay ") != std::string::npos)) {
            overlay_sys++;
        }
        for (const char* tok : bad_tokens) {
            if (std::strcmp(tok, "modules") == 0) {
                if (low.find("/adb/modules") != std::string::npos) {
                    suspicious++;
                    push_unique(hits, "adb/modules");
                }
                continue;
            }
            if (low.find(tok) != std::string::npos) {
                if (std::strcmp(tok, "worker") == 0 && !over_sys) continue;
                suspicious++;
                push_unique(hits, tok);
            }
        }
    }

    // Dangling parent_id check — catches SUSFS mountinfo line-filtering gaps!
    if (is_mountinfo && !mount_ids.empty()) {
        for (int pid : parent_ids) {
            if (mount_ids.find(pid) == mount_ids.end()) {
                orphan_parents++;
            }
        }
    }

    // Verify st_dev consistency inside /system/etc and /system/bin
    int dev_mismatch = 0;
    struct stat s_etc{}, s_hosts{}, s_bin{}, s_sh{};
    if (stat("/system/etc", &s_etc) == 0 && stat("/system/etc/hosts", &s_hosts) == 0 && s_etc.st_dev != s_hosts.st_dev) {
        dev_mismatch++;
        push_unique(hits, "dev:hosts");
    }
    if (stat("/system/bin", &s_bin) == 0 && stat("/system/bin/sh", &s_sh) == 0 && s_bin.st_dev != s_sh.st_dev) {
        dev_mismatch++;
        push_unique(hits, "dev:sh");
    }

    std::ostringstream res;
    res << "suspicious=" << suspicious
        << ";overlay_sys=" << overlay_sys
        << ";orphan_parents=" << orphan_parents
        << ";dup_sys=" << dup_sys
        << ";dev_mismatch=" << dev_mismatch
        << ";mount_lines=" << mount_lines
        << ";hits=";
    for (size_t i = 0; i < hits.size(); ++i) {
        if (i > 0) res << ",";
        res << hits[i];
    }
    return res.str();
}

} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_arundharamods_detector_checks_NativeBridge_probeDirectSyscalls(JNIEnv* env, jobject) {
    const char* paths[] = {
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/system/sbin/su",
        "/debug_ramdisk/su",
        "/data/adb",
        "/data/adb/magisk",
        "/data/adb/ksu",
        "/data/adb/ap",
        "/data/adb/modules",
        "/data/adb/susfs4ksu",
        "/data/adb/brene",
        "/data/adb/omk",
        "/data/adb/rezygisk",
        "/data/adb/zygisksu",
        "/data/adb/shamiko",
        "/data/adb/tricky_store",
        "/system/addon.d"
    };

    int mismatch = 0;
    int errno_mismatch = 0;
    int raw_found = 0;
    std::ostringstream found;
    std::ostringstream mm;
    std::ostringstream emm;

    for (const char* p : paths) {
        long r_fac = raw_faccessat_ret(p, F_OK);
        long r_stat = raw_newfstatat_ret(p);
        long r_open = raw_openat_ret(p, O_PATH | O_CLOEXEC);
        if (r_open >= 0) raw_close(static_cast<int>(r_open));

        errno = 0;
        int libc_r = access(p, F_OK);
        int libc_err = (libc_r == 0) ? 0 : errno;

        auto norm_err = [](long ret) -> int { return ret >= 0 ? 0 : static_cast<int>(-ret); };
        int e_fac = norm_err(r_fac);
        int e_stat = (r_stat == -ENOSYS) ? e_fac : norm_err(r_stat);
        int e_open = norm_err(r_open);

        bool is_adb_path = std::strncmp(p, "/data/adb", 9) == 0;
        if (!is_adb_path && (e_fac == 0 || e_stat == 0 || e_open == 0)) {
            raw_found++;
            if (found.tellp() > 0) found << ",";
            found << p;
        } else if (is_adb_path && std::strcmp(p, "/data/adb") != 0 && (e_fac == 0 || e_stat == 0 || e_open == 0)) {
            raw_found++;
            if (found.tellp() > 0) found << ",";
            found << p;
        }

        auto exists_code = [](int e) -> bool { return e == 0 || e == EACCES; };
        bool exist_diff = (exists_code(e_fac) != exists_code(libc_err)) ||
                          (exists_code(e_fac) != exists_code(e_stat)) ||
                          (exists_code(e_fac) != exists_code(e_open));
        if (exist_diff) {
            mismatch++;
            if (mm.tellp() > 0) mm << ",";
            mm << p;
        } else if (e_fac != libc_err || e_fac != e_stat || e_fac != e_open) {
            // Only flag true EACCES/0 vs ENOENT contradictions (selective tracepoint/SUSFS hooks)
            auto is_acc_vs_noent = [](int a, int b) {
                return ((a == EACCES || a == 0) && b == ENOENT) || (a == ENOENT && (b == EACCES || b == 0));
            };
            if (is_acc_vs_noent(e_fac, libc_err) || is_acc_vs_noent(e_fac, e_stat) || is_acc_vs_noent(e_fac, e_open)) {
                errno_mismatch++;
                if (emm.tellp() > 0) emm << ",";
                emm << p << "(" << e_fac << "/" << e_stat << "/" << e_open << ")";
            }
        }
    }

    auto hooked_syms = check_libc_prologues();
    std::ostringstream hs;
    for (size_t i = 0; i < hooked_syms.size(); ++i) {
        if (i > 0) hs << ",";
        hs << hooked_syms[i];
    }

    // SuSFS sus_path differential baseline check on /data/adb vs /data/system vs guaranteed missing path
    auto norm_err_top = [](long ret) -> int { return ret >= 0 ? 0 : static_cast<int>(-ret); };
    char rlbuf[16];
    int adb_fac = norm_err_top(raw_faccessat_ret("/data/adb", F_OK));
    long adb_fac2_r = raw_faccessat2_ret("/data/adb", F_OK, AT_SYMLINK_NOFOLLOW);
    int adb_fac2 = (adb_fac2_r == -ENOSYS || adb_fac2_r == -EPERM) ? -1 : norm_err_top(adb_fac2_r);
    int adb_stat = norm_err_top(raw_newfstatat_ret("/data/adb"));
    long adb_statx_r = raw_statx_ret("/data/adb");
    int adb_statx = (adb_statx_r == -ENOSYS || adb_statx_r == -EPERM) ? -1 : norm_err_top(adb_statx_r);
    long adb_ofd = raw_openat_ret("/data/adb", O_PATH | O_CLOEXEC);
    if (adb_ofd >= 0) raw_close(static_cast<int>(adb_ofd));
    int adb_open = norm_err_top(adb_ofd);
    int adb_rl = norm_err_top(raw_readlinkat_ret("/data/adb", rlbuf, sizeof(rlbuf)));

    int sys_fac = norm_err_top(raw_faccessat_ret("/data/system", F_OK));
    int sys_stat = norm_err_top(raw_newfstatat_ret("/data/system"));
    int none_fac = norm_err_top(raw_faccessat_ret("/data/zz_arundhara_none_91", F_OK));
    int none_stat = norm_err_top(raw_newfstatat_ret("/data/zz_arundhara_none_91"));

    // Flag sus_path fake ENOENT OR newer syscall (faccessat2/statx) disagreement vs faccessat
    bool adb_hidden_enoent = (sys_fac == EACCES && none_fac == ENOENT && adb_fac == ENOENT) ||
                             (sys_stat == EACCES && none_stat == ENOENT && adb_stat == ENOENT) ||
                             (sys_fac == EACCES && none_fac == ENOENT && adb_fac2 == ENOENT) ||
                             (sys_stat == EACCES && none_stat == ENOENT && adb_statx == ENOENT);
    bool adb_rl_diff = (adb_rl == EACCES && adb_fac == ENOENT) || (adb_rl == ENOENT && adb_fac == EACCES);
    bool adb_ext_diff = (adb_fac2 >= 0 && ((adb_fac2 == ENOENT) != (adb_fac == ENOENT))) ||
                        (adb_statx >= 0 && ((adb_statx == ENOENT) != (adb_stat == ENOENT)));
    bool sus_path_hit = adb_hidden_enoent || adb_rl_diff || adb_ext_diff;

    // Multi-burst interleaved median syscall timing differential (detects kernel sus_path / tracepoint overhead)
    auto bench_burst = [](const char* path, int n) -> int64_t {
        int64_t t = now_ns();
        for (int i = 0; i < n; ++i) (void)raw_faccessat_ret(path, F_OK);
        return (now_ns() - t) / n;
    };
    std::vector<int64_t> adb_samples, sys_samples, none_samples;
    adb_samples.reserve(5);
    sys_samples.reserve(5);
    none_samples.reserve(5);
    for (int b = 0; b < 5; ++b) {
        adb_samples.push_back(bench_burst("/data/adb", 120));
        sys_samples.push_back(bench_burst("/data/system", 120));
        none_samples.push_back(bench_burst("/data/zz_arundhara_none_91", 120));
    }
    std::sort(adb_samples.begin(), adb_samples.end());
    std::sort(sys_samples.begin(), sys_samples.end());
    std::sort(none_samples.begin(), none_samples.end());
    int64_t adb_ns = adb_samples[2];
    int64_t sys_ns = sys_samples[2];
    int64_t none_ns = none_samples[2];

    std::ostringstream out;
    out << "arch="
#if defined(__aarch64__)
        << "arm64-svc0"
#else
        << "arm-syscall"
#endif
        << "\nraw_found=" << raw_found
        << "\nraw_paths=" << found.str()
        << "\nmismatch=" << mismatch
        << "\nmismatch_paths=" << mm.str()
        << "\nerrno_mismatch=" << errno_mismatch
        << "\nerrno_paths=" << emm.str()
        << "\nlibc_hooks=" << hs.str()
        << "\nsus_path_hit=" << (sus_path_hit ? "1" : "0")
        << "\nadb_errno=" << adb_fac << "/" << adb_stat << "/" << adb_open << "/" << adb_rl
        << "\nadb_ext=" << adb_fac2 << "/" << adb_statx
        << "\nsys_errno=" << sys_fac << "/" << sys_stat
        << "\nnone_errno=" << none_fac << "/" << none_stat
        << "\nadb_ns=" << adb_ns
        << "\nsys_ns=" << sys_ns
        << "\nnone_ns=" << none_ns;
    return env->NewStringUTF(out.str().c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_arundharamods_detector_checks_NativeBridge_scanMaps(JNIEnv* env, jobject) {
    return env->NewStringUTF(scan_maps_raw().c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_arundharamods_detector_checks_NativeBridge_scanMounts(JNIEnv* env, jobject) {
    return env->NewStringUTF(scan_mounts_raw().c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_arundharamods_detector_checks_NativeBridge_probeRuntimeIntegrity(JNIEnv* env, jobject) {
    // 1. Scan /proc/self/smaps for unexpected Private_Dirty bytes on executable system libraries.
    //    Also catch executable .so mappings from untrusted/writable paths and "protected name"
    //    libraries loaded from outside /system,/apex,etc. (name-spoofing bypass).
    std::string smaps = read_file_raw("/proc/self/smaps", 3 * 1024 * 1024);
    int dirty_exec_kb = 0;
    std::vector<std::string> dirty_libs;
    std::vector<std::string> dirty_untrusted_libs;
    std::vector<std::string> untrusted_exec_libs;
    std::vector<std::string> masquerade_libs;

    std::string self_lib_path;
    Dl_info self_dl{};
    if (dladdr(reinterpret_cast<void*>(&Java_com_arundharamods_detector_checks_NativeBridge_probeRuntimeIntegrity), &self_dl) &&
        self_dl.dli_fname) {
        self_lib_path = self_dl.dli_fname;
    }
    struct stat self_st{};
    bool self_st_ok = !self_lib_path.empty() && stat(self_lib_path.c_str(), &self_st) == 0;
    auto is_self_native_lib = [&](const std::string& p) -> bool {
        if (!self_lib_path.empty() && p == self_lib_path) return true;
        if (self_st_ok) {
            struct stat st{};
            if (stat(p.c_str(), &st) == 0 && st.st_dev == self_st.st_dev && st.st_ino == self_st.st_ino) return true;
        }
        // Defensive fallback if dladdr ever reports a different path for our own lib.
        std::string base = mapping_basename(p);
        if (base == "libarundhara_native.so" &&
            starts_with_str(p, "/data/app/") &&
            p.find("/com.arundharamods.detector") != std::string::npos) return true;
        return false;
    };

    if (!smaps.empty()) {
        std::istringstream iss(smaps);
        std::string line;
        bool in_target_exec = false;
        std::string cur_path;
        bool cur_integrity_ok = false;
        while (std::getline(iss, line)) {
            SmapsMapHeader mh;
            if (parse_smaps_map_header(line, mh)) {
                in_target_exec = false;
                cur_path.clear();
                cur_integrity_ok = false;
                if (!is_exec_perms(mh.perms)) continue;
                const std::string& path = mh.path;
                if (path.empty() || path[0] != '/') continue;
                std::string base = mapping_basename(path);
                if (is_self_native_lib(path)) continue;
                bool trusted_path = is_trusted_system_lib_path(path);
                bool protected_name = is_protected_lib_basename(base);
                if (trusted_path) {
                    if (protected_name) {
                        in_target_exec = true;
                        cur_path = path;
                        cur_integrity_ok = path_file_integrity_ok(path);
                    }
                } else {
                    bool is_so = base.size() > 3 && base.compare(base.size() - 3, 3, ".so") == 0;
                    if (protected_name) {
                        push_unique(masquerade_libs, path);
                        push_unique(untrusted_exec_libs, path);
                    } else if (is_so) {
                        push_unique(untrusted_exec_libs, path);
                    }
                }
            } else if (in_target_exec && line.rfind("Private_Dirty:", 0) == 0) {
                std::istringstream ps(line.substr(14));
                int kb = 0;
                if (ps >> kb && kb > 0) {
                    dirty_exec_kb += kb;
                    push_unique(dirty_libs, cur_path + ":" + std::to_string(kb) + "kB");
                    if (!cur_integrity_ok) push_unique(dirty_untrusted_libs, cur_path);
                }
            }
        }
    }

    // 2. Scan /proc/self/task/*/comm for injected threads
    std::vector<std::string> bad_threads;
    DIR* tdir = opendir("/proc/self/task");
    if (tdir) {
        const char* ttoks[] = {
            "gum-js-loop", "gmain", "pool-frida", "frida", "linjector",
            "lspd", "zygisk", "zygisknext", "rezygisk", "brezygisk", "magisk", "vector",
            "shamiko", "tricky", "alwaysstrong", "keymint_spoof"
        };
        struct dirent* ent;
        while ((ent = readdir(tdir)) != nullptr) {
            if (ent->d_name[0] == '.') continue;
            std::string path = std::string("/proc/self/task/") + ent->d_name + "/comm";
            std::string comm = to_lower(trim(read_file_raw(path.c_str(), 128)));
            if (comm.empty()) continue;
            for (const char* tt : ttoks) {
                if (comm.find(tt) != std::string::npos) {
                    push_unique(bad_threads, comm);
                }
            }
        }
        closedir(tdir);
    }

    // 3. Read TracerPid & Seccomp from /proc/self/status
    int tracer_pid = 0;
    int seccomp = -1;
    std::string status = read_file_raw("/proc/self/status", 16 * 1024);
    if (!status.empty()) {
        std::istringstream ss(status);
        std::string line;
        while (std::getline(ss, line)) {
            if (line.rfind("TracerPid:", 0) == 0) {
                tracer_pid = std::atoi(line.substr(10).c_str());
            } else if (line.rfind("Seccomp:", 0) == 0) {
                seccomp = std::atoi(line.substr(8).c_str());
            }
        }
    }

    // 4. Scan /proc/self/fd symlinks for leaked root/Zygisk/SuSFS/memfd descriptors
    std::vector<std::string> fd_leaks;
    DIR* fdir = opendir("/proc/self/fd");
    if (fdir) {
        const char* fd_bad[] = {
            "/data/adb", "zygisk", "magisk", "kernelsu", "susfs", "shamiko",
            "tricky_store", "trickystore", "alwaysstrong", "playintegrityfix", "hma_oss",
            "lsposed", "rezygisk", "brezygisk"
        };
        struct dirent* fent;
        char target[512];
        while ((fent = readdir(fdir)) != nullptr) {
            if (fent->d_name[0] == '.') continue;
            std::string fpath = std::string("/proc/self/fd/") + fent->d_name;
            long n = raw_readlinkat_ret(fpath.c_str(), target, sizeof(target) - 1);
            if (n <= 0) continue;
            target[n] = '\0';
            std::string low = to_lower(std::string(target, static_cast<size_t>(n)));
            for (const char* fb : fd_bad) {
                if (low.find(fb) != std::string::npos) {
                    push_unique(fd_leaks, fb);
                }
            }
        }
        closedir(fdir);
    }

    std::string selinux_attr = trim(read_file_raw("/proc/self/attr/current", 128));

    auto join_list = [](const std::vector<std::string>& v) {
        std::ostringstream s;
        for (size_t i = 0; i < v.size(); ++i) { if (i > 0) s << ","; s << v[i]; }
        return s.str();
    };
    std::ostringstream out;
    out << "smaps_readable=" << (!smaps.empty() ? "1" : "0")
        << "\ndirty_exec_kb=" << dirty_exec_kb
        << "\ndirty_libs=" << join_list(dirty_libs)
        << "\ndirty_untrusted_libs=" << join_list(dirty_untrusted_libs)
        << "\nuntrusted_exec_libs=" << join_list(untrusted_exec_libs)
        << "\nmasquerade_libs=" << join_list(masquerade_libs)
        << "\nbad_threads=" << join_list(bad_threads)
        << "\nfd_leaks=" << join_list(fd_leaks)
        << "\nselinux_attr=" << selinux_attr
        << "\ntracer_pid=" << tracer_pid
        << "\nseccomp=" << seccomp;
    return env->NewStringUTF(out.str().c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_arundharamods_detector_checks_NativeBridge_probeKernelAndProps(JNIEnv* env, jobject) {
    std::string selinux = trim(read_file_raw("/sys/fs/selinux/enforce", 64));
    std::string selinux_attr = trim(read_file_raw("/proc/self/attr/current", 128));
    std::string proc_ver = trim(read_file_raw("/proc/version", 512));
    std::string os_release = trim(read_file_raw("/proc/sys/kernel/osrelease", 256));
    struct utsname uts{};
    struct utsname uts_raw{};
    std::string uname_rel, uname_ver, uname_raw_rel;
    if (uname(&uts) == 0) {
        uname_rel = uts.release;
        uname_ver = uts.version;
    }
    if (raw_uname_ret(&uts_raw) == 0) {
        uname_raw_rel = uts_raw.release;
    }

    std::string ro_kernel_ver = get_prop("ro.kernel.version");
    std::string klow = to_lower(proc_ver + " " + uname_rel + " " + uname_raw_rel + " " + os_release + " " + uname_ver + " " + ro_kernel_ver);
    std::vector<std::string> ktags;
    const char* suspicious_k[] = {
        "susfs", "kernelsu", "uksu", "finasu", "ksu", "apatch", "magisk",
        "lineage", "dirty", "zerokernel", "zerodays", "custom",
        "sultan", "arter", "wild", "sukisu", "brene", "susdock", "rezygisk", "brezygisk",
        "zygisknext", "shamiko", "alwaysstrong", "nohello", "treatwheel"
    };
    for (const char* t : suspicious_k) {
        if (klow.find(t) != std::string::npos) ktags.emplace_back(t);
    }

    // KernelSU / SukiSU / KSU-Next read-only prctl probe
    unsigned int ksu_ver = 0;
    long ksu_reply = 0;
    errno = 0;
    long pr = prctl(0xDEADBEEF, 2, reinterpret_cast<unsigned long>(&ksu_ver), 0, reinterpret_cast<unsigned long>(&ksu_reply));
    bool ksu_prctl_hit = (ksu_ver > 0) || (pr == 0) || (ksu_reply == 0xDEADBEEF);

    // Custom ROM & spoofing-indicator properties
    std::vector<std::string> rom_hits;
    const char* rom_props[] = {
        "ro.lineage.version", "ro.lineage.build.version",
        "ro.zeroone.build.version", "ro.zeroone.version",
        "ro.crdroid.version", "ro.evolution.version",
        "ro.pixelos.version", "ro.derpfest.version",
        "ro.rising.version", "ro.aospa.version",
        "ro.axion.version", "ro.modversion",
        "ro.cherish.version", "ro.matrixx.version",
        "ro.omni.version", "ro.paranoid.version"
    };
    for (const char* rp : rom_props) {
        std::string v = get_prop(rp);
        if (!v.empty()) {
            rom_hits.push_back(std::string(rp) + "=" + v);
        }
    }

    std::string build_user = get_prop("ro.build.user");
    std::string build_host = get_prop("ro.build.host");
    std::string proc_low = to_lower(proc_ver);

    bool proc_readable = !proc_ver.empty();
    bool has_ab_in_uname = uname_rel.find("-ab") != std::string::npos;
    bool official_builder_proc = proc_readable && (
        proc_low.find("abfarm") != std::string::npos ||
        proc_low.find("android-build") != std::string::npos ||
        proc_low.find("miui") != std::string::npos ||
        proc_low.find("xiaomi") != std::string::npos ||
        proc_low.find("pangu") != std::string::npos ||
        proc_low.find("samsung") != std::string::npos ||
        proc_low.find("oneplus") != std::string::npos ||
        proc_low.find("oppo") != std::string::npos ||
        proc_low.find("vivo") != std::string::npos ||
        proc_low.find("unisoc") != std::string::npos ||
        proc_low.find("sprd") != std::string::npos
    );
    bool official_builder_gki = has_ab_in_uname &&
                                proc_low.find("zerokernel") == std::string::npos &&
                                proc_low.find("susfs") == std::string::npos &&
                                ktags.empty();
    bool official_builder = official_builder_proc || (proc_readable && official_builder_gki);
    // When /proc/version is hidden by SELinux on Android 15+, mark status explicitly as unverified.
    // Non-GKI OEM kernels (e.g. Samsung Exynos -android13-3-<build>) also lose /proc/version on Android 16.
    int builder_status = official_builder ? 1 : (proc_readable ? 0 : 2);

    // Partial spoof_uname mismatch: raw __NR_uname vs libc uname() vs /proc/sys/kernel/osrelease vs ro.kernel.version
    bool uname_prop_mismatch = false;
    if (!ro_kernel_ver.empty() && !uname_rel.empty() && uname_rel.rfind(ro_kernel_ver, 0) != 0 && ro_kernel_ver.rfind(uname_rel, 0) != 0) {
        uname_prop_mismatch = true;
    }
    bool uname_src_mismatch = false;
    if (!uname_raw_rel.empty() && !uname_rel.empty() && uname_raw_rel != uname_rel) uname_src_mismatch = true;
    if (!os_release.empty() && !uname_rel.empty() && os_release != uname_rel) uname_src_mismatch = true;
    if (!os_release.empty() && !uname_raw_rel.empty() && os_release != uname_raw_rel) uname_src_mismatch = true;

    std::ostringstream kt;
    for (size_t i = 0; i < ktags.size(); ++i) {
        if (i > 0) kt << ",";
        kt << ktags[i];
    }
    std::ostringstream rh;
    for (size_t i = 0; i < rom_hits.size(); ++i) {
        if (i > 0) rh << " | ";
        rh << rom_hits[i];
    }

    std::ostringstream out;
    out << "selinux=" << selinux
        << "\nselinux_attr=" << selinux_attr
        << "\nuname_rel=" << uname_rel
        << "\nuname_raw=" << uname_raw_rel
        << "\nos_release=" << os_release
        << "\nro_kernel_ver=" << ro_kernel_ver
        << "\nproc_readable=" << (proc_readable ? "1" : "0")
        << "\nproc_version=" << proc_ver
        << "\nkernel_tags=" << kt.str()
        << "\nofficial_kernel_builder=" << (official_builder ? "1" : "0")
        << "\nbuilder_status=" << builder_status
        << "\nuname_prop_mismatch=" << (uname_prop_mismatch ? "1" : "0")
        << "\nuname_src_mismatch=" << (uname_src_mismatch ? "1" : "0")
        << "\nksu_prctl_hit=" << (ksu_prctl_hit ? "1" : "0")
        << "\nksu_prctl_ver=" << ksu_ver
        << "\ncustom_rom_props=" << rh.str()
        << "\nbuild_user=" << build_user
        << "\nbuild_host=" << build_host
        << "\nmarket_name=" << get_prop("ro.product.marketname")
        << "\nverified_boot_state=" << get_prop("ro.boot.verifiedbootstate")
        << "\nflash_locked=" << get_prop("ro.boot.flash.locked")
        << "\nvbmeta_state=" << get_prop("ro.boot.vbmeta.device_state")
        << "\nvbmeta_digest=" << get_prop("ro.boot.vbmeta.digest")
        << "\nwarranty_bit=" << get_prop("ro.boot.warranty_bit")
        << "\nvendor_patch=" << get_prop("ro.vendor.build.security_patch")
        << "\nboot_vendor_patch=" << get_prop("ro.boot.vendor.patch_level")
        << "\nplatform=" << get_prop("ro.board.platform")
        << "\nhardware=" << get_prop("ro.hardware")
        << "\nbuild_tags=" << get_prop("ro.build.tags")
        << "\ndebuggable=" << get_prop("ro.debuggable")
        << "\nsecure=" << get_prop("ro.secure");
    return env->NewStringUTF(trim(out.str()).c_str());
}

namespace {
struct PropScanCtx {
    int total = 0;
    std::vector<std::string> svc_hits;
    std::vector<std::string> mod_hits;
    std::vector<std::string> rom_hits;
    std::vector<std::string> debug_hits;
};

void prop_scan_cb(void* cookie, const char* name, const char* value, uint32_t) {
    auto* ctx = reinterpret_cast<PropScanCtx*>(cookie);
    if (!ctx || !name) return;
    ctx->total++;
    std::string k = to_lower(name);
    std::string v = value ? to_lower(value) : "";

    const char* svc_toks[] = {
        "magisk", "kernelsu", "ksud", "apatch", "zygisk", "shamiko",
        "trickystore", "tricky_store", "susfs", "lsposed", "lspd",
        "vector", "alwaysstrong", "playintegrityfix", "frida", "finasu", "uksu", "yukisu", "kazesu"
    };
    if (k.rfind("init.svc.", 0) == 0 || k.rfind("init.svc_debug_pid.", 0) == 0) {
        for (const char* t : svc_toks) {
            if (k.find(t) != std::string::npos) {
                push_unique(ctx->svc_hits, std::string(name) + "=" + (value ? value : ""));
                break;
            }
        }
    }
    const char* mod_prefixes[] = {
        "persist.sys.pihooks", "persist.sys.pixelprops", "persist.sys.ih8sn",
        "persist.sys.tricky", "persist.sys.susfs", "persist.sys.zygisk",
        "ro.boot.magisk", "ro.magisk", "ro.ksu", "ro.apatch", "ro.zygisk", "ro.shamiko"
    };
    for (const char* p : mod_prefixes) {
        if (k.rfind(p, 0) == 0 && !v.empty() && v != "0" && v != "false") {
            push_unique(ctx->mod_hits, std::string(name) + "=" + (value ? value : ""));
            break;
        }
    }
    const char* rom_prefixes[] = {
        "ro.lineage.", "ro.crdroid.", "ro.evolution.", "ro.pixelos.", "ro.derpfest.",
        "ro.rising.", "ro.aospa.", "ro.axion.", "ro.zeroone.", "ro.modversion",
        "ro.cherish.", "ro.matrixx.", "ro.omni.", "ro.paranoid."
    };
    for (const char* rp : rom_prefixes) {
        if (k.rfind(rp, 0) == 0 && !v.empty()) {
            push_unique(ctx->rom_hits, std::string(name) + "=" + (value ? value : ""));
            break;
        }
    }
    if ((k == "service.adb.root" && v == "1") ||
        (k == "ro.debuggable" && v == "1") ||
        (k == "ro.secure" && v == "0")) {
        push_unique(ctx->debug_hits, std::string(name) + "=" + (value ? value : ""));
    }
}

struct PhdrScanCtx {
    int total = 0;
    std::vector<std::string> hits;
};

int phdr_scan_cb(struct dl_phdr_info* info, size_t, void* data) {
    auto* ctx = reinterpret_cast<PhdrScanCtx*>(data);
    if (!ctx || !info) return 0;
    ctx->total++;
    const char* raw_name = info->dlpi_name;
    if (!raw_name || raw_name[0] == '\0') return 0;
    std::string low = to_lower(raw_name);
    const char* bad[] = {
        "/data/adb", "/data/local/tmp", "(deleted)", "zygisk", "magisk",
        "kernelsu", "susfs", "shamiko", "trickystore", "tricky_store",
        "alwaysstrong", "playintegrityfix", "frida", "lsplant", "lsposed",
        "dobby", "vector", "finasu", "uksu", "yukisu", "kazesu", "rezygisk", "brezygisk"
    };
    for (const char* b : bad) {
        if (low.find(b) != std::string::npos) {
            push_unique(ctx->hits, std::string(b) + ":" + std::string(raw_name).substr(0, 64));
            break;
        }
    }
    if (low.find("memfd:") != std::string::npos && low.find("jit") == std::string::npos) {
        push_unique(ctx->hits, "memfd:" + std::string(raw_name).substr(0, 48));
    }
    return 0;
}
} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_arundharamods_detector_checks_NativeBridge_probeFullSystemProps(JNIEnv* env, jobject) {
    PropScanCtx ctx;
    __system_property_foreach([](const prop_info* pi, void* cookie) {
        __system_property_read_callback(pi, prop_scan_cb, cookie);
    }, &ctx);
    auto join_vec = [](const std::vector<std::string>& v, size_t limit = 8) {
        std::ostringstream s;
        size_t n = std::min(v.size(), limit);
        for (size_t i = 0; i < n; ++i) {
            if (i > 0) s << " | ";
            s << v[i];
        }
        return s.str();
    };
    std::ostringstream out;
    out << "total_props=" << ctx.total
        << "\nsvc_hits=" << join_vec(ctx.svc_hits)
        << "\nmod_hits=" << join_vec(ctx.mod_hits)
        << "\nrom_hits=" << join_vec(ctx.rom_hits)
        << "\ndebug_hits=" << join_vec(ctx.debug_hits);
    return env->NewStringUTF(trim(out.str()).c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_arundharamods_detector_checks_NativeBridge_probeDeepRuntimeAndLibs(JNIEnv* env, jobject) {
    // 1. Full ALL-library /proc/self/smaps executable Private_Dirty audit (path-validated)
    std::string smaps = read_file_raw("/proc/self/smaps", 6 * 1024 * 1024);
    int libs_scanned = 0;
    int dirty_exec_kb = 0;
    std::vector<std::string> dirty_libs;
    std::vector<std::string> dirty_untrusted_libs;
    if (!smaps.empty()) {
        std::istringstream iss(smaps);
        std::string line;
        bool in_sys_exec = false;
        std::string cur_path;
        bool cur_integrity_ok = false;
        while (std::getline(iss, line)) {
            SmapsMapHeader mh;
            if (parse_smaps_map_header(line, mh)) {
                in_sys_exec = false;
                cur_path.clear();
                cur_integrity_ok = false;
                if (!is_exec_perms(mh.perms)) continue;
                const std::string& path = mh.path;
                if (!is_trusted_system_lib_path(path)) continue;
                std::string base = mapping_basename(path);
                if (base.size() <= 3 || base.compare(base.size() - 3, 3, ".so") != 0) continue;
                in_sys_exec = true;
                libs_scanned++;
                cur_path = path;
                cur_integrity_ok = path_file_integrity_ok(path);
            } else if (in_sys_exec && line.rfind("Private_Dirty:", 0) == 0) {
                std::istringstream ps(line.substr(14));
                int kb = 0;
                if (ps >> kb && kb > 0) {
                    dirty_exec_kb += kb;
                    if (dirty_libs.size() < 8) {
                        push_unique(dirty_libs, cur_path + ":" + std::to_string(kb) + "kB");
                    }
                    if (!cur_integrity_ok) push_unique(dirty_untrusted_libs, cur_path);
                }
            }
        }
    }

    // 2. dl_iterate_phdr cross-check across all loaded shared objects
    PhdrScanCtx pctx;
    dl_iterate_phdr(phdr_scan_cb, &pctx);

    // 3. Expanded 12 x 200 interleaved syscall timing bursts (faccessat + newfstatat)
    auto bench_fac = [](const char* path, int n) -> int64_t {
        int64_t t = now_ns();
        for (int i = 0; i < n; ++i) (void)raw_faccessat_ret(path, F_OK);
        return (now_ns() - t) / n;
    };
    auto bench_stat = [](const char* path, int n) -> int64_t {
        int64_t t = now_ns();
        for (int i = 0; i < n; ++i) (void)raw_newfstatat_ret(path);
        return (now_ns() - t) / n;
    };
    std::vector<int64_t> adb_f, sys_f, none_f, adb_s, sys_s;
    adb_f.reserve(12); sys_f.reserve(12); none_f.reserve(12); adb_s.reserve(12); sys_s.reserve(12);
    for (int b = 0; b < 12; ++b) {
        adb_f.push_back(bench_fac("/data/adb", 200));
        sys_f.push_back(bench_fac("/data/system", 200));
        none_f.push_back(bench_fac("/data/zz_arundhara_none_91", 200));
        adb_s.push_back(bench_stat("/data/adb", 200));
        sys_s.push_back(bench_stat("/data/system", 200));
    }
    auto med = [](std::vector<int64_t>& v) -> int64_t {
        std::sort(v.begin(), v.end());
        return v[v.size() / 2];
    };
    int64_t med_adb_f = med(adb_f);
    int64_t med_sys_f = med(sys_f);
    int64_t med_none_f = med(none_f);
    int64_t med_adb_s = med(adb_s);
    int64_t med_sys_s = med(sys_s);

    // 4. Expanded 30-path direct root/module/hider sweep
    const char* deep_paths[] = {
        "/system/bin/su", "/system/xbin/su", "/sbin/su", "/system/sbin/su",
        "/debug_ramdisk/su", "/su/bin/su", "/system/addon.d",
        "/data/adb/magisk", "/data/adb/magisk.db", "/data/adb/ksu", "/data/adb/ksud",
        "/data/adb/ap", "/data/adb/apd", "/data/adb/modules", "/data/adb/modules_update",
        "/data/adb/susfs4ksu", "/data/adb/brene", "/data/adb/omk", "/data/adb/rezygisk",
        "/data/adb/zygisksu", "/data/adb/shamiko", "/data/adb/tricky_store",
        "/data/adb/lspd", "/data/adb/service.d", "/data/adb/post-fs-data.d",
        "/data/local/tmp/frida-server", "/data/local/tmp/re.frida.server",
        "/dev/.magisk.unblock", "/sbin/.magisk", "/cache/magisk.log"
    };
    int path_hits = 0;
    std::vector<std::string> hit_paths;
    for (const char* dp : deep_paths) {
        long rf = raw_faccessat_ret(dp, F_OK);
        long rs = raw_newfstatat_ret(dp);
        long rf2 = raw_faccessat2_ret(dp, F_OK, AT_SYMLINK_NOFOLLOW);
        long rx = raw_statx_ret(dp);
        if (rf == 0 || rs == 0 || (rf2 != -ENOSYS && rf2 != -EPERM && rf2 == 0) || (rx != -ENOSYS && rx != -EPERM && rx == 0)) {
            path_hits++;
            if (hit_paths.size() < 6) push_unique(hit_paths, dp);
        }
    }

    auto join_v = [](const std::vector<std::string>& v) {
        std::ostringstream s;
        for (size_t i = 0; i < v.size(); ++i) {
            if (i > 0) s << ",";
            s << v[i];
        }
        return s.str();
    };
    std::ostringstream out;
    out << "libs_scanned=" << libs_scanned
        << "\ndirty_exec_kb=" << dirty_exec_kb
        << "\ndirty_libs=" << join_v(dirty_libs)
        << "\ndirty_untrusted_libs=" << join_v(dirty_untrusted_libs)
        << "\nphdr_total=" << pctx.total
        << "\nphdr_hits=" << join_v(pctx.hits)
        << "\ndeep_paths_checked=" << (sizeof(deep_paths) / sizeof(deep_paths[0]))
        << "\ndeep_path_hits=" << path_hits
        << "\ndeep_hit_paths=" << join_v(hit_paths)
        << "\ndeep_adb_f_ns=" << med_adb_f
        << "\ndeep_sys_f_ns=" << med_sys_f
        << "\ndeep_none_f_ns=" << med_none_f
        << "\ndeep_adb_s_ns=" << med_adb_s
        << "\ndeep_sys_s_ns=" << med_sys_s;
    return env->NewStringUTF(trim(out.str()).c_str());
}
