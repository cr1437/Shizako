#include <cstdio>
#include <cstdlib>
#include <csignal>
#include <fcntl.h>
#include <unistd.h>
#include <dirent.h>
#include <ctime>
#include <cstring>
#include <libgen.h>
#include <sys/stat.h>
#include <sys/system_properties.h>
#include <cerrno>
#include <string>
#include <termios.h>
#include "android.h"
#include "misc.h"
#include "selinux.h"
#include "cgroup.h"
#include "logging.h"

#ifdef DEBUG
#define JAVA_DEBUGGABLE
#endif

#define perrorf(...) fprintf(stderr, __VA_ARGS__)

#define EXIT_FATAL_SET_CLASSPATH 3
#define EXIT_FATAL_FORK 4
#define EXIT_FATAL_APP_PROCESS 5
#define EXIT_FATAL_UID 6
#define EXIT_FATAL_PM_PATH 7
#define EXIT_FATAL_KILL 9
#define EXIT_FATAL_BINDER_BLOCKED_BY_SELINUX 10

// 本 fork 的 applicationId。只在「调用方没传 --apk=」时用 `pm path PACKAGE_NAME` 兜底定位
// APK；上游这里是它自己的包名（moe.shizuku.privileged.api），照抄的话在本 fork 里会找到
// 兼容性占位壳（没有 server 代码）而启动失败，同时也不该在产物里带上游身份。
#define PACKAGE_NAME "com.churan.shizako"

// 服务进程名。**不要**改回 "shizuku_server"：官方 Shizuku 的服务进程同名，
// 用同一个名字既会让「按名字杀旧进程」误伤对方，也会让 ps 里分不清谁是谁。
// 改成自己的名字后，两边可以真正并存（客户端认的是 provider，不是进程名）。
#define SERVER_NAME "shizako_server"
#define SERVER_CLASS_PATH "rikka.shizuku.server.ShizukuService"

#if defined(__arm__)
#define ABI "arm"
#elif defined(__i386__)
#define ABI "x86"
#elif defined(__x86_64__)
#define ABI "x86_64"
#elif defined(__aarch64__)
#define ABI "arm64"
#endif

static void run_server(const char *dex_path, const char *main_class, const char *process_name) {
    if (setenv("CLASSPATH", dex_path, true)) {
        LOGE("can't set CLASSPATH\n");
        exit(EXIT_FATAL_SET_CLASSPATH);
    }

#define ARG(v) char **v = nullptr; \
    char buf_##v[PATH_MAX]; \
    size_t v_size = 0; \
    uintptr_t v_current = 0;
#define ARG_PUSH(v, arg) v_size += sizeof(char *); \
if (v == nullptr) { \
    v = (char **) malloc(v_size); \
} else { \
    v = (char **) realloc(v, v_size);\
} \
v_current = (uintptr_t) v + v_size - sizeof(char *); \
*((char **) v_current) = arg ? strdup(arg) : nullptr;

#define ARG_END(v) ARG_PUSH(v, nullptr)

#define ARG_PUSH_FMT(v, fmt, ...) snprintf(buf_##v, PATH_MAX, fmt, __VA_ARGS__); \
    ARG_PUSH(v, buf_##v)

#ifdef JAVA_DEBUGGABLE
#define ARG_PUSH_DEBUG_ONLY(v, arg) ARG_PUSH(v, arg)
#define ARG_PUSH_DEBUG_VM_PARAMS(v) \
    if (android_get_device_api_level() >= 30) { \
        ARG_PUSH(v, "-Xcompiler-option"); \
        ARG_PUSH(v, "--debuggable"); \
        ARG_PUSH(v, "-XjdwpProvider:adbconnection"); \
        ARG_PUSH(v, "-XjdwpOptions:suspend=n,server=y"); \
    } else if (android_get_device_api_level() >= 28) { \
        ARG_PUSH(v, "-Xcompiler-option"); \
        ARG_PUSH(v, "--debuggable"); \
        ARG_PUSH(v, "-XjdwpProvider:internal"); \
        ARG_PUSH(v, "-XjdwpOptions:transport=dt_android_adb,suspend=n,server=y"); \
    } else { \
        ARG_PUSH(v, "-Xcompiler-option"); \
        ARG_PUSH(v, "--debuggable"); \
        ARG_PUSH(v, "-agentlib:jdwp=transport=dt_android_adb,suspend=n,server=y"); \
    }
#else
#define ARG_PUSH_DEBUG_VM_PARAMS(v)
#define ARG_PUSH_DEBUG_ONLY(v, arg)
#endif

    char lib_path[PATH_MAX]{0};
    snprintf(lib_path, PATH_MAX, "%s/lib/%s", dirname(dex_path), ABI);

    ARG(argv)
    ARG_PUSH(argv, "/system/bin/app_process")
    ARG_PUSH_FMT(argv, "-Djava.class.path=%s", dex_path)
    ARG_PUSH_FMT(argv, "-Dshizuku.library.path=%s", lib_path)
    ARG_PUSH_DEBUG_VM_PARAMS(argv)
    ARG_PUSH(argv, "/system/bin")
    ARG_PUSH_FMT(argv, "--nice-name=%s", process_name)
    ARG_PUSH(argv, main_class)
    ARG_PUSH_DEBUG_ONLY(argv, "--debug")
    ARG_END(argv)

    LOGD("exec app_process");

    if (execvp((const char *) argv[0], argv)) {
        exit(EXIT_FATAL_APP_PROCESS);
    }
}

static void start_server(const char *path, const char *main_class, const char *process_name) {
    // 必须**在 fork 之前**忽略 SIGHUP / SIGPIPE。
    //
    // 现场证据（模拟器，Android 12 x86_64，无线调试激活）：
    //   I/init: Untracked pid 3608 received signal 1     ← signal 1 = SIGHUP
    //   D/Shizuku: start_server
    // 即：通过 `adb shell` 跑 starter 时，adbd 在 shell 通道关闭（pty 断开）的一刻会给
    // 前台进程组发 SIGHUP。服务子进程从 fork() 到 setsid() 之间有一个极小的窗口，信号
    // 恰好落在窗口里就会把还没 exec 的服务进程带走 —— 表现就是「配对成功、starter 也打印了
    // pid，但 shizako_server 永远起不来」。Root 路径（su -c）不走 pty，所以 root 正常、
    // 无线调试失败，和现场现象完全吻合。
    //
    // SIG_IGN 会被子进程继承，并且 exec 之后仍然保持忽略（只有被捕获的 handler 会在 exec 时复位），
    // 所以这样服务进程再也不会被这个 hangup 杀掉；父进程马上 exit，忽略也无副作用。
    signal(SIGHUP, SIG_IGN);
    signal(SIGPIPE, SIG_IGN);

    pid_t pid = fork();
    switch (pid) {
        case -1: {
            perrorf("fatal: can't fork\n");
            exit(EXIT_FATAL_FORK);
        }
        case 0: {
            LOGD("child");
            setsid();
            chdir("/");
            int fd = open("/dev/null", O_RDWR);
            if (fd != -1) {
                dup2(fd, STDIN_FILENO);
                dup2(fd, STDOUT_FILENO);
                dup2(fd, STDERR_FILENO);
                if (fd > 2) close(fd);
            }
            run_server(path, main_class, process_name);
        }
        default: {
            printf("info: shizako_server pid is %d\n", pid);
            printf("info: shizako_starter exit with 0\n");
            exit(EXIT_SUCCESS);
        }
    }
}

static int check_selinux(const char *s, const char *t, const char *c, const char *p) {
    int res = se::selinux_check_access(s, t, c, p, nullptr);
#ifndef DEBUG
    if (res != 0) {
#endif
    printf("info: selinux_check_access %s %s %s %s: %d\n", s, t, c, p, res);
    fflush(stdout);
#ifndef DEBUG
    }
#endif
    return res;
}

static int move_into_cgroup(const char *path, int pid) {
    if (!cgroup::switch_cgroup(path, pid)) {
        printf("info: switch cgroup, could not move this process into %s\n", path);
        return 0;
    }
    printf("info: switch cgroup, moved this process into %s\n", path);
    return 1;
}

/**
 * Move the future server out of the cgroup inherited from the app that launched
 * the starter. The system-UID path is launched by Samsung's FOTA agent, which is
 * force-stopped immediately afterwards; leaving the child in that app's cgroup
 * would make the platform tear the server down with the agent.
 */
static int switch_cgroup(bool system_uid) {
    int pid = getpid();
    int moved = 0;
    moved += move_into_cgroup("/acct", pid);
    moved += move_into_cgroup("/sys/fs/cgroup", pid);
    moved += move_into_cgroup("/dev/cg2_bpf", pid);
    if (system_uid) {
        moved += move_into_cgroup("/acct/uid_0", pid);
        moved += move_into_cgroup("/sys/fs/cgroup/uid_0", pid);
    }
    char buf[PROP_VALUE_MAX + 1];
    if (__system_property_get("ro.config.per_app_memcg", buf) > 0 &&
        strncmp(buf, "false", 5) != 0) {
        moved += move_into_cgroup("/dev/memcg/apps", pid);
        if (system_uid) moved += move_into_cgroup("/dev/memcg/apps/uid_0", pid);
    }
    if (moved == 0) {
        printf("warn: can't switch cgroup: every path refused\n");
        fflush(stdout);
        return -1;
    }
    printf("info: switch cgroup, moved this process in %d hierarchies\n", moved);
    return 0;
}

/**
 * cmdline 是否恰好等于 name。
 *
 * get_proc_cmdline 会把 NUL 全替换成空格（不 trim），而 app_process 的
 * `--nice-name` 会把 cmdline 改写成「昵称 + 一串 NUL」，所以这里按前缀比较，
 * 并允许尾部是空格。
 */
static bool cmdline_is(const char *cmdline, const char *name) {
    size_t n = strlen(name);
    if (strncmp(cmdline, name, n) != 0) return false;
    for (const char *p = cmdline + n; *p; ++p) {
        if (*p != ' ') return false;
    }
    return true;
}

/** /proc/<pid>/maps 里有没有出现我们自己的 APK 路径（用来区分同名的官方 Shizuku）。 */
static bool maps_contains_package(pid_t pid) {
    char path[64];
    snprintf(path, sizeof(path), "/proc/%d/maps", pid);
    FILE *fp = fopen(path, "re");
    if (fp == nullptr) return false;

    char line[PATH_MAX];
    bool ours = false;
    while (fgets(line, sizeof(line), fp) != nullptr) {
        if (strstr(line, PACKAGE_NAME) != nullptr) {
            ours = true;
            break;
        }
    }
    fclose(fp);
    return ours;
}

/**
 * 这个进程是不是我们自己的服务进程。
 *
 * **不能用 cmdline 里的包名/类名当唯一判据**：`app_process --nice-name=` 会把
 * /proc/<pid>/cmdline 改写成只剩昵称（"shizako_server"），所以旧实现里
 * 「cmdline 含 applicationId 且含服务类名」在真机上一次都命中不了 —— 结果是升级后
 * 旧服务从来没被清掉，会出现两个 shizako_server 抢注册同一个 binder 名。
 *
 * 判定顺序（每一档都只认自己人，官方 Shizuku 不会被误杀）：
 *   1. cmdline 同时含 applicationId 与服务类名 —— 兼容昵称改写发生前的形态；
 *   2. cmdline 恰好是 SERVER_NAME（"shizako_server"）—— 本 fork 独有的昵称；
 *   3. cmdline 恰好是 "shizuku_server"（老版本的昵称）—— 再看它的 maps 里有没有
 *      我们的 APK。官方 Shizuku 的 maps 里是 moe.shizuku.privileged.api，不会被误杀。
 */
static bool is_our_server(pid_t pid) {
    char cmdline[4096];
    if (get_proc_cmdline(pid, cmdline, sizeof(cmdline)) != 0) return false;

    if (strstr(cmdline, PACKAGE_NAME) != nullptr && strstr(cmdline, SERVER_CLASS_PATH) != nullptr)
        return true;
    if (cmdline_is(cmdline, SERVER_NAME))
        return true;
    if (cmdline_is(cmdline, "shizuku_server"))
        return maps_contains_package(pid);
    return false;
}

static int s_killed_count = 0;
static bool s_kill_denied = false;
static uid_t s_starter_uid = 0;

int main(int argc, char *argv[]) {
    std::string apk_path;
    for (int i = 0; i < argc; ++i) {
        if (strncmp(argv[i], "--apk=", 6) == 0) {
            apk_path = argv[i] + 6;
        }
    }

    uid_t uid = getuid();
    s_starter_uid = uid;
    if (uid != 0 && uid != 1000 && uid != 2000) {
        perrorf("fatal: run Shizuku from non root/system/adb user (uid=%d).\n", uid);
        exit(EXIT_FATAL_UID);
    }

    se::init();

    if (uid == 0 || uid == 1000) {
        switch_cgroup(uid == 1000);

        if (android_get_device_api_level() >= 29) {
            printf("info: switching mount namespace to init...\n");
            switch_mnt_ns(1);
        }
    }

    if (uid == 0) {
        char *context = nullptr;
        if (se::getcon(&context) == 0) {
            int res = 0;

            res |= check_selinux("u:r:untrusted_app:s0", context, "binder", "call");
            res |= check_selinux("u:r:untrusted_app:s0", context, "binder", "transfer");

            if (res != 0) {
                perrorf("fatal: the su you are using does not allow app (u:r:untrusted_app:s0) to connect to su (%s) with binder.\n",
                        context);
                exit(EXIT_FATAL_BINDER_BLOCKED_BY_SELINUX);
            }
            se::freecon(context);
        }
    }

    printf("info: starter begin\n");
    fflush(stdout);

    // kill old server
    //
    // 只杀**我们自己**的服务进程，不能按进程名一刀切：
    // 以前这里用 `strcmp(SERVER_NAME, name)` 匹配 "shizuku_server"，而官方 Shizuku
    // 的服务进程正好也叫这个名。两种后果都很糟 —— 身份不同时杀不动（EPERM）导致
    // starter 直接退出，现象是「用电脑启动失败，还提示去关掉 Shizuku」；身份相同时
    // 则会把**对方**的 server 悄悄杀掉。README 承诺的「可与官方 Shizuku 共存」
    // 在这段代码上是不成立的。
    //
    // 判定改成看 cmdline：我们的服务是
    //   app_process … -Djava.class.path=<我们的 APK> … rikka.shizuku.server.ShizukuService
    // 因此「包含本应用 applicationId」且「包含服务类名」才是自己人。顺带解决了升级
    // 场景：旧版本进程名还是 shizuku_server，但 cmdline 一样能认出来。
    printf("info: killing old process...\n");
    fflush(stdout);

    s_killed_count = 0;
    s_kill_denied = false;
    foreach_proc([](pid_t pid) {
        if (pid == getpid()) return;

        if (!is_our_server(pid)) return;

        if (kill(pid, SIGKILL) == 0) {
            printf("info: killed %d (our server)\n", pid);
            s_killed_count++;
        } else if (errno == EPERM) {
            // The Samsung system-UID path may need to replace a shell/root
            // server it cannot signal. For shell/root starts, however, silently
            // starting beside the old server leaves two privileged processes
            // racing for the same binder; keep those paths fail closed.
            if (s_starter_uid == 1000) {
                perrorf("warn: can't kill %d (owned by another uid), starting anyway for system uid\n", pid);
            } else {
                perrorf("fatal: can't kill %d, please stop the running Shizako service from the app first.\n", pid);
                s_kill_denied = true;
            }
        } else {
            printf("warn: failed to kill %d\n", pid);
        }
    });
    if (s_kill_denied) {
        exit(EXIT_FATAL_KILL);
    }
    if (s_killed_count > 0) {
        printf("info: cleanly terminated %d existing server process(es)\n", s_killed_count);
        usleep(100000);
    }

    if (access(apk_path.c_str(), R_OK) == 0) {
        printf("info: use apk path from argv\n");
        fflush(stdout);
    }

    if (apk_path.empty()) {
        auto f = popen("pm path " PACKAGE_NAME, "r");
        if (f) {
            char line[PATH_MAX]{0};
            fgets(line, PATH_MAX, f);
            trim(line);
            if (strstr(line, "package:") == line) {
                apk_path = line + strlen("package:");
            }
            pclose(f);
        }
    }

    if (apk_path.empty()) {
        perrorf("fatal: can't get path of manager\n");
        exit(EXIT_FATAL_PM_PATH);
    }

    printf("info: apk path is %s\n", apk_path.c_str());
    if (access(apk_path.c_str(), R_OK) != 0) {
        perrorf("fatal: can't access manager %s\n", apk_path.c_str());
        exit(EXIT_FATAL_PM_PATH);
    }

    printf("info: starting server...\n");
    fflush(stdout);
    LOGD("start_server");
    start_server(apk_path.c_str(), SERVER_CLASS_PATH, SERVER_NAME);
}
