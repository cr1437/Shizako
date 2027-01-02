package moe.shizuku.manager.starter

import android.Manifest.permission.WRITE_SECURE_SETTINGS
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import moe.shizuku.manager.R
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.adb.AdbAuthPendingException
import moe.shizuku.manager.adb.AdbHandshakeProbe
import moe.shizuku.manager.adb.AdbMdns
import moe.shizuku.manager.adb.AdbStarter
import moe.shizuku.manager.adb.LocalAdbPortScanner
import moe.shizuku.manager.utils.EnvironmentUtils

/**
 * Shared service start logic, used by both [moe.shizuku.manager.receiver.BootCompleteReceiver]
 * and the quick settings tiles, so behavior never drifts between entry points.
 */
object ServiceStartHelper {

    private const val TAG = "ServiceStartHelper"

    /** 僵死恢复：adb_wifi_enabled 关→开之间保持关闭的时长（给系统真正停掉监听） */
    private const val FORCE_REFRESH_OFF_MS = 1_200L

    /** 僵死恢复：重新开启后等 adbd 起监听 + mDNS 注册的时长 */
    private const val FORCE_REFRESH_SETTLE_MS = 2_000L

    /**
     * Whether Shizako is able to enable wireless debugging by itself, so an
     * ADB (wireless debugging) start can be performed without user interaction.
     *
     * Requires Android 13+ (https://r.android.com/2128832) and the
     * WRITE_SECURE_SETTINGS permission, which the user grants once via
     * `adb shell pm grant com.churan.shizako android.permission.WRITE_SECURE_SETTINGS`.
     */
    @JvmStatic
    fun canAdbAutoStart(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return context.checkSelfPermission(WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Start the service with root, asynchronously.
     *
     * @param onFinished invoked with true if a root shell was obtained and the
     * start command was sent, false otherwise.
     */
    @JvmStatic
    fun startRoot(onFinished: ((Boolean) -> Unit)? = null) {
        CoroutineScope(Dispatchers.IO).launch {
            var ok = false
            val shell = Shell.getShell()
            Log.i(TAG, "startRoot shell status=${shell.status} root=${shell.isRoot}")
            if (shell.isRoot) {
                // 只看「有没有 root shell」是不够的：starter 自己失败时退出码同样非 0。
                // 而且**必须记下启动方式** —— 否则看门狗 / 开机自启 / 磁贴里的
                // `when (getLastLaunchMode())` 全部落空，服务死了不会被拉回来，
                // 用户只会看到「运行中」凭空变成「未运行」。
                val result = runCatching { Shell.cmd(Starter.internalCommand).exec() }.getOrNull()
                ok = result?.isSuccess == true
                Log.i(
                    TAG,
                    "startRoot result code=${result?.code} success=$ok out=${result?.out}"
                )
                if (ok) {
                    ShizukuSettings.setLastLaunchMode(ShizukuSettings.LaunchMethod.ROOT)
                }
            } else {
                Log.w(TAG, "startRoot skipped: root shell unavailable")
                Shell.getCachedShell()?.close()
            }
            onFinished?.invoke(ok)
        }
    }

    /**
     * Start the service through ADB, asynchronously.
     *
     * 顺序（照搬 Shevery 的 TCP 模式设计）：
     * 1. TCP 模式且 5555 还活着 → 直接本机连上，不需要任何网络；
     * 2. 尽力打开无线调试（需要 [canAdbAutoStart]），等 mDNS 报出端口；
     * 3. 交给 [AdbStarter] 连接启动 —— TCP 模式下会顺手切到 5555 并关掉无线调试。
     * 4. 无线调试已开启时，mDNS、已知经典端口、本机端口兜底并发进行，谁先拿到经过验证的
     *    端口谁获胜；mDNS 6 秒超时后本机扫描还能继续（最长约 11.5 秒总等待）。
     *    `/proc/net/tcp{,6}` 可能被真实 App 域的 SELinux 拒绝，因此还有 bind 占用扫描 +
     *    ADB 握手验证的最后兜底。详见 [LocalAdbPortScanner]。
     *
     * Android 10 及以下没有无线调试，只能走 ① TCP 直连；Android 11~12 会在 ② 让步
     * （拿不到 WRITE_SECURE_SETTINGS 自动开无线调试），直接走「无线调试已开 + 已配对」
     * 的 mDNS 连接 —— 所以这里**不能**按 Android 13 一刀切地 return，否则 11/12 上
     * 用户点了「启动服务」会毫无反应。
     *
     * @param onFinished always invoked once the attempt is over (success is
     * reported separately by the binder received listeners).
     */
    @JvmStatic
    fun startAdb(context: Context, onFinished: (() -> Unit)? = null) {
        val appContext = context.applicationContext
        val cr = appContext.contentResolver
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // ① TCP 模式且 5555 还活着：直接本机连上——断网也能启动（照搬 Shevery 的 TCP 模式设计）
                if (ShizukuSettings.isTcpMode() && EnvironmentUtils.isAdbPortLive(AdbStarter.TCP_MODE_PORT)) {
                    try {
                        AdbStarter.start("127.0.0.1", AdbStarter.TCP_MODE_PORT, appContext)
                        return@launch
                    } catch (e: AdbAuthPendingException) {
                        notifyAuthPending(appContext)
                        return@launch
                    } catch (_: Throwable) {
                        // TCP 直连失败：继续走无线调试路径兜底（比如 adbd 状态不稳的时候）
                    }
                }

                // 无线调试（mDNS `_adb-tls-connect._tcp`）是 Android 11 才有的能力。
                // Android 10 及以下仍可走已经监听的经典 ADB TCP 端口。
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    val livePort = resolveFallbackPort()
                    if (livePort > 0) {
                        try {
                            AdbStarter.start("127.0.0.1", livePort, appContext)
                        } catch (e: AdbAuthPendingException) {
                            notifyAuthPending(appContext)
                        } catch (e: Throwable) {
                            Log.w(TAG, "ADB start failed on classic port $livePort", e)
                        }
                    } else {
                        Log.w(TAG, "No classic ADB TCP port is listening")
                    }
                    return@launch
                }

                // ② 自动开无线调试需要 WRITE_SECURE_SETTINGS；没有权限时不要写系统设置
                // （配对流程里无线调试本来就是开着的，直接连就行）
                if (canAdbAutoStart(appContext)) {
                    runCatching {
                        Settings.Global.putInt(cr, "adb_wifi_enabled", 1)
                        Settings.Global.putInt(cr, Settings.Global.ADB_ENABLED, 1)
                        Settings.Global.putLong(cr, "adb_allowed_connection_time", 0L)
                    }
                }

                var port = -1

                val wirelessEnabled = runCatching {
                    Settings.Global.getInt(cr, "adb_wifi_enabled", 0) == 1
                }.getOrDefault(false)

                if (wirelessEnabled) {
                    // ③ mDNS / 经典端口 / 本机兜底并发找端口。为什么并发：NsdManager 在
                    // Android 17 上可能一直不回调或解析到旧端口（issue #34），而 /proc
                    // 在真实 App 域又被 SELinux 拒绝；串行等待会把 mDNS 6 秒白白耗掉，
                    // 后续本机扫描来不及完成。现在 mDNS 成功会立即 cancel 本机扫描。
                    port = raceForWirelessPort(appContext)
                }

                // ③½ 「设置里显示已开启、但实际没有任何 ADB TLS 监听」的僵死恢复
                //    （参考 Shizuku PR #2853 的做法）：
                //    重启后系统可能先报 adb_wifi_enabled=1 而 adbd 的无线监听还没起来 /
                //    端口已失效；Wi-Fi 切换后旧监听同样会死掉。这时直接把开关再写 1 是
                //    无操作 —— 必须先写 0 再写 1，强制 adbd 重启无线 TLS 监听并重新
                //    注册 mDNS，端口发现才有东西可找。
                //    只在「开了无线调试却一个端口都没找到」时触发，正常启动路径
                //    不多付这段等待，也不影响正在工作的连接。
                if (port <= 0 && wirelessEnabled && canAdbAutoStart(appContext)) {
                    Log.i(TAG, "wireless debugging is enabled but no live ADB port; forcing refresh")
                    runCatching {
                        Settings.Global.putInt(cr, "adb_wifi_enabled", 0)
                        delay(FORCE_REFRESH_OFF_MS)
                        Settings.Global.putInt(cr, "adb_wifi_enabled", 1)
                        Settings.Global.putInt(cr, Settings.Global.ADB_ENABLED, 1)
                        Settings.Global.putLong(cr, "adb_allowed_connection_time", 0L)
                    }
                    // adbd 重启监听 + mDNS 重新注册需要一点时间
                    delay(FORCE_REFRESH_SETTLE_MS)
                    port = raceForWirelessPort(appContext)
                }

                // ④ 无线调试没开时仍保留旧兜底：先找活着的经典端口，再找本机监听端口。
                //
                //    mDNS 走组播，任何「防泄漏」策略都能把它掐掉 —— GrapheneOS 开着 VPN 时
                //    组播不会进 App，华为 / 鸿蒙部分机型同样拦；系统不给 WRITE_SECURE_SETTINGS
                //    时无线调试也开不起来。以前这几种情况都是静默 return（点了没反应），
                //    现在至少还能连上 adbd 已经监听的端口。
                //
                //    Android 17 / Pixel 9a（issue #34）上 NsdManager 根本解析不到端口，
                //    但 adbd 的随机 TLS 端口确实在 /proc/net/tcp6 里 LISTEN。所以已知的
                //    系统属性 / 上次端口 / 5555 都没结果时，还要看本机监听表。
                if (port <= 0 && !wirelessEnabled) {
                    port = resolveFallbackPort()
                }

                if (port > 0) {
                    try {
                        AdbStarter.start("127.0.0.1", port, appContext)
                    } catch (e: AdbAuthPendingException) {
                        notifyAuthPending(appContext)
                    } catch (e: Throwable) {
                        // 以前这里把异常整个吞掉：用户只看到「点了没反应」。
                        // 至少要让现场日志能定位到是哪一步、哪个端口失败的。
                        Log.w(TAG, "ADB start failed on port $port", e)
                    }
                } else {
                    Log.w(
                        TAG,
                        "no usable ADB port (wifi debugging disabled, mDNS blocked, " +
                            "and no verified local ADB listener)",
                    )
                }
            } finally {
                onFinished?.invoke()
            }
        }
    }

    /**
     * 无线调试已开启时的端口发现竞速：NsdManager mDNS、经典端口、本机扫描三路同时进行。
     *
     * - mDNS 保留 6 秒等待（adbd 刚重启/刚配对后注册有短暂空窗；Android 11~13 同时只允许
     *   一个 resolve）；mDNS 成功后立刻把本机扫描的 [AtomicBoolean] cancel 掉。
     * - 本机扫描延后 300ms 再启动：正常 mDNS 通常几百毫秒内就成功，不必白建 32 个线程；
     *   mDNS 失败时这点延迟可以忽略。扫描总预算 11 秒，整体等待上限 11.5 秒。
     * - 只有通过 ADB 握手探测的端口才会被返回；最终仍交 [AdbStarter] 做 TLS 与配对密钥校验。
     */
    private suspend fun raceForWirelessPort(appContext: Context): Int = coroutineScope {
        val tried = runCatching { EnvironmentUtils.getClassicAdbPortCandidates().toSet() }
            .getOrDefault(emptySet())
        val cancelLocal = AtomicBoolean(false)
        val classicPort = CompletableDeferred<Int>()
        val localPort = CompletableDeferred<Int>()
        val mdnsPort = CompletableDeferred<Int>()
        val discovered = CompletableDeferred<Int>()

        val adbMdns = AdbMdns(appContext, AdbMdns.TLS_CONNECT) { p ->
            if (p > 0) discovered.complete(p)
        }

        val classicJob = launch(Dispatchers.IO) {
            val classic = runCatching { EnvironmentUtils.getLiveAdbTcpPort() }.getOrDefault(-1)
            if (classic > 0) {
                // 只连得上不算数：必须是 ADB 握手头，否则本地别的服务占着 5555 会被误选
                if (AdbHandshakeProbe.probe(classic).isAdb) {
                    Log.i(TAG, "classic live ADB port $classic")
                    classicPort.complete(classic)
                } else {
                    Log.i(TAG, "classic port $classic is live but not ADB, ignoring")
                }
            }
        }
        val localJob = launch(Dispatchers.IO) {
            // 给常见的好路径（mDNS 几百毫秒成功）让路，避免正常启动时也起扫描线程。
            delay(300L)
            if (cancelLocal.get()) return@launch
            val local = runCatching {
                LocalAdbPortScanner.findAdbPort(excludePorts = tried, cancel = cancelLocal)
            }.onFailure {
                Log.w(TAG, "local ADB port scan failed", it)
            }.getOrNull()
            if (local != null && local > 0) {
                Log.i(TAG, "local fallback ADB port $local")
                localPort.complete(local)
            }
        }
        adbMdns.start()
        val mdnsJob = launch {
            try {
                val p = withTimeout(6_000L) { discovered.await() }
                if (p > 0) {
                    Log.i(TAG, "mDNS ADB port $p")
                    mdnsPort.complete(p)
                }
            } catch (_: TimeoutCancellationException) {
                Log.w(TAG, "mDNS discovery of " + AdbMdns.TLS_CONNECT + " timed out")
            } finally {
                adbMdns.stop()
            }
        }

        var winner = -1
        try {
            winner = withTimeoutOrNull(11_500L) {
                select<Int> {
                    classicPort.onAwait { it }
                    localPort.onAwait { it }
                    mdnsPort.onAwait { it }
                }
            } ?: -1
        } finally {
            cancelLocal.set(true)
            adbMdns.stop()
            classicJob.cancel()
            localJob.cancel()
            mdnsJob.cancel()
        }
        if (winner > 0) Log.i(TAG, "ADB port selected: $winner")
        winner
    }

    /**
     * mDNS 没拿到端口时的本机回退，按以下顺序尝试：
     * 1. 「已知」经典端口（系统属性 > 上次启动端口 > 5555）—— 保留原来的行为；
     * 2. 本机监听表 `/proc/net/tcp{,6}` 里经 ADB 握手验证过的端口；若监听表不可读
     *    （真实 App 进程可能受 SELinux 限制），扫描器还会在回环 ephemeral 范围做
     *    有界探测。详见 [LocalAdbPortScanner.findAdbPort]。
     *
     * 两个步骤都是阻塞 socket / 文件 IO，必须在 IO 线程调用（这里显式切到
     * [Dispatchers.IO]）。扫描器内部把附加延迟限制在约 11 秒以内。
     */
    private suspend fun resolveFallbackPort(): Int = withContext(Dispatchers.IO) {
        val classic = runCatching { EnvironmentUtils.getLiveAdbTcpPort() }.getOrDefault(-1)
        if (classic > 0) {
            Log.i(TAG, "falling back to live ADB port $classic")
            return@withContext classic
        }

        val tried = runCatching { EnvironmentUtils.getClassicAdbPortCandidates().toSet() }
            .getOrDefault(emptySet<Int>())
        val local = runCatching {
            LocalAdbPortScanner.findAdbPort(excludePorts = tried)
        }.onFailure {
            Log.w(TAG, "local ADB port scan failed", it)
        }.getOrNull()

        if (local != null) {
            Log.i(TAG, "falling back to local ADB listener port $local")
            local
        } else {
            -1
        }
    }

    /** 密钥还没被 adbd 信任时的统一提示（设备上可能有确认框，或需要重新配对）。 */
    private fun notifyAuthPending(context: Context) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, R.string.adb_pair_required, Toast.LENGTH_LONG).show()
        }
    }
}
