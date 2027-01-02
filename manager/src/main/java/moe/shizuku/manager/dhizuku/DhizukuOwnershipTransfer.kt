package moe.shizuku.manager.dhizuku

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.IInterface
import android.os.Looper
import android.os.Parcel
import android.os.PersistableBundle
import android.os.SystemClock
import androidx.annotation.StringRes
import moe.shizuku.manager.BuildConfig
import moe.shizuku.manager.R
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.utils.Logger.LOGGER
import org.xmlpull.v1.XmlPullParser
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import rikka.shizuku.SystemServiceHelper

/** 当前设备上由其它应用持有、且提供 Dhizuku 服务的 Device Owner。 */
data class ExternalDhizukuOwner(
    val component: ComponentName,
    val packageName: String,
    val label: String,
)

/**
 * 可接收 Device Owner 的候选应用：已安装的 Device Admin，且其 device_admin XML 声明了
 * `<support-transfer-ownership />`。
 */
data class DhizukuTransferTarget(
    val component: ComponentName,
    val packageName: String,
    val label: String,
)

sealed interface DhizukuTransferResult {
    data object Success : DhizukuTransferResult

    data class Failure(
        val reason: Reason,
        val detail: String? = null,
    ) : DhizukuTransferResult {
        enum class Reason {
            UNSUPPORTED_ANDROID,
            NO_EXTERNAL_OWNER,
            PROVIDER_UNAVAILABLE,
            PERMISSION_DENIED,
            PERMISSION_UNAVAILABLE,
            TRANSFER_REJECTED,
            TRANSFER_FAILED,
            NOT_DEVICE_OWNER,
            TARGET_UNAVAILABLE,
        }
    }
}

/**
 * 通过 Dhizuku 协议接管一个已经激活的 Device Owner。
 *
 * 调用链与 Dhizuku-API 一致：向当前 owner 的 Provider 请求 IDhizuku Binder，经用户授权后
 * 把系统 IDevicePolicyManager Binder 交给 owner 代调用。Android 系统看到的是旧 owner
 * 的 UID，因此 transferOwnership() 是系统允许的所有权迁移，而不是本地伪造状态。
 */
object DhizukuOwnershipTransfer {

    private const val DHIZUKU_BINDER_DESCRIPTOR = "com.rosan.dhizuku.aidl.IDhizuku"
    private const val DHIZUKU_REMOTE_BINDER_DESCRIPTOR = "com.rosan.dhizuku.server"
    private const val DHIZUKU_CLIENT_DESCRIPTOR = "com.rosan.dhizuku.aidl.IDhizukuClient"
    private const val DHIZUKU_PERMISSION_LISTENER_DESCRIPTOR =
        "com.rosan.dhizuku.aidl.IDhizukuRequestPermissionListener"
    private const val DEVICE_POLICY_DESCRIPTOR = "android.app.admin.IDevicePolicyManager"
    private const val PROVIDER_METHOD_CLIENT = "client"
    private const val META_DEVICE_ADMIN = "android.app.device_admin"
    private const val TAG_SUPPORT_TRANSFER_OWNERSHIP = "support-transfer-ownership"
    private const val EXTRA_CLIENT = "client"
    private const val PARAM_DHIZUKU_BINDER = "dhizuku_binder"
    private const val PARAM_CLIENT_UID = "uid"
    private const val PARAM_PERMISSION_LISTENER = "request_permission_binder"
    private const val TRANSACT_GET_VERSION = Binder.FIRST_CALL_TRANSACTION
    private const val TRANSACT_IS_PERMISSION_GRANTED = Binder.FIRST_CALL_TRANSACTION + 2
    private const val TRANSACT_REMOTE_BINDER = Binder.FIRST_CALL_TRANSACTION + 10
    private const val CLIENT_VERSION_CODE = 1
    private const val PERMISSION_TIMEOUT_SECONDS = 60L
    private const val TRANSFER_TIMEOUT_MS = 15_000L
    private const val TRANSFER_POLL_INTERVAL_MS = 100L

    /**
     * 只接受“当前真实 Device Owner”的包，并确认其 Provider 确实解析到同一包。
     * 不从包名列表或缓存里猜测候选，避免把普通应用误当成特权服务。
     */
    fun findExternalDeviceOwner(context: Context): ExternalDhizukuOwner? {
        val appContext = context.applicationContext ?: context
        val dpm = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return null
        val packageManager = appContext.packageManager

        return runCatching {
            dpm.activeAdmins.orEmpty().firstNotNullOfOrNull { component ->
                runCatching {
                    val packageName = component.packageName
                    if (
                        packageName == BuildConfig.APPLICATION_ID ||
                        !dpm.isDeviceOwnerApp(packageName) ||
                        !hasDhizukuProvider(packageManager, packageName)
                    ) {
                        null
                    } else {
                        val info = packageManager.getApplicationInfo(packageName, 0)
                        val label = runCatching {
                            packageManager.getApplicationLabel(info).toString()
                        }.getOrDefault(packageName)
                        ExternalDhizukuOwner(component, packageName, label)
                    }
                }.getOrNull()
            }
        }.onFailure {
            LOGGER.w("Dhizuku: failed to discover external owner: ${it.javaClass.simpleName}")
        }.getOrNull()
    }

    fun transfer(
        context: Context,
        owner: ExternalDhizukuOwner? = findExternalDeviceOwner(context),
    ): DhizukuTransferResult {
        val appContext = context.applicationContext ?: context
        return runCatching {
            transferInternal(appContext, owner)
        }.getOrElse { t ->
            val cause = if (t is InvocationTargetException) t.targetException else t
            failure(
                DhizukuTransferResult.Failure.Reason.TRANSFER_FAILED,
                cause.message ?: cause.javaClass.simpleName,
            )
        }
    }

    private fun transferInternal(
        appContext: Context,
        owner: ExternalDhizukuOwner?,
    ): DhizukuTransferResult {
        if (!DhizukuTransferPolicy.canAttemptTransfer(
                Build.VERSION.SDK_INT,
                BuildConfig.APPLICATION_ID,
                owner?.packageName,
            )
        ) {
            return failure(
                if (Build.VERSION.SDK_INT < DhizukuTransferPolicy.MIN_API_LEVEL) {
                    DhizukuTransferResult.Failure.Reason.UNSUPPORTED_ANDROID
                } else {
                    DhizukuTransferResult.Failure.Reason.NO_EXTERNAL_OWNER
                }
            )
        }
        val externalOwner = requireNotNull(owner)
        val dpm = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return failure(DhizukuTransferResult.Failure.Reason.TRANSFER_FAILED, "DPM unavailable")

        if (dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID)) {
            return DhizukuTransferResult.Success
        }
        // 发现到调用之间状态可能已变化；旧所有者必须仍然真实持有 DO。
        if (
            !dpm.isDeviceOwnerApp(externalOwner.packageName) ||
            !hasDhizukuProvider(appContext.packageManager, externalOwner.packageName)
        ) {
            return failure(DhizukuTransferResult.Failure.Reason.NO_EXTERNAL_OWNER)
        }

        val connection = connect(appContext, externalOwner.packageName)
            ?: return failure(DhizukuTransferResult.Failure.Reason.PROVIDER_UNAVAILABLE)
        val remote = connection.remote

        if (!isPermissionGranted(remote)) {
            when (requestPermission(appContext, externalOwner)) {
                PermissionRequestResult.GRANTED -> Unit
                PermissionRequestResult.DENIED ->
                    return failure(DhizukuTransferResult.Failure.Reason.PERMISSION_DENIED)
                PermissionRequestResult.UNAVAILABLE ->
                    return failure(DhizukuTransferResult.Failure.Reason.PERMISSION_UNAVAILABLE)
                PermissionRequestResult.TIMEOUT ->
                    return failure(DhizukuTransferResult.Failure.Reason.PERMISSION_UNAVAILABLE)
            }
        }

        val policyBinder = SystemServiceHelper.getSystemService("device_policy")
            ?: return failure(
                DhizukuTransferResult.Failure.Reason.TRANSFER_FAILED,
                "device_policy unavailable",
            )
        return try {
            invokeRemoteTransfer(
                policyBinder = policyBinder,
                dhizukuBinder = remote,
                owner = externalOwner,
            )
            LOGGER.i(
                "Dhizuku: requested ownership transfer from ${externalOwner.packageName} " +
                    "to ${BuildConfig.APPLICATION_ID}"
            )
            awaitTransfer(dpm, externalOwner.packageName)
        } catch (t: Throwable) {
            val cause = if (t is InvocationTargetException) t.targetException else t
            LOGGER.w(
                "Dhizuku: ownership transfer failed from ${externalOwner.packageName}: " +
                    "${cause.javaClass.simpleName}: ${cause.message}"
            )
            val rejectionReason = if (
                runCatching { dpm.isDeviceOwnerApp(externalOwner.packageName) }.getOrDefault(false) &&
                runCatching { dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID) }.getOrDefault(false)
                    .not()
            ) {
                DhizukuTransferResult.Failure.Reason.TRANSFER_REJECTED
            } else {
                DhizukuTransferResult.Failure.Reason.TRANSFER_FAILED
            }
            failure(
                rejectionReason,
                cause.message ?: cause.javaClass.simpleName,
            )
        } finally {
            // 显式保持本地 client binder 到远端事务结束。
            connection.client.pingBinder()
        }
    }

    // ================= 转出：Shizako（作为 DO）→ 其它应用 =================

    /**
     * 列出可接收 Device Owner 的应用：已安装的 Device Admin（exported 且受
     * `BIND_DEVICE_ADMIN` 保护、带 `android.app.device_admin` meta-data），其 device_admin
     * XML 声明了 `<support-transfer-ownership />`；排除 Shizako 自己。
     */
    fun findTransferTargets(context: Context): List<DhizukuTransferTarget> {
        val appContext = context.applicationContext ?: context
        val pm = appContext.packageManager
        val intent = Intent(DeviceAdminReceiver.ACTION_DEVICE_ADMIN_ENABLED)
        val receivers = runCatching {
            pm.queryBroadcastReceivers(intent, PackageManager.GET_META_DATA)
        }.getOrNull().orEmpty()
        val out = ArrayList<DhizukuTransferTarget>()
        val seen = HashSet<String>()
        for (resolveInfo in receivers) {
            val info = resolveInfo.activityInfo ?: continue
            val packageName = info.packageName ?: continue
            if (packageName == BuildConfig.APPLICATION_ID) continue
            if (info.permission != android.Manifest.permission.BIND_DEVICE_ADMIN) continue
            val adminRes = info.metaData?.getInt(META_DEVICE_ADMIN, 0) ?: 0
            if (adminRes == 0) continue
            if (!declaresTransferOwnership(pm, packageName, adminRes)) continue
            if (!seen.add("$packageName/${info.name}")) continue
            val label = runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
            }.getOrDefault(packageName)
            out.add(
                DhizukuTransferTarget(
                    component = ComponentName(packageName, info.name),
                    packageName = packageName,
                    label = label,
                )
            )
        }
        return out.sortedWith(compareBy({ it.label.lowercase() }, { it.packageName }))
    }

    /**
     * 可接收 Device Owner 的其它 Dhizuku 管理器：在普通可转移目标里筛出声明了
     * Dhizuku 服务 Provider 的应用（官方 / 兼容 fork 命名均可）。
     *
     * 用于「反向转移」：Shizako 自己持有 Device Owner 时，把权限归还给另一款
     * 已安装的 Dhizuku 兼容管理器（例如官方 Dhizuku）。系统仍要求目标具备
     * `<support-transfer-ownership />` 的 DeviceAdmin，因此这里复用普通目标的筛选结果。
     */
    fun findManagerTransferTargets(context: Context): List<DhizukuTransferTarget> {
        val appContext = context.applicationContext ?: context
        val pm = appContext.packageManager
        val managers = HashSet<String>()
        runCatching {
            for (pi in pm.getInstalledPackages(PackageManager.GET_PROVIDERS)) {
                val packageName = pi.packageName ?: continue
                if (packageName == BuildConfig.APPLICATION_ID) continue
                val authorities = ArrayList<String>()
                pi.providers?.forEach { provider ->
                    provider.authority?.split(';')?.forEach { authority ->
                        val trimmed = authority.trim()
                        if (trimmed.isNotEmpty()) authorities.add(trimmed)
                    }
                }
                if (DhizukuTransferPolicy.isDhizukuManager(packageName, authorities)) {
                    managers.add(packageName)
                }
            }
        }.onFailure {
            LOGGER.w("Dhizuku: failed to scan manager providers: ${it.javaClass.simpleName}")
        }
        if (managers.isEmpty()) return emptyList()
        return findTransferTargets(appContext).filter { it.packageName in managers }
    }

    /** 解析目标应用自己的 device_admin XML 是否声明 `<support-transfer-ownership />`。 */
    private fun declaresTransferOwnership(
        packageManager: PackageManager,
        packageName: String,
        adminRes: Int,
    ): Boolean {
        return try {
            val resources = packageManager.getResourcesForApplication(packageName)
            val parser = resources.getXml(adminRes)
            var found = false
            try {
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG &&
                        TAG_SUPPORT_TRANSFER_OWNERSHIP == parser.name
                    ) {
                        found = true
                        break
                    }
                    event = parser.next()
                }
            } finally {
                runCatching { parser.close() }
            }
            found
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * 把 Shizako 持有的 Device Owner 转移给 [target]（Android 9+）。
     *
     * 成功后 Shizako 不再是设备所有者：Dhizuku 软开关与本地授权白名单一并复位，
     * 避免 UI 仍显示已激活或保留已无意义的旧授权。
     */
    fun transferTo(context: Context, target: DhizukuTransferTarget): DhizukuTransferResult {
        val appContext = context.applicationContext ?: context
        return runCatching {
            transferToInternal(appContext, target)
        }.getOrElse { t ->
            val cause = if (t is InvocationTargetException) t.targetException else t
            failure(
                DhizukuTransferResult.Failure.Reason.TRANSFER_FAILED,
                cause.message ?: cause.javaClass.simpleName,
            )
        }
    }

    private fun transferToInternal(
        appContext: Context,
        target: DhizukuTransferTarget,
    ): DhizukuTransferResult {
        if (Build.VERSION.SDK_INT < DhizukuTransferPolicy.MIN_API_LEVEL) {
            return failure(DhizukuTransferResult.Failure.Reason.UNSUPPORTED_ANDROID)
        }
        val dpm = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return failure(DhizukuTransferResult.Failure.Reason.TRANSFER_FAILED, "DPM unavailable")
        if (!dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID)) {
            return failure(DhizukuTransferResult.Failure.Reason.NOT_DEVICE_OWNER)
        }
        if (target.packageName == BuildConfig.APPLICATION_ID) {
            return failure(DhizukuTransferResult.Failure.Reason.TARGET_UNAVAILABLE)
        }
        // 选择到执行之间目标可能被卸载/升级：重新确认它仍在可接收列表里
        val stillAvailable = findTransferTargets(appContext).any {
            it.packageName == target.packageName && it.component == target.component
        }
        if (!stillAvailable) {
            return failure(DhizukuTransferResult.Failure.Reason.TARGET_UNAVAILABLE)
        }
        try {
            dpm.transferOwnership(DhizukuSettings.adminComponent, target.component, PersistableBundle())
        } catch (t: Throwable) {
            val cause = if (t is InvocationTargetException) t.targetException else t
            return failure(
                DhizukuTransferResult.Failure.Reason.TRANSFER_FAILED,
                cause.message ?: cause.javaClass.simpleName,
            )
        }
        return awaitTransferOut(dpm, target)
    }

    private fun awaitTransferOut(
        dpm: DevicePolicyManager,
        target: DhizukuTransferTarget,
    ): DhizukuTransferResult {
        val deadline = SystemClock.elapsedRealtime() + TRANSFER_TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            if (dpm.isDeviceOwnerApp(target.packageName)) {
                // 转出成功：软开关与白名单复位（与 clearDeviceOwner 的收尾一致）
                ShizukuSettings.setDhizukuEnabled(false)
                DhizukuSettings.clearGrants()
                return DhizukuTransferResult.Success
            }
            SystemClock.sleep(TRANSFER_POLL_INTERVAL_MS)
        }
        val reason = if (dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID)) {
            DhizukuTransferResult.Failure.Reason.TRANSFER_REJECTED
        } else {
            DhizukuTransferResult.Failure.Reason.TRANSFER_FAILED
        }
        return failure(reason, "ownership state did not change")
    }

    @StringRes
    fun messageRes(failure: DhizukuTransferResult.Failure): Int =
        when (failure.reason) {
            DhizukuTransferResult.Failure.Reason.UNSUPPORTED_ANDROID ->
                R.string.dhizuku_transfer_unsupported
            DhizukuTransferResult.Failure.Reason.NO_EXTERNAL_OWNER ->
                R.string.dhizuku_transfer_no_owner
            DhizukuTransferResult.Failure.Reason.PROVIDER_UNAVAILABLE ->
                R.string.dhizuku_transfer_provider_unavailable
            DhizukuTransferResult.Failure.Reason.PERMISSION_DENIED ->
                R.string.dhizuku_transfer_permission_denied
            DhizukuTransferResult.Failure.Reason.PERMISSION_UNAVAILABLE ->
                R.string.dhizuku_transfer_permission_unavailable
            DhizukuTransferResult.Failure.Reason.TRANSFER_REJECTED ->
                R.string.dhizuku_transfer_rejected
            DhizukuTransferResult.Failure.Reason.TRANSFER_FAILED ->
                R.string.dhizuku_transfer_failed
            DhizukuTransferResult.Failure.Reason.NOT_DEVICE_OWNER ->
                R.string.dhizuku_transfer_out_not_owner
            DhizukuTransferResult.Failure.Reason.TARGET_UNAVAILABLE ->
                R.string.dhizuku_transfer_out_target_unavailable
        }

    private fun hasDhizukuProvider(
        packageManager: PackageManager,
        ownerPackage: String,
    ): Boolean {
        val authority = DhizukuTransferPolicy.providerAuthority(ownerPackage)
        return packageManager.resolveContentProvider(authority, 0)?.packageName == ownerPackage
    }

    private fun connect(context: Context, ownerPackage: String): DhizukuConnection? = runCatching {
        val authority = DhizukuTransferPolicy.providerAuthority(ownerPackage)
        val uri = android.net.Uri.Builder()
            .scheme("content")
            .authority(authority)
            .build()
        val client = DhizukuClientBinder()
        val extras = Bundle().apply {
            putBinder(EXTRA_CLIENT, client)
        }
        context.contentResolver.call(uri, PROVIDER_METHOD_CLIENT, null, extras)
            ?.getBinder(PARAM_DHIZUKU_BINDER)
            ?.let { DhizukuConnection(remote = it, client = client) }
    }.onFailure {
        LOGGER.w("Dhizuku: failed to connect to ${ownerPackage}: ${it.javaClass.simpleName}")
    }.getOrNull()

    private fun isPermissionGranted(remote: IBinder): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DHIZUKU_BINDER_DESCRIPTOR)
            if (!remote.transact(TRANSACT_IS_PERMISSION_GRANTED, data, reply, 0)) {
                false
            } else {
                reply.readException()
                reply.readInt() == 1
            }
        } catch (t: Throwable) {
            LOGGER.w("Dhizuku: permission query failed: ${t.javaClass.simpleName}")
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun requestPermission(
        context: Context,
        owner: ExternalDhizukuOwner,
    ): PermissionRequestResult {
        val result = AtomicReference<PermissionRequestResult>(PermissionRequestResult.TIMEOUT)
        val latch = CountDownLatch(1)
        // 回调只接受来自旧 owner 应用 uid 的 binder 调用：binder 经显式 Intent 交给 owner 的
        // 授权页，若被转发给第三方，第三方也不能伪造「用户已同意」。
        val ownerUid = runCatching {
            context.packageManager.getApplicationInfo(owner.packageName, 0).uid
        }.getOrNull()
        val listener = PermissionResultBinder(ownerUid) { granted ->
            result.set(
                if (granted) PermissionRequestResult.GRANTED else PermissionRequestResult.DENIED
            )
            latch.countDown()
        }
        val extras = Bundle().apply {
            putInt(PARAM_CLIENT_UID, context.applicationInfo.uid)
            putBinder(PARAM_PERMISSION_LISTENER, listener)
        }
        val intent = Intent(DhizukuTransferPolicy.permissionAction(owner.packageName))
            .setPackage(owner.packageName)
            .putExtras(extras)
            .putExtra("bundle", extras)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

        Handler(Looper.getMainLooper()).post {
            try {
                context.startActivity(intent)
            } catch (t: Throwable) {
                LOGGER.w(
                    "Dhizuku: permission activity unavailable for ${owner.packageName}: " +
                        "${t.javaClass.simpleName}"
                )
                result.set(PermissionRequestResult.UNAVAILABLE)
                latch.countDown()
            }
        }

        return try {
            if (latch.await(PERMISSION_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                result.get()
            } else {
                PermissionRequestResult.TIMEOUT
            }
        } catch (t: InterruptedException) {
            Thread.currentThread().interrupt()
            PermissionRequestResult.TIMEOUT
        }
    }

    private fun invokeRemoteTransfer(
        policyBinder: IBinder,
        dhizukuBinder: IBinder,
        owner: ExternalDhizukuOwner,
    ) {
        val remotePolicy = DhizukuRemoteBinder(policyBinder, dhizukuBinder)
        val stub = Class.forName("android.app.admin.IDevicePolicyManager\$Stub")
        val service = stub.getMethod("asInterface", IBinder::class.java)
            .invoke(null, remotePolicy)
            ?: throw IllegalStateException("IDevicePolicyManager unavailable")
        val interfaceClass = Class.forName("android.app.admin.IDevicePolicyManager")
        val transfer = interfaceClass.getMethod(
            "transferOwnership",
            ComponentName::class.java,
            ComponentName::class.java,
            PersistableBundle::class.java,
        ).apply {
            isAccessible = true
        }
        transfer.invoke(
            service,
            owner.component,
            DhizukuSettings.adminComponent,
            PersistableBundle(),
        )
    }

    private fun awaitTransfer(
        dpm: DevicePolicyManager,
        previousOwnerPackage: String,
    ): DhizukuTransferResult {
        val deadline = SystemClock.elapsedRealtime() + TRANSFER_TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            if (dpm.isDeviceOwnerApp(BuildConfig.APPLICATION_ID)) {
                return DhizukuTransferResult.Success
            }
            SystemClock.sleep(TRANSFER_POLL_INTERVAL_MS)
        }
        val reason = if (dpm.isDeviceOwnerApp(previousOwnerPackage)) {
            DhizukuTransferResult.Failure.Reason.TRANSFER_REJECTED
        } else {
            DhizukuTransferResult.Failure.Reason.TRANSFER_FAILED
        }
        return failure(reason, "ownership state did not change")
    }

    private fun failure(
        reason: DhizukuTransferResult.Failure.Reason,
        detail: String? = null,
    ): DhizukuTransferResult.Failure =
        DhizukuTransferResult.Failure(reason, detail).also {
            LOGGER.w("Dhizuku: ownership transfer failure=$reason detail=${detail.orEmpty()}")
        }

    private enum class PermissionRequestResult {
        GRANTED,
        DENIED,
        UNAVAILABLE,
        TIMEOUT,
    }

    /**
     * Provider 会保留 client binder；本地对象也必须存活到远端转移结束，否则旧 owner
     * 会把连接判死并丢弃对应的 IDhizuku 服务。
     */
    private data class DhizukuConnection(
        val remote: IBinder,
        val client: IBinder,
    )

    private class DhizukuClientBinder : Binder() {
        override fun getInterfaceDescriptor(): String = DHIZUKU_CLIENT_DESCRIPTOR

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            data.enforceInterface(DHIZUKU_CLIENT_DESCRIPTOR)
            return when (code) {
                TRANSACT_GET_VERSION -> {
                    reply?.writeNoException()
                    reply?.writeInt(CLIENT_VERSION_CODE)
                    true
                }
                else -> super.onTransact(code, data, reply, flags)
            }
        }
    }

    private class PermissionResultBinder(
        private val expectedUid: Int?,
        private val callback: (Boolean) -> Unit,
    ) : Binder() {
        override fun getInterfaceDescriptor(): String = DHIZUKU_PERMISSION_LISTENER_DESCRIPTOR

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            data.enforceInterface(DHIZUKU_PERMISSION_LISTENER_DESCRIPTOR)
            if (code == TRANSACT_GET_VERSION) {
                val granted = data.readInt() == PackageManager.PERMISSION_GRANTED
                val callerUid = Binder.getCallingUid()
                if (expectedUid == null || callerUid != expectedUid) {
                    LOGGER.w(
                        "Dhizuku: permission callback ignored from uid=$callerUid, " +
                            "expected=$expectedUid"
                    )
                    return true
                }
                callback(granted)
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    /**
     * 与 DhizukuBinderWrapper 相同的转发语义：保留目标 Binder 的真实 descriptor，
     * 但每次 transact 都交给旧 owner 代为执行。
     */
    private class DhizukuRemoteBinder(
        private val target: IBinder,
        private val dhizuku: IBinder,
    ) : IBinder {
        override fun getInterfaceDescriptor(): String? = target.interfaceDescriptor

        override fun pingBinder(): Boolean = target.pingBinder()

        override fun isBinderAlive(): Boolean = target.isBinderAlive()

        override fun queryLocalInterface(descriptor: String): IInterface? = null

        override fun transact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            val remoteData = Parcel.obtain()
            return try {
                remoteData.writeInterfaceToken(DHIZUKU_REMOTE_BINDER_DESCRIPTOR)
                remoteData.writeStrongBinder(target)
                remoteData.writeInt(code)
                remoteData.writeInt(flags)
                remoteData.appendFrom(data, 0, data.dataSize())
                dhizuku.transact(TRANSACT_REMOTE_BINDER, remoteData, reply, 0)
            } finally {
                remoteData.recycle()
            }
        }

        override fun linkToDeath(recipient: IBinder.DeathRecipient, flags: Int) {
            target.linkToDeath(recipient, flags)
        }

        override fun unlinkToDeath(recipient: IBinder.DeathRecipient, flags: Int): Boolean =
            target.unlinkToDeath(recipient, flags)

        override fun dump(fd: java.io.FileDescriptor, args: Array<out String>?) {
            target.dump(fd, args)
        }

        override fun dumpAsync(fd: java.io.FileDescriptor, args: Array<out String>?) {
            target.dumpAsync(fd, args)
        }
    }
}
