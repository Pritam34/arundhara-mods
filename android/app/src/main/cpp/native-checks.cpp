#include <jni.h>
#include <fcntl.h>
#include <unistd.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/utsname.h>
#include <sys/prctl.h>
#include <sys/system_properties.h>
#include <cerrno>
#include <cstring>
#include <string>
#include <sstream>
#include <vector>
#include <algorithm>
#include <cctype>

namespace {

inline long raw_syscall4(long num, long a0, long a1, long a2, long a3) {
#if defined(__aarch64__)
    register long x8 __asm__("x8") = num;
    register long x0 __asm__("x0") = a0;
    register long x1 __asm__("x1") = a1;
    register long x2 __asm__("x2") = a2;
    register long x3 __asm__("x3") = a3;
    __asm__ volatile(
        "svc #0\n"
        : "+r"(x0)
        : "r"(x8), "r"(x1), "r"(x2), "r"(x3)
        : "memory", "cc"
    );
    return x0;
#else
    long r = syscall(num, a0, a1, a2, a3);
    return r == -1 ? -errno : r;
#endif
}

inline int raw_faccessat(const char* path, int mode) {
    long ret = raw_syscall4(__NR_faccessat, AT_FDCWD, reinterpret_cast<long>(path), mode, 0);
    return ret < 0 ? -1 : 0;
}

inline int raw_openat(const char* path, int flags) {
    long ret = raw_syscall4(__NR_openat, AT_FDCWD, reinterpret_cast<long>(path), flags, 0);
    return static_cast<int>(ret);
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

std::string scan_maps_raw() {
    std::string maps = read_file_raw("/proc/self/maps", 1024 * 1024);
    if (maps.empty()) return "unreadable";
    std::istringstream iss(maps);
    std::string line;
    int rwx_anon = 0;
    int memfd_exec = 0;
    std::vector<std::string> hits;
    const char* bad_tokens[] = {
        "zygisk", "riru", "lsposed", "edxp", "xposed",
        "magisk", "frida", "linjector", "gadget", "substrate"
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
                if (std::find(hits.begin(), hits.end(), tok) == hits.end()) {
                    hits.emplace_back(tok);
                }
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
    std::string data = read_file_raw("/proc/self/mountinfo", 768 * 1024);
    if (data.empty()) data = read_file_raw("/proc/self/mounts", 768 * 1024);
    if (data.empty()) return "unreadable";

    std::istringstream iss(data);
    std::string line;
    int suspicious = 0;
    int overlay_sys = 0;
    std::vector<std::string> hits;
    const char* bad_tokens[] = {
        "magisk", "kernelsu", "ksu", "apatch", "susfs",
        "zygisk", "worker", "debug_ramdisk", "shamiko", "modules"
    };
    const char* sys_paths[] = {" /system ", " /vendor ", " /product ", " /system_ext ", " /apex/"};

    while (std::getline(iss, line)) {
        std::string low = to_lower(line);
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
                    if (std::find(hits.begin(), hits.end(), "adb/modules") == hits.end()) {
                        hits.emplace_back("adb/modules");
                    }
                }
                continue;
            }
            if (low.find(tok) != std::string::npos) {
                if (std::strcmp(tok, "worker") == 0 && !over_sys) continue;
                suspicious++;
                if (std::find(hits.begin(), hits.end(), tok) == hits.end()) {
                    hits.emplace_back(tok);
                }
            }
        }
    }

    std::ostringstream res;
    res << "suspicious=" << suspicious << ";overlay_sys=" << overlay_sys << ";hits=";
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
        "/data/adb/magisk",
        "/data/adb/ksu",
        "/data/adb/ap",
        "/data/adb/modules",
        "/system/addon.d"
    };

    int mismatch = 0;
    int raw_found = 0;
    std::ostringstream found;
    std::ostringstream mm;

    for (const char* p : paths) {
        int raw_r = raw_faccessat(p, F_OK);
        int libc_r = access(p, F_OK);
        if (raw_r == 0) {
            raw_found++;
            if (found.tellp() > 0) found << ",";
            found << p;
        }
        if (raw_r != libc_r) {
            mismatch++;
            if (mm.tellp() > 0) mm << ",";
            mm << p;
        }
    }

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
        << "\nmismatch_paths=" << mm.str();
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
Java_com_arundharamods_detector_checks_NativeBridge_probeKernelAndProps(JNIEnv* env, jobject) {
    std::string selinux = trim(read_file_raw("/sys/fs/selinux/enforce", 64));
    std::string proc_ver = trim(read_file_raw("/proc/version", 512));
    struct utsname uts{};
    std::string uname_rel, uname_ver;
    if (uname(&uts) == 0) {
        uname_rel = uts.release;
        uname_ver = uts.version;
    }

    std::string klow = to_lower(proc_ver + " " + uname_rel + " " + uname_ver);
    std::vector<std::string> ktags;
    const char* suspicious_k[] = {
        "susfs", "kernelsu", "ksu", "apatch", "magisk", "lineage", "dirty",
        "zerokernel", "zerodays", "custom", "sultan", "arter", "wild", "sukisu"
    };
    for (const char* t : suspicious_k) {
        if (klow.find(t) != std::string::npos) ktags.emplace_back(t);
    }

    // KernelSU / SukiSU / KSU-Next read-only prctl probe (harmless -EINVAL on stock kernels)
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
    bool official_builder_gki = (uname_rel.find("-ab") != std::string::npos) &&
                               (proc_low.find("zerokernel") == std::string::npos) &&
                               (proc_low.find("susfs") == std::string::npos);
    bool official_builder =
        official_builder_gki ||
        proc_low.find("abfarm") != std::string::npos ||
        proc_low.find("android-build") != std::string::npos ||
        proc_low.find("miui") != std::string::npos ||
        proc_low.find("xiaomi") != std::string::npos ||
        proc_low.find("pangu") != std::string::npos ||
        proc_low.find("samsung") != std::string::npos ||
        proc_low.find("oneplus") != std::string::npos ||
        proc_low.find("oppo") != std::string::npos ||
        proc_low.find("vivo") != std::string::npos;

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
        << "\nproc_version=" << proc_ver
        << "\nkernel_tags=" << kt.str()
        << "\nofficial_kernel_builder=" << (official_builder ? "1" : "0")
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
        << "\nvendor_patch=" << get_prop("ro.boot.vendor.patch_level")
        << "\nplatform=" << get_prop("ro.board.platform")
        << "\nhardware=" << get_prop("ro.hardware")
        << "\nbuild_tags=" << get_prop("ro.build.tags")
        << "\ndebuggable=" << get_prop("ro.debuggable")
        << "\nsecure=" << get_prop("ro.secure");
    return env->NewStringUTF(out.str().c_str());
}
