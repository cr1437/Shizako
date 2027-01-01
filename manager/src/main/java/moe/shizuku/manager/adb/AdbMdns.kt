package moe.shizuku.manager.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.lifecycle.Observer
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * mDNS 发现无线调试的端口（连接端口 / 配对端口）。
 *
 * 基于上游实现，吸收 Shevery 的健壮性修复：
 * 1. Android 11~13 的 NsdManager 同一时刻只能 resolve 一个服务 —— 用队列逐个来，
 *    并发 resolve 在部分 ROM 上会丢回调甚至直接崩；
 * 2. 回调线程不确定 —— 队列读写上锁，防止竞态；
 * 3. 端口必须先确认真的有人在监听（adbd），再上报给观察者。
 */
@RequiresApi(Build.VERSION_CODES.R)
class AdbMdns(
    context: Context, private val serviceType: String,
    private val observer: Observer<Int>
) {

    @Volatile
    private var registered = false

    @Volatile
    private var running = false

    @Volatile
    private var serviceName: String? = null

    private val listener = DiscoveryListener(this)
    private val nsdManager: NsdManager = context.getSystemService(NsdManager::class.java)

    // resolve 队列是进程级的（见 companion）：同一时刻全进程只能有一个 resolve 在途

    fun start() {
        if (running) return
        running = true
        try {
            nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start service discovery", e)
            running = false
        }
    }

    fun stop() {
        if (!running) return
        running = false
        // 清掉未完成的 resolve，别让孤儿回调再触发新的
        synchronized(resolveLock) {
            resolveQueue.removeAll { it.first === this }
            if (pendingOwner === this) {
                pendingResolve = null
                pendingOwner = null
                startNextResolveLocked()
            }
        }
        try {
            nsdManager.stopServiceDiscovery(listener)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to stop service discovery: ${e.message}")
        }
    }

    private fun onDiscoveryStart() {
        registered = true
    }

    private fun onDiscoveryStop() {
        registered = false
    }

    private fun onServiceFound(info: NsdServiceInfo) {
        // synchronized 防止与 drainResolveQueue 的竞态（回调可能来自不同线程）
        synchronized(resolveLock) {
            if (pendingResolve == null) {
                pendingResolve = info
                pendingOwner = this
                try {
                    nsdManager.resolveService(info, ResolveListener(this))
                } catch (t: Throwable) {
                    Log.w(TAG, "resolveService failed: ${t.message}")
                    pendingResolve = null
                    pendingOwner = null
                    startNextResolveLocked()
                }
            } else {
                resolveQueue.addLast(this to info)
            }
        }
    }

    private fun onServiceLost(info: NsdServiceInfo) {
        if (info.serviceName == serviceName) observer.onChanged(-1)
    }

    private fun onServiceResolved(resolvedService: NsdServiceInfo) {
        // 端口必须真的有人在监听（adbd 起来后才会 bind），再上报
        val listening = running && isPortInUse(resolvedService.port)
        // 每次解析都记一行：现场排查时要能分辨「根本没解析出新端口」和
        // 「解析到了但探测没过」—— 这两种情况的修法完全不同。
        Log.i(
            TAG,
            "resolved type=$serviceType name=${resolvedService.serviceName} port=${resolvedService.port} listening=$listening",
        )
        if (listening) {
            serviceName = resolvedService.serviceName
            observer.onChanged(resolvedService.port)
        }
        drainResolveQueue()
    }

    private fun onResolveFailed() {
        drainResolveQueue()
    }

    private fun drainResolveQueue() {
        synchronized(resolveLock) {
            pendingResolve = null
            pendingOwner = null
            startNextResolveLocked()
        }
    }

    // 端口被占用 = bind 失败 = adbd 在监听；能 bind 上说明还没人起来。
    private fun isPortInUse(port: Int): Boolean = try {
        ServerSocket().use {
            it.bind(InetSocketAddress("127.0.0.1", port), 1)
            false
        }
    } catch (e: IOException) {
        true
    } catch (e: SecurityException) {
        // 部分新系统对回环 bind 有额外限制：宁可放行，也别把正常服务丢掉。
        Log.w(TAG, "SecurityException checking port $port: ${e.message}")
        true
    }

    internal class DiscoveryListener(private val adbMdns: AdbMdns) : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {
            Log.v(TAG, "onDiscoveryStarted: $serviceType")

            adbMdns.onDiscoveryStart()
        }

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.v(TAG, "onStartDiscoveryFailed: $serviceType, $errorCode")
        }

        override fun onDiscoveryStopped(serviceType: String) {
            Log.v(TAG, "onDiscoveryStopped: $serviceType")

            adbMdns.onDiscoveryStop()
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.v(TAG, "onStopDiscoveryFailed: $serviceType, $errorCode")
        }

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            Log.v(TAG, "onServiceFound: ${serviceInfo.serviceName}")

            adbMdns.onServiceFound(serviceInfo)
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
            Log.v(TAG, "onServiceLost: ${serviceInfo.serviceName}")

            adbMdns.onServiceLost(serviceInfo)
        }
    }

    internal class ResolveListener(private val adbMdns: AdbMdns) : NsdManager.ResolveListener {
        override fun onResolveFailed(nsdServiceInfo: NsdServiceInfo, i: Int) {
            Log.w(TAG, "onResolveFailed: ${nsdServiceInfo.serviceName}, code=$i")
            adbMdns.onResolveFailed()
        }

        override fun onServiceResolved(nsdServiceInfo: NsdServiceInfo) {
            adbMdns.onServiceResolved(nsdServiceInfo)
        }
    }

    companion object {
        const val TLS_CONNECT = "_adb-tls-connect._tcp"
        const val TLS_PAIRING = "_adb-tls-pairing._tcp"
        const val TAG = "AdbMdns"

        // Android 11~13 同一时刻只能有一个 resolve 在途；这个限制是进程级的，
        // 配对页会同时创建 TLS_PAIRING / TLS_CONNECT 两个实例，必须共用一个队列。
        private val resolveLock = Any()
        private var pendingResolve: NsdServiceInfo? = null
        private var pendingOwner: AdbMdns? = null
        private val resolveQueue = ArrayDeque<Pair<AdbMdns, NsdServiceInfo>>()

        /** 调用前必须持有 [resolveLock]。启动下一个仍处于 running 的实例的 resolve。 */
        private fun startNextResolveLocked() {
            while (true) {
                val next = resolveQueue.removeFirstOrNull() ?: return
                val owner = next.first
                if (!owner.running) continue
                pendingResolve = next.second
                pendingOwner = owner
                try {
                    owner.nsdManager.resolveService(next.second, ResolveListener(owner))
                    return
                } catch (t: Throwable) {
                    Log.w(TAG, "resolveService failed: ${t.message}")
                    pendingResolve = null
                    pendingOwner = null
                }
            }
        }

        /**
         * 这个端口上现在还有人在监听吗。
         *
         * 用「能不能 bind 上去」来反推：bind 成功 = 没人监听 = false；
         * EADDRINUSE = 有人监听 = true。与 [isPortInUse] 同一套判定，另外暴露给
         * 配对对话框做「配对服务是否还活着」的轮询 —— 现场日志证明这很有必要：
         * mDNS 报出端口时服务确实在，用户输完配对码再点配对时它已经停了，
         * 表现为连接被拒，而界面还在让用户一遍遍重试同一个死端口。
         */
        fun isListening(port: Int): Boolean = try {
            java.net.ServerSocket().use {
                it.bind(java.net.InetSocketAddress("127.0.0.1", port), 1)
                false
            }
        } catch (e: java.io.IOException) {
            true
        } catch (e: SecurityException) {
            // 部分新系统限制回环 bind：宁可当作「还活着」，也别误报服务已停
            true
        }
    }
}