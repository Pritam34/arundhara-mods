#include <jni.h>
#include <fcntl.h>
#include <unistd.h>
#include <dlfcn.h>
#include <dirent.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/utsname.h>
#include <sys/prctl.h>
#include <sys/system_properties.h>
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

inline long raw_faccessat_ret(const char* path, int mode) {
    return raw_syscall4(__NR_faccessat, AT_FDCWD, reinterpret_cast<long>(path), mode, 0);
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
    size_t a = s.find_first_not_of(" \t\r\n");
    if (a == std::string::npos) return "";
    size_t b = s.find_last_not_of(" \t\r\n");
    return s.substr(a, b - a + 1);
}

void push_unique(std::vector<std::string>& v, const std::string& s) {
    if (std::find(v.begin(), v.end(), s) == v.end()) v.push_back(s);
}

// Check ARM64 prologue instructions for inline trampolines (Dobby / ShadowHook / And64InlineHook)
std::vector<std::string> check_libc_prologues() {
    std::vector<std::string> hooked;
#if defined(__aarch64__)
    const char* syms[] = {"access", "faccessat", "openat", "stat", "__system_property_get"};
    for (const char* name : syms) {
        void* addr = dlsym(RTLD_DEFAULT, name);
        if (!addr) continue;
        const uint32_t* insns = reinterpret_cast<const uint32_t*>(addr);
        uint32_t i0 = insns[0];
        uint32_t i1 = insns[1];
        // Unconditional immediate branch B (0x14xxxxxx..0x17xxxxxx) at function entry
        bool is_b = (i0 & 0xFC000000u) == 0x14000000u;
        // LDR x16/x17, #8 (0x58000050/51) followed by BR x16/x17 (0xD61F0200/0220)
        bool is_abs_br = ((i0 == 0x58000050u && i1 == 0xD61F0200u) ||
                          (i0 == 0x58000051u && i1 == 0xD61F0220u));
        // BR x16/x17 directly or ADRP + ADD + BR stub on first two instructions
        bool is_direct_br = (i0 == 0xD61F0200u || i0 == 0xD61F0220u);
        if (is_b || is_abs_br || is_direct_br) {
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
    int memfd_exec = 0;
    std::vector<std::string> hits;
    const char* bad_tokens[] = {
        "zygisk", "rezygisk", "brezygisk", "csoloader", "riru",
        "lsposed", "edxp", "xposed", "lsplant", "jingmatrix", "zygisk_vector",
        "magisk", "frida", "linjector", "gadget", "substrate",
        "dobby", "shadowhook", "bytehook", "yahfa",
        "finasu", "uksu", "yukisu", "yukizygisk", "nyazygisk", "kazesu",
        "originsu", "resukisu", "bakasu", "sukisu", "wildksu", "folkpatch",
        "folkzygisk", "me.yuki.aster", "brene", "susdock", "susfs",
        "oh_my_keymint", "ohmykeymint", "trickystore", "hma_oss"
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
        if (is_exec && low.find("memfd:") != std::string::npos && low.find("jit") == std::string::npos) {
            memfd_exec++;
        }
        for (const char* tok : bad_tokens) {
            if (low.find(tok) != std::string::npos) {
                push_unique(hits, tok);
            }
        }
    }

    std::ostringstream res;
    res << "rwx_anon=" << rwx_anon << ";memfd_exec=" << memfd_exec << ";hits=";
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
        "ksu", "apatch", "susfs", "brene", "susdock", "zygisk", "rezygisk",
        "brezygisk", "yukizygisk", "nyazygisk", "folkzygisk",
        "worker", "debug_ramdisk", "shamiko", "modules", "oh_my_keymint", "trickystore"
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
    int adb_stat = norm_err_top(raw_newfstatat_ret("/data/adb"));
    long adb_ofd = raw_openat_ret("/data/adb", O_PATH | O_CLOEXEC);
    if (adb_ofd >= 0) raw_close(static_cast<int>(adb_ofd));
    int adb_open = norm_err_top(adb_ofd);
    int adb_rl = norm_err_top(raw_readlinkat_ret("/data/adb", rlbuf, sizeof(rlbuf)));

    int sys_fac = norm_err_top(raw_faccessat_ret("/data/system", F_OK));
    int sys_stat = norm_err_top(raw_newfstatat_ret("/data/system"));
    int none_fac = norm_err_top(raw_faccessat_ret("/data/zz_arundhara_none_91", F_OK));
    int none_stat = norm_err_top(raw_newfstatat_ret("/data/zz_arundhara_none_91"));

    // Only flag sus_path fake ENOENT when /data IS traversable (/data/system=EACCES, missing=ENOENT)
    // yet /data/adb pretends not to exist (ENOENT) OR readlinkat/openat disagrees!
    bool adb_hidden_enoent = (sys_fac == EACCES && none_fac == ENOENT && adb_fac == ENOENT) ||
                             (sys_stat == EACCES && none_stat == ENOENT && adb_stat == ENOENT);
    bool adb_rl_diff = (adb_rl == EACCES && adb_fac == ENOENT) || (adb_rl == ENOENT && adb_fac == EACCES);
    bool sus_path_hit = adb_hidden_enoent || adb_rl_diff;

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
    // 1. Scan /proc/self/smaps for unexpected Private_Dirty bytes on read-only executable libc/libbinder pages
    std::string smaps = read_file_raw("/proc/self/smaps", 3 * 1024 * 1024);
    int dirty_exec_kb = 0;
    std::vector<std::string> dirty_libs;
    if (!smaps.empty()) {
        std::istringstream iss(smaps);
        std::string line;
        bool in_target_exec = false;
        std::string cur_lib;
        while (std::getline(iss, line)) {
            if (line.find('-') != std::string::npos && (line.find(" r-xp ") != std::string::npos || line.find(" rwxp ") != std::string::npos || line.find(" r--p ") != std::string::npos)) {
                in_target_exec = false;
                if (line.find(" r-xp ") != std::string::npos || line.find(" rwxp ") != std::string::npos) {
                    const char* targets[] = {"/libc.so", "/libbinder.so", "/libandroid_runtime.so", "/libkeystore2", "/liblog.so"};
                    for (const char* t : targets) {
                        if (line.find(t) != std::string::npos) {
                            in_target_exec = true;
                            cur_lib = t + 1;
                            break;
                        }
                    }
                }
            } else if (in_target_exec && line.rfind("Private_Dirty:", 0) == 0) {
                std::istringstream ps(line.substr(14));
                int kb = 0;
                if (ps >> kb && kb > 0) {
                    dirty_exec_kb += kb;
                    push_unique(dirty_libs, cur_lib + ":" + std::to_string(kb) + "kB");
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
            "lspd", "zygisk", "rezygisk", "brezygisk", "magisk", "vector", "keymint_spoof"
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

    std::ostringstream dl, bt;
    for (size_t i = 0; i < dirty_libs.size(); ++i) { if (i > 0) dl << ","; dl << dirty_libs[i]; }
    for (size_t i = 0; i < bad_threads.size(); ++i) { if (i > 0) bt << ","; bt << bad_threads[i]; }

    std::ostringstream out;
    out << "smaps_readable=" << (!smaps.empty() ? "1" : "0")
        << "\ndirty_exec_kb=" << dirty_exec_kb
        << "\ndirty_libs=" << dl.str()
        << "\nbad_threads=" << bt.str()
        << "\ntracer_pid=" << tracer_pid
        << "\nseccomp=" << seccomp;
    return env->NewStringUTF(out.str().c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_arundharamods_detector_checks_NativeBridge_probeKernelAndProps(JNIEnv* env, jobject) {
    std::string selinux = trim(read_file_raw("/sys/fs/selinux/enforce", 64));
    std::string proc_ver = trim(read_file_raw("/proc/version", 512));
    struct utsname uts{};
    std::string uname_rel, uname_ver;
    if (uname(&uts) == 0) {
        uname_rel = uts.release;
        uname_ver = uts.version;
    }

    std::string ro_kernel_ver = get_prop("ro.kernel.version");
    std::string klow = to_lower(proc_ver + " " + uname_rel + " " + uname_ver + " " + ro_kernel_ver);
    std::vector<std::string> ktags;
    const char* suspicious_k[] = {
        "susfs", "kernelsu", "uksu", "finasu", "ksu", "apatch", "magisk",
        "lineage", "dirty", "zerokernel", "zerodays", "custom",
        "sultan", "arter", "wild", "sukisu", "brene", "susdock", "rezygisk", "brezygisk"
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
    // When /proc/version is hidden by SELinux on Android 15+, mark status explicitly as unverified instead of blindly trusting -ab
    int builder_status = official_builder ? 1 : (proc_readable ? 0 : (has_ab_in_uname ? 2 : 0));

    // Partial spoof_uname mismatch: ro.kernel.version vs uname().release prefix
    bool uname_prop_mismatch = false;
    if (!ro_kernel_ver.empty() && !uname_rel.empty() && uname_rel.rfind(ro_kernel_ver, 0) != 0 && ro_kernel_ver.rfind(uname_rel, 0) != 0) {
        uname_prop_mismatch = true;
    }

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
        << "\nuname_rel=" << uname_rel
        << "\nro_kernel_ver=" << ro_kernel_ver
        << "\nproc_readable=" << (proc_readable ? "1" : "0")
        << "\nproc_version=" << proc_ver
        << "\nkernel_tags=" << kt.str()
        << "\nofficial_kernel_builder=" << (official_builder ? "1" : "0")
        << "\nbuilder_status=" << builder_status
        << "\nuname_prop_mismatch=" << (uname_prop_mismatch ? "1" : "0")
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
    return env->NewStringUTF(out.str().c_str());
}
