package moe.shizuku.manager.adb

import android.util.Log
import java.io.File
import java.io.IOException
import java.net.BindException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * mDNS 与已知经典端口都拿不到端口时的本机兜底。
 *
 * 数据来源只有 `/proc/net/tcp` 与 `/proc/net/tcp6` 的 socket 元数据（不读任何密钥文件），
 * 验证手段只有 [AdbHandshakeProbe] 的 ADB 握手头探测；连接目标固定 `127.0.0.1`。
 * 授权仍由 [AdbStarter] / [AdbClient] 按原有配对密钥流程完成 —— 这里不放宽任何授权检查。
 *
 * 流程：
 * 1. 解析 `/proc/net/tcp{,6}` 的 LISTEN 条目，按 uid / 绑定地址 / ephemeral 端口排序；
 *    只保留 shell(2000) / root(0) / system(1000) 的 wildcard 或回环监听；
 * 2. 逐个做 ADB 握手探测，第一个被验证为 ADB 的端口返回给调用方；
 * 3. 如果 `/proc` 不可读（真实 App 进程可能受 SELinux 限制）、没有候选，或候选都没通过
 *    探测，再做一次**有界**的最后兜底：用 [SWEEP_THREADS] 个线程对 ephemeral 端口做
 *    「bind 占用」扫描（只 bind 通配地址再立即关闭，不主动 connect 任何服务），再对已被
 *    占用的少量端口交给 [AdbHandshakeProbe] 验证 —— 不是 ADB 的不会进入 [AdbStarter]
 *    的 8 次重试。现场 API37 上 `/proc` 被 SELinux 拒绝，且 TCP connect 逐个扫描实测只有
 *    ~1k 端口/秒；bind 扫描 32 线程可达 ~10k 端口/秒，能在预算内覆盖整个 ephemeral 范围。
 *    sweep 预算 [SWEEP_BUDGET_MS] 毫秒，整个方法不超过 [LOCAL_FALLBACK_BUDGET_MS]；
 *    最多处理 [MAX_OPEN_SWEEP_PROBES] 个非 ADB 开放端口；不扫全网、不无限重试。
 *    结束日志记录 attempted / busy / remaining，现场可判断是否扫完。
 *
 * 只能在 IO 线程调用。
 */
object LocalAdbPortScanner {

    private const val TAG = "LocalAdbPortScanner"

    private const val PROC_TCP = "/proc/net/tcp"
    private const val PROC_TCP6 = "/proc/net/tcp6"

    /**
     * 整个兜底流程的时间上限（含最后等待在途线程的宽限）。
     *
     * mDNS 仍在并行等待 6 秒；本扫描随 mDNS 一起启动，11 秒预算覆盖「mDNS 超时后
     * 再等一会儿」的场景。mDNS 先成功时 [cancel] 会立刻叫停扫描，正常路径不受影响。
     */
    private const val LOCAL_FALLBACK_BUDGET_MS = 11_000L

    /** `/proc` 候选探测阶段的时间上限；给后面的 sweep 留出预算。 */
    private const val PROC_PROBE_BUDGET_MS = 1_200L

    /** 最后 ephemeral 扫描阶段的时间上限（实际还受 [LOCAL_FALLBACK_BUDGET_MS] 约束）。 */
    private const val SWEEP_BUDGET_MS = 10_500L

    private const val MAX_PROC_CANDIDATES = 4
    private const val PROBE_CONNECT_TIMEOUT_MS = 300
    private const val PROBE_READ_TIMEOUT_MS = 1_000

    /**
     * bind 扫描线程数。
     *
     * API37 模拟器实测：32 线程约 10k 端口/秒（4.5 秒预算可覆盖整个 32768..65535），
     * 16 线程约 6k/秒，64/128 线程反而因 2 vCPU 调度退化。128 线程的 connect 扫描
     * 3 秒只走到 1783 个端口，在真机上完全不可用，所以这里改为 bind 占用判定。
     */
    private const val SWEEP_THREADS = 32

    /** 已确认被占用的端口再做 ADB 握手验证时的读超时（更宽松，避免慢设备漏判）。 */
    private const val SWEEP_READ_TIMEOUT_MS = 1_000
    private const val MAX_OPEN_SWEEP_PROBES = 16

    /**
     * 从本机监听表（或最后兜底的 ephemeral 探测）找并验证一个 ADB 端口。
     *
     * @param excludePorts 已经试过的端口（例如经典端口回退的候选），不再重复扫描。
     * @param cancel 允许调用方在 mDNS 已经成功时叫停本兜底，避免继续占用 CPU/连接。
     * @return 已经通过 ADB 握手验证的端口；找不到返回 `null`。任何 IO / 解析错误都不会抛出。
     */
    fun findAdbPort(excludePorts: Set<Int> = emptySet(), cancel: AtomicBoolean? = null): Int? {
        val startedNanos = System.nanoTime()
        if (cancel?.get() == true) return null
        val overallDeadlineNanos = startedNanos + LOCAL_FALLBACK_BUDGET_MS * 1_000_000L
        val procDeadlineNanos = minOf(overallDeadlineNanos, startedNanos + PROC_PROBE_BUDGET_MS * 1_000_000L)

        val tcp = readProc(PROC_TCP)
        val tcp6 = readProc(PROC_TCP6)
        val listeners = ArrayList<ListeningSocket>()
        if (tcp != null) listeners.addAll(ProcNetTcp.parse(tcp, ipv6 = false))
        if (tcp6 != null) listeners.addAll(ProcNetTcp.parse(tcp6, ipv6 = true))
        val candidates = ProcNetTcp.rank(listeners, excludePorts)

        Log.i(
            TAG,
            "proc scan: tcpReadable=${tcp != null} tcp6Readable=${tcp6 != null} " +
                "listeners=${listeners.size} eligibleCandidates=${candidates.size}",
        )
        if (candidates.isNotEmpty()) {
            Log.i(TAG, "proc candidates: " + candidates.joinToString(prefix = "[", postfix = "]") { it.describe() })
        }

        val tried = HashSet<Int>(excludePorts)
        for ((index, candidate) in candidates.withIndex()) {
            if (cancel?.get() == true) return null
            if (index >= MAX_PROC_CANDIDATES) {
                Log.i(TAG, "proc candidate cap $MAX_PROC_CANDIDATES reached (${candidates.size} eligible)")
                break
            }
            val remainingMs = remainingMillis(procDeadlineNanos)
            if (remainingMs <= 0L) {
                Log.w(TAG, "proc probe budget exhausted after $index candidate(s)")
                break
            }
            tried.add(candidate.port)
            val result = AdbHandshakeProbe.probe(
                port = candidate.port,
                connectTimeoutMs = minOf(PROBE_CONNECT_TIMEOUT_MS.toLong(), remainingMs).toInt(),
                readTimeoutMs = minOf(PROBE_READ_TIMEOUT_MS.toLong(), remainingMs).toInt(),
            )
            Log.i(TAG, "probe ${candidate.describe()} -> $result")
            if (result.isAdb) {
                Log.i(TAG, "local ADB port found via proc: port=${candidate.port} kind=$result")
                return candidate.port
            }
        }

        if (cancel?.get() == true) return null
        val remainingForSweep = remainingMillis(overallDeadlineNanos)
        if (remainingForSweep <= 0L) {
            Log.w(TAG, "local ADB fallback budget exhausted before ephemeral sweep")
            return null
        }
        val sweepDeadlineNanos = minOf(
            overallDeadlineNanos,
            System.nanoTime() + minOf(SWEEP_BUDGET_MS, remainingForSweep) * 1_000_000L,
        )
        Log.w(
            TAG,
            "no verified ADB port from /proc (proc candidates tried=${tried.size - excludePorts.size}); " +
                "trying bounded loopback ephemeral sweep",
        )
        val sweepPort = sweepEphemeral(tried, sweepDeadlineNanos, cancel)
        if (sweepPort != null) return sweepPort

        Log.w(TAG, "local ADB port scan found nothing")
        return null
    }

    private fun readProc(path: String): String? {
        return try {
            val file = File(path)
            if (!file.canRead()) {
                Log.w(TAG, "$path is not readable (SELinux or kernel restriction?)")
                null
            } else {
                file.readText()
            }
        } catch (e: IOException) {
            Log.w(TAG, "failed to read $path: ${e.javaClass.simpleName}: ${e.message}")
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "not allowed to read $path: ${e.message}")
            null
        }
    }

    private fun remainingMillis(deadlineNanos: Long): Long =
        (deadlineNanos - System.nanoTime()) / 1_000_000L

    /**
     * 最后兜底：多线程 bind 占用扫描找本机 ephemeral 端口，再逐个做 ADB 握手验证。
     *
     * 只 bind 通配地址并立即关闭，不向未知服务发送任何数据；只有 bind 返回 EADDRINUSE
     * 的少量端口会进入 [AdbHandshakeProbe]（仍只连 `127.0.0.1` 并只发 CNXN 握手头）。
     * 只认 ADB 握手应答；任何结果都受 [deadlineNanos]、并发数、开放端口预算约束。
     * 结束日志包含 attempted / busy / remaining，现场可判断是否扫完。
     */
    private fun sweepEphemeral(
        excludePorts: Set<Int>,
        deadlineNanos: Long,
        cancel: AtomicBoolean?,
    ): Int? {
        val ports = ProcNetTcp.ephemeralSweepPorts(excludePorts)
        if (ports.isEmpty()) return null
        val total = ports.size
        val startedNanos = System.nanoTime()
        Log.i(
            TAG,
            "ephemeral sweep start: ports=$total range=${ProcNetTcp.SWEEP_RANGE.first}..${ProcNetTcp.SWEEP_RANGE.last} " +
                "threads=$SWEEP_THREADS mode=bind budgetMs=${remainingMillis(deadlineNanos)}",
        )

        val nextIndex = AtomicInteger(0)
        val attempted = AtomicInteger(0)
        val busy = AtomicInteger(0)
        val adbProbed = AtomicInteger(0)
        val foundPort = AtomicInteger(-1)
        val stop = AtomicBoolean(false)
        val budgetExhausted = AtomicBoolean(false)
        val openLimitReached = AtomicBoolean(false)
        val bindFailure = AtomicReference<Throwable?>(null)
        val done = CountDownLatch(SWEEP_THREADS)
        val cancelled = AtomicBoolean(false)

        val executor = Executors.newFixedThreadPool(SWEEP_THREADS) { runnable ->
            Thread(runnable, "adb-port-sweep").apply { isDaemon = true }
        }

        try {
            repeat(SWEEP_THREADS) {
                executor.submit(Runnable {
                    try {
                        while (!stop.get() && cancel?.get() != true) {
                            val remainingMs = remainingMillis(deadlineNanos)
                            if (remainingMs <= 0L) {
                                budgetExhausted.set(true)
                                stop.set(true)
                                break
                            }
                            val index = nextIndex.getAndIncrement()
                            if (index >= total) break
                            attempted.incrementAndGet()
                            val port = ports[index]
                            if (!isPortOccupied(port, bindFailure)) continue
                            busy.incrementAndGet()

                            val probeIndex = adbProbed.incrementAndGet()
                            if (probeIndex > MAX_OPEN_SWEEP_PROBES) {
                                // 超出握手探测预算只跳过该端口的探测，不能终止整个扫描线程，
                                // 否则遇到十几个被占用的本地端口兜底就提前失败了
                                openLimitReached.set(true)
                                continue
                            }
                            val probeRemainingMs = remainingMillis(deadlineNanos)
                            if (probeRemainingMs <= 0L) {
                                budgetExhausted.set(true)
                                stop.set(true)
                                break
                            }
                            val result = AdbHandshakeProbe.probe(
                                port = port,
                                connectTimeoutMs = minOf(PROBE_CONNECT_TIMEOUT_MS.toLong(), probeRemainingMs).toInt(),
                                readTimeoutMs = minOf(SWEEP_READ_TIMEOUT_MS.toLong(), probeRemainingMs).toInt(),
                            )
                            // 只对被占用的少量端口记一行（通常只有 adbd 或极少数本地服务，不会刷屏）。
                            Log.i(TAG, "ephemeral sweep busy port=$port -> $result")
                            if (result.isAdb) {
                                foundPort.compareAndSet(-1, port)
                                stop.set(true)
                                break
                            }
                        }
                    } finally {
                        done.countDown()
                    }
                })
            }

            // 主线程等待：扫描完成、找到 ADB、或到 deadline。即使某个线程正在做
            // 1s 的 ADB 握手验证，找到后也能立刻返回，不被其它线程拖住。
            while (foundPort.get() <= 0 && cancel?.get() != true) {
                val leftMs = remainingMillis(deadlineNanos)
                if (leftMs <= 0L) {
                    budgetExhausted.set(true)
                    stop.set(true)
                    break
                }
                if (done.await(minOf(leftMs, 25L), TimeUnit.MILLISECONDS)) break
            }
            if (cancel?.get() == true) cancelled.set(true)
            stop.set(true)
            // 给正在 bind 或刚完成握手的线程一个短暂宽限，让 attempted 等计数更准确。
            try {
                done.await(150L, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        } finally {
            stop.set(true)
            executor.shutdownNow()
        }

        val scanned = attempted.get().coerceAtMost(total)
        val found = foundPort.get()
        val complete = scanned >= total
        val elapsedMs = (System.nanoTime() - startedNanos) / 1_000_000L
        Log.i(
            TAG,
            "ephemeral sweep finished: found=${found > 0} attempted=$scanned/$total " +
                "busy=${busy.get()} adbProbed=${adbProbed.get()} " +
                "remaining=${total - scanned} complete=$complete budgetExhausted=${budgetExhausted.get()} " +
                "openLimitReached=${openLimitReached.get()} " +
                "cancelled=${cancelled.get()} bindError=${bindFailure.get()?.javaClass?.simpleName} " +
                "elapsedMs=$elapsedMs",
        )
        if (found > 0) {
            Log.i(
                TAG,
                "ephemeral sweep found ADB on port $found (attempted=$scanned/$total " +
                    "busy=${busy.get()} adbProbed=${adbProbed.get()})",
            )
        }
        return found.takeIf { it > 0 }
    }

    /**
     * 这个 ephemeral 端口是否已被某个监听者占用。
     *
     * 通过「能否以通配地址 bind 上」判断：bind 成功 = 没被占用（立即关闭）；EADDRINUSE
     * 才是占用。开启 SO_REUSEADDR 以忽略 TIME_WAIT 残留（否则随机端口范围内大量旧连接
     * 会被误当成监听者并触发无谓的 ADB 探测）；活动监听者仍会让 bind 失败。只扫描
     * >=32768 的端口，不会触发特权端口权限限制。普通异常只记录一次，不把失败当成占用。
     */
    private fun isPortOccupied(port: Int, failure: AtomicReference<Throwable?>): Boolean {
        val socket = ServerSocket()
        return try {
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(port), 1)
            false
        } catch (_: BindException) {
            true
        } catch (e: IOException) {
            failure.compareAndSet(null, e)
            false
        } catch (e: SecurityException) {
            failure.compareAndSet(null, e)
            false
        } finally {
            runCatching { socket.close() }
        }
    }
}
