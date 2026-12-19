package moe.shizuku.manager.dhizuku

import android.app.Dialog
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import moe.shizuku.manager.R
import moe.shizuku.manager.app.AppActivity
import moe.shizuku.manager.databinding.ConfirmationDialogBinding
import moe.shizuku.manager.ui.glass.GlassWindow
import moe.shizuku.manager.utils.Logger.LOGGER
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import rikka.html.text.HtmlCompat

/**
 * Dhizuku 授权对话框。
 *
 * Dhizuku-API 应用调用 Dhizuku.requestPermission() 时，
 * 通过 action `{applicationId}.action.REQUEST_DHIZUKU_PERMISSION` 拉起本页。
 * 同意后 uid 写入 Dhizuku 本地白名单，并回调客户端授权结果。
 */
class DhizukuPermissionActivity : AppActivity() {

    private var uid = -1
    private var listener: IBinder? = null
    private var resultSent = false
    private lateinit var dialog: Dialog

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Direct Boot：白名单在 CE 存储；解锁前不读取 extras、不查/写白名单、不弹窗。
        // ShizukuApplication.onCreate() 已调用 DhizukuSettings.initialize()；若仍未初始化，
        // isUserUnlocked() 同样返回 false，这里按 fail closed 结束。
        if (!DhizukuSettings.isUserUnlocked()) {
            LOGGER.w("DhizukuPermissionActivity: ignored while user locked")
            finish()
            return
        }

        // 只信任系统填入的真实启动方 UID（与 InstallCaller.fromActivity 同款读取方式）。
        // Android 16 起，调用方未通过 ActivityOptions.setShareIdentityEnabled(true) 共享身份时，
        // launchedFromUid 会返回 INVALID_UID；旧版 Dhizuku-API 客户端通常不共享身份，
        // 因此 API 36 上允许退化为“仅弹窗确认”，但绝不静默回传既有授权状态。
        val launchedUid = launchedFromUid
        if (launchedUid <= 0 && Build.VERSION.SDK_INT < 36) {
            LOGGER.w("DhizukuPermissionActivity: rejected (unknown launcher uid)")
            finish()
            return
        }

        val extras = listOfNotNull(intent.extras, intent.getBundleExtra("bundle"))
            .firstOrNull { it.containsKey(DhizukuConstants.PARAM_CLIENT_UID) }
        if (extras == null) {
            finish()
            return
        }

        uid = extras.getInt(DhizukuConstants.PARAM_CLIENT_UID, -1)
        listener = extras.getBinder(DhizukuConstants.PARAM_CLIENT_REQUEST_PERMISSION_BINDER)
        if (uid == -1 || listener == null) {
            finish()
            return
        }

        // API 36 上若调用方使用了 startActivityForResult，系统仍会提供 callingPackage；
        // 能解析成 UID 时继续做严格比对；两者都拿不到才进入旧客户端兼容路径。
        val callerPackage = if (launchedUid <= 0) callingPackage?.takeIf { it.isNotBlank() } else null
        val callerPackageUid = callerPackage?.let { pkg ->
            runCatching { packageManager.getPackageUid(pkg, 0) }.getOrNull()
        }
        val callerCheck = DhizukuPermissionPolicy.evaluateCaller(
            sdkInt = Build.VERSION.SDK_INT,
            launchedUid = launchedUid,
            extraUid = uid,
            callingPackagePresent = callerPackage != null,
            callingPackageUid = callerPackageUid,
        )
        var legacyUnverified = false
        when (callerCheck) {
            DhizukuCallerCheck.REJECT -> {
                if (launchedUid > 0) {
                    LOGGER.w("DhizukuPermissionActivity: uid mismatch extra=$uid launched=$launchedUid")
                } else if (callerPackage != null) {
                    LOGGER.w(
                        "DhizukuPermissionActivity: uid mismatch extra=$uid callingPackage=$callerPackage"
                    )
                } else {
                    LOGGER.w("DhizukuPermissionActivity: rejected (unknown launcher uid)")
                }
                setResult(false)
                finish()
                return
            }
            DhizukuCallerCheck.LEGACY_UNVERIFIED -> {
                // Android 16 起系统把未共享身份的 launchedFromUid 置为 INVALID_UID。旧版
                // Dhizuku-API 客户端无法提前声明共享身份；为不破坏既有授权流程，只允许
                // 展示确认弹窗，不自动返回已授权结果，也不把未校验的 uid 当作已验证身份。
                legacyUnverified = true
                LOGGER.w(
                    "DhizukuPermissionActivity: launcher identity unavailable (API 36 legacy flow) uid=$uid"
                )
            }
            DhizukuCallerCheck.VERIFIED -> Unit
        }

        val ai = packageManager.getPackagesForUid(uid)?.firstOrNull()?.let { pkg ->
            runCatching {
                packageManager.getApplicationInfo(pkg, 0)
            }.getOrNull()
        }
        if (ai == null) {
            setResult(false)
            finish()
            return
        }

        if (!legacyUnverified && DhizukuSettings.isGranted(uid)) {
            setResult(true)
            finish()
            return
        }

        showDialog(ai)
    }

    private fun showDialog(ai: ApplicationInfo) {
        val label = runCatching { ai.loadLabel(packageManager) }.getOrNull() ?: ai.packageName

        val binding = ConfirmationDialogBinding.inflate(layoutInflater).apply {
            button1.setOnClickListener {
                setResult(true)
                dialog.dismiss()
            }
            button3.setOnClickListener {
                setResult(false)
                dialog.dismiss()
            }
            title.text = HtmlCompat.fromHtml(
                getString(
                    R.string.dhizuku_permission_warning_template,
                    label,
                    getString(R.string.permission_group_description)
                )
            )
        }

        dialog = MaterialAlertDialogBuilder(this)
            .setView(binding.root)
            .setCancelable(false)
            .setOnDismissListener {
                setResult(false)
                finish()
            }
            .create()
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()
        GlassWindow.applyIfGlass(dialog)
    }

    override fun onPause() {
        super.onPause()
        // 与上游授权对话框一致：离开页面即视为拒绝
        setResult(false)
        finish()
    }

    private fun setResult(granted: Boolean) {
        if (resultSent) return
        resultSent = true
        if (granted) {
            DhizukuSettings.grant(uid)
        }
        // oneway 回调，客户端拿到授权结果后自行决定是否重连
        val callback = listener ?: return
        val data = android.os.Parcel.obtain()
        try {
            data.writeInterfaceToken("com.rosan.dhizuku.aidl.IDhizukuRequestPermissionListener")
            data.writeInt(if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED)
            callback.transact(IBinder.FIRST_CALL_TRANSACTION + 0, data, null, IBinder.FLAG_ONEWAY)
        } catch (t: Throwable) {
            LOGGER.w("Dhizuku: request permission callback failed: ${t.message}")
        } finally {
            data.recycle()
        }
    }

    override fun finish() {
        if (::dialog.isInitialized && dialog.isShowing) {
            dialog.dismiss()
        }
        super.finish()
    }
}
