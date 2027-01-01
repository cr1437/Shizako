package moe.shizuku.manager.dhizuku

import android.app.admin.DevicePolicyManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import moe.shizuku.manager.BuildConfig
import moe.shizuku.manager.utils.Logger.LOGGER
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/**
 * Dhizuku 协议服务端：让 Dhizuku-API 应用把 Shizako 当作 Device Owner 特权提供者。
 *
 * 客户端（Dhizuku-API）通过 ContentResolver.call("client") 拿到 [DhizukuBinder]，
 * 之后所有特权操作（remoteTransact / binderWrapper）都在 Shizako 进程内转发，
 * 系统服务看到的是 Shizako 的 uid —— Device Owner 特权由此生效。
 *
 * 协议实现为手写 onTransact，不依赖 Dhizuku-API 库（其 GPL 许可与
 * Shizako 的 Apache-2.0 不兼容）。
 */
class DhizukuProvider : ContentProvider() {

    private fun isDeviceOwnerActive(): Boolean {
        val context = context ?: return false
        // Kotlin 会先求值全部实参，不能依赖 canExposeDeviceOwner() 内部再判断 locked。
        // Provider 可能先于 Application.onCreate() 被 direct boot 唤起，此时
        // ShizukuSettings 还没初始化；提前返回既保证 fail closed，也避免空 prefs NPE。
        if (!DhizukuSettings.isUserUnlocked()) {
            LOGGER.w("Dhizuku: client call ignored (user locked)")
            return false
        }
        // 「Dhizuku 模式」开关关掉后这里必须一起拦：本 provider 是 exported 的，
        // 只在 UI 上隐藏入口属于「假关闭」—— 任意 Dhizuku-API 应用照样能 call 进来。
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        // Dhizuku 授权数据在 CE 存储中，解锁前禁止向任何调用方暴露 Device Owner Binder。
        return DhizukuBootPolicy.canExposeDeviceOwner(
            userUnlocked = DhizukuSettings.isUserUnlocked(),
            modeEnabled = DhizukuSettings.isModeEnabled(),
            deviceOwner = dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID),
        )
    }

    /**
     * Dhizuku 本地白名单。
     *
     * 不能复用 Shizuku 授权表：Dhizuku-API 客户端会先用 isPermissionGranted()
     * 决定是否拉起授权页。若把已有 Shizuku 授权当成 Dhizuku 授权，客户端会跳过
     * Dhizuku 授权，导致两种模式的权限边界混在一起（issue #21）。
     */
    private fun isCallerAuthorized(): Boolean {
        if (!DhizukuSettings.isUserUnlocked()) return false
        val callingUid = Binder.getCallingUid()
        val hasResolvablePackage =
            context?.packageManager?.getPackagesForUid(callingUid)?.isNotEmpty() == true
        return DhizukuAuthorizationPolicy.isCallerAuthorized(
            callerUid = callingUid,
            managerUid = android.os.Process.myUid(),
            callerHasResolvablePackage = hasResolvablePackage,
            dhizukuGranted = DhizukuSettings.isGranted(callingUid),
        )
    }

    private inner class DhizukuBinder : Binder() {

        override fun getInterfaceDescriptor(): String = DhizukuConstants.BINDER_DESCRIPTOR

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean =
            try {
                dispatchTransact(code, data, reply, flags)
            } catch (t: Throwable) {
                // 出问题时留一条能查的日志（客户端那边只会看到 binder 异常，
                // 用户也没有错误报告，至少 Shizako 的日志里要能看到 code 和调用方）。
                LOGGER.w(
                    "Dhizuku: transact code=$code uid=${Binder.getCallingUid()} failed: " +
                        "${t.javaClass.simpleName}: ${t.message}"
                )
                throw t
            }

        private fun dispatchTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == Binder.FIRST_CALL_TRANSACTION + 10) {
                // TRANSACT_CODE_REMOTE_BINDER：替客户端转发 transact。
                // 目标 binder 由客户端指定，若不做身份校验，任意应用都能借
                // Shizako 的 Device Owner 身份操作系统服务（confused-deputy）。
                data.enforceInterface(DhizukuConstants.REMOTE_BINDER_DESCRIPTOR)
                if (!isDeviceOwnerActive() || !isCallerAuthorized()) {
                    LOGGER.w("Dhizuku: remoteTransact rejected for uid=${Binder.getCallingUid()}")
                    // 抛给 Binder 框架而不是 return false：框架会把 SecurityException 写进
                    // reply，客户端拿到明确的安全异常（空回复/未知事务码会让调用方行为不定）。
                    throw SecurityException("Dhizuku: remoteTransact rejected")
                }
                val target = data.readStrongBinder() ?: return false
                val targetCode = data.readInt()
                val targetFlags = data.readInt()
                // 转发前必须把「转发头 + target/code/flags」之后的数据拷进一个**新的** Parcel：
                // 直接把原 Parcel 交给 target 时，target 的 enforceInterface 会先读到
                // com.rosan.dhizuku.server 这个转发头，于是抛 SecurityException ——
                // Dhizuku-API 应用通常没接这个异常，用户看到的就是「打开就闪退」。
                // 上游 DhizukuService.onTransact 也是 appendFrom 到新 Parcel 再转发的。
                val remoteData = Parcel.obtain()
                return try {
                    remoteData.appendFrom(data, data.dataPosition(), data.dataAvail())
                    target.transact(targetCode, remoteData, reply, targetFlags)
                } catch (t: Throwable) {
                    LOGGER.w("Dhizuku: remoteTransact failed (target code=$targetCode): ${t.message}")
                    throw t
                } finally {
                    remoteData.recycle()
                }
            }

            data.enforceInterface(DhizukuConstants.BINDER_DESCRIPTOR)
            when (code) {
                // int getVersionCode()
                Binder.FIRST_CALL_TRANSACTION + 0 -> {
                    reply?.writeNoException()
                    reply?.writeInt(DhizukuConstants.VERSION_CODE)
                    return true
                }

                // String getVersionName()
                Binder.FIRST_CALL_TRANSACTION + 1 -> {
                    reply?.writeNoException()
                    reply?.writeString(DhizukuConstants.VERSION_NAME)
                    return true
                }

                // boolean isPermissionGranted()
                Binder.FIRST_CALL_TRANSACTION + 2 -> {
                    reply?.writeNoException()
                    // 必须和特权事务用同一套门禁：模式关闭 / 不再是 DO 时，旧 binder 也不能
                    // 再报「已授权」，否则客户端会以为授权有效而跳过重新授权流程。
                    reply?.writeInt(if (isDeviceOwnerActive() && isCallerAuthorized()) 1 else 0)
                    return true
                }

                // IDhizukuRemoteProcess remoteProcess(String[] cmd, String[] env, String dir)
                Binder.FIRST_CALL_TRANSACTION + 11 -> {
                    reply?.writeNoException()
                    // 先鉴权再解析 Parcel：未授权调用方不能借构造的数组长度消耗服务端内存
                    if (!isDeviceOwnerActive() || !isCallerAuthorized()) {
                        reply?.writeStrongBinder(null)
                        return true
                    }
                    val cmd = data.createStringArray()
                    val env = data.createStringArray()
                    val dir = data.readString()
                    reply?.writeStrongBinder(startRemoteProcess(cmd, env, dir))
                    return true
                }

                // void bindUserService(connection, bundle) / unbindUserService(bundle)
                // / unbindUserServiceByConnection(connection, bundle)
                Binder.FIRST_CALL_TRANSACTION + 12,
                Binder.FIRST_CALL_TRANSACTION + 13,
                Binder.FIRST_CALL_TRANSACTION + 14 -> {
                    reply?.writeNoException()
                    return true
                }

                // String[] getDelegatedScopes(String packageName)
                Binder.FIRST_CALL_TRANSACTION + 15 -> {
                    reply?.writeNoException()
                    // 鉴权在读取参数之前完成
                    if (!isDeviceOwnerActive() || !isCallerAuthorized()) {
                        reply?.writeStringArray(null)
                        return true
                    }
                    val packageName = data.readString()
                    // 委派作用域是 API 26 才有的能力：Android 7.x 上调用会
                    // NoSuchMethodError（lint NewApi），这里直接回 null（等价于「没有委派」）。
                    val scopes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && packageName != null) {
                        dpm()?.getDelegatedScopes(DhizukuSettings.adminComponent, packageName)
                            ?.toTypedArray()
                    } else null
                    reply?.writeStringArray(scopes)
                    return true
                }

                // void setDelegatedScopes(String packageName, String[] scopes)
                Binder.FIRST_CALL_TRANSACTION + 16 -> {
                    reply?.writeNoException()
                    if (!isDeviceOwnerActive() || !isCallerAuthorized()) {
                        return true
                    }
                    val packageName = data.readString()
                    val scopes = data.createStringArray()
                    // 同 getDelegatedScopes：API < 26 无此系统能力，静默跳过而不是崩。
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        packageName != null && scopes != null
                    ) {
                        dpm()?.setDelegatedScopes(
                            DhizukuSettings.adminComponent,
                            packageName,
                            scopes.toList()
                        )
                    }
                    return true
                }
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    private fun dpm(): DevicePolicyManager? =
        context?.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager

    /**
     * 替已授权的 Dhizuku 客户端启动进程。进程跑在 Shizako 的 uid 下，
     * 只有已授权应用可以触发（否则任意应用都能借 Shizako 身份跑代码）。
     */
    private fun startRemoteProcess(cmd: Array<String>?, env: Array<String>?, dir: String?): IBinder? {
        if (cmd.isNullOrEmpty()) return null
        return try {
            val builder = ProcessBuilder(*cmd)
            env?.forEach { pair ->
                val i = pair.indexOf('=')
                if (i > 0) {
                    builder.environment()[pair.substring(0, i)] = pair.substring(i + 1)
                }
            }
            if (!dir.isNullOrEmpty()) builder.directory(File(dir))
            RemoteProcessBinder(builder.start())
        } catch (t: Throwable) {
            LOGGER.w("Dhizuku: remote process failed: ${t.message}")
            null
        }
    }

    /**
     * IDhizukuRemoteProcess 协议实现（code = FIRST_CALL_TRANSACTION + 0..7）：
     * - +0 getOutputStream() → 客户端往进程 stdin 写的 fd
     * - +1 getInputStream()  → 读进程 stdout 的 fd
     * - +2 getErrorStream()  → 读进程 stderr 的 fd
     * - +3 exitValue() / +4 destroy() / +5 alive() / +6 waitFor()
     * - +7 waitForTimeout(long, String)
     *
     * 进程 IO 通过 ParcelFileDescriptor 管道桥接：桥接线程（daemon）把
     * 管道一端的数据泵向进程流，进程退出后线程随流关闭自然结束。
     */
    private inner class RemoteProcessBinder(private val process: Process) : Binder() {

        override fun getInterfaceDescriptor(): String = "com.rosan.dhizuku.aidl.IDhizukuRemoteProcess"

        // createPipe() 返回 [read, write]
        private val stdinPipe = ParcelFileDescriptor.createPipe()
        private val stdoutPipe = ParcelFileDescriptor.createPipe()
        private val stderrPipe = ParcelFileDescriptor.createPipe()

        init {
            // 客户端写入 stdinPipe[1] → 桥接线程读出 → 进程 stdin。
            // 用 AutoClose 流包装 PFD：直接拿 pfd.fileDescriptor 包 FileInputStream 再 close()
            // 会提前关掉底层 fd，而 PFD 对象之后还会再关一次，可能命中已被复用的 fd 号。
            pump(ParcelFileDescriptor.AutoCloseInputStream(stdinPipe[0]), process.outputStream)
            // 进程 stdout → 桥接线程 → stdoutPipe[1]，客户端从 stdoutPipe[0] 读
            pump(process.inputStream, ParcelFileDescriptor.AutoCloseOutputStream(stdoutPipe[1]))
            pump(process.errorStream, ParcelFileDescriptor.AutoCloseOutputStream(stderrPipe[1]))
            // 本地 Binder 上 linkToDeath 不会在远端客户端死亡时触发（以前这段等于没写）。
            // 改为在首次把管道端 dup 给客户端后关闭服务端自己保存的那一截：
            // 客户端进程退出/关闭 fd 后，桥接线程立刻看到 EOF/EPIPE 并结束子进程，不再泄漏。
        }

        private fun pump(input: InputStream, output: OutputStream) {
            val thread = Thread {
                try {
                    input.copyTo(output)
                } catch (_: Throwable) {
                } finally {
                    runCatching { input.close() }
                    runCatching { output.close() }
                }
            }
            thread.isDaemon = true
            thread.start()
        }

        /**
         * 把管道端 dup 给客户端，随后关闭服务端这份原始 PFD。
         *
         * 关闭原始端后：客户端关闭它拿到的 dup（或进程退出）时，管道会真正 EOF/EPIPE，
         * 桥接线程结束并把子进程的对应流关掉；否则服务端一直握着一端，子进程 stdin
         * 永不 EOF、pump 线程永久阻塞。
         */
        private fun sendDupAndClose(reply: Parcel?, source: ParcelFileDescriptor) {
            if (reply == null) return
            runCatching {
                val dup = ParcelFileDescriptor.dup(source.fileDescriptor)
                dup.use { reply.writeParcelable(it, 0) }
            }
            runCatching { source.close() }
        }

        private val pipeLock = Any()
        private var stdinSent = false
        private var stdoutSent = false
        private var stderrSent = false

        // ---- java.lang.Process 的 API 24 兼容封装 ----
        // destroyForcibly() / isAlive() / waitFor(timeout, unit) 都是 API 26 才有的方法，
        // minSdk 24 的机型（Android 7.x）直接调用会 NoSuchMethodError（lint NewApi）。

        private fun Process.killCompat() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { destroyForcibly() }
            } else {
                runCatching { destroy() }
            }
        }

        private fun Process.isAliveCompat(): Boolean =
            try {
                exitValue()
                false
            } catch (_: IllegalThreadStateException) {
                true
            }

        private fun Process.awaitExitCompat(timeout: Long, unit: TimeUnit): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                return runCatching { waitFor(timeout, unit) }.getOrDefault(false)
            }
            val deadline = System.nanoTime() + unit.toNanos(timeout.coerceAtLeast(0L))
            while (true) {
                if (!isAliveCompat()) return true
                if (System.nanoTime() >= deadline) return false
                runCatching { Thread.sleep(20) }
            }
        }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            // 每个事务重新鉴权：binder 可能被转交，或调用方授权已被撤销 / 不再是 DO
            if (!isDeviceOwnerActive() || !isCallerAuthorized()) {
                throw SecurityException("Dhizuku: remote process rejected")
            }
            data.enforceInterface(getInterfaceDescriptor())
            when (code) {
                Binder.FIRST_CALL_TRANSACTION + 0 -> {
                    reply?.writeNoException()
                    synchronized(pipeLock) {
                        if (!stdinSent) {
                            stdinSent = true
                            sendDupAndClose(reply, stdinPipe[1])
                        } else {
                            reply?.writeParcelable(null, 0)
                        }
                    }
                    return true
                }

                Binder.FIRST_CALL_TRANSACTION + 1 -> {
                    reply?.writeNoException()
                    synchronized(pipeLock) {
                        if (!stdoutSent) {
                            stdoutSent = true
                            sendDupAndClose(reply, stdoutPipe[0])
                        } else {
                            reply?.writeParcelable(null, 0)
                        }
                    }
                    return true
                }

                Binder.FIRST_CALL_TRANSACTION + 2 -> {
                    reply?.writeNoException()
                    synchronized(pipeLock) {
                        if (!stderrSent) {
                            stderrSent = true
                            sendDupAndClose(reply, stderrPipe[0])
                        } else {
                            reply?.writeParcelable(null, 0)
                        }
                    }
                    return true
                }

                Binder.FIRST_CALL_TRANSACTION + 3 -> {
                    reply?.writeNoException()
                    reply?.writeInt(
                        runCatching { process.exitValue() }.getOrDefault(-1)
                    )
                    return true
                }

                Binder.FIRST_CALL_TRANSACTION + 4 -> {
                    reply?.writeNoException()
                    process.killCompat()
                    return true
                }

                Binder.FIRST_CALL_TRANSACTION + 5 -> {
                    reply?.writeNoException()
                    reply?.writeInt(if (process.isAliveCompat()) 1 else 0)
                    return true
                }

                Binder.FIRST_CALL_TRANSACTION + 6 -> {
                    reply?.writeNoException()
                    reply?.writeInt(runCatching { process.waitFor() }.getOrDefault(-1))
                    return true
                }

                Binder.FIRST_CALL_TRANSACTION + 7 -> {
                    reply?.writeNoException()
                    val timeout = data.readLong()
                    val unitName = data.readString()
                    val unit = runCatching { TimeUnit.valueOf(unitName?.uppercase() ?: "SECONDS") }
                        .getOrDefault(TimeUnit.SECONDS)
                    reply?.writeInt(
                        if (runCatching { process.awaitExitCompat(timeout, unit) }.getOrDefault(false)) 1 else 0
                    )
                    return true
                }
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    override fun onCreate(): Boolean {
        DhizukuSettings.initialize(requireNotNull(context))
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != DhizukuConstants.PROVIDER_METHOD_CLIENT) return null
        // 没开 Dhizuku 模式 / 不是 Device Owner 时不要给 binder：
        // 客户端拿到一个「什么都不能做」的 binder 会继续按已授权流程走，
        // 最后在特权调用上失败或空转；返回 null 它们会走「Dhizuku 不可用」分支。
        if (!isDeviceOwnerActive()) {
            LOGGER.w("Dhizuku: client call ignored (mode off or not device owner)")
            return null
        }
        val bundle = Bundle()
        bundle.putBinder(DhizukuConstants.PARAM_DHIZUKU_BINDER, DhizukuBinder())
        return bundle
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
