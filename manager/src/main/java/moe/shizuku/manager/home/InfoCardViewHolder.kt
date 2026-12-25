package moe.shizuku.manager.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import moe.shizuku.manager.BuildConfig
import moe.shizuku.manager.R
import moe.shizuku.manager.authorization.AuthorizedAppsCount
import moe.shizuku.manager.databinding.HomeInfoCardBinding
import moe.shizuku.manager.dhizuku.DhizukuSettings
import moe.shizuku.manager.model.ServiceStatus
import moe.shizuku.manager.model.ServerIdentity
import rikka.recyclerview.BaseViewHolder
import rikka.recyclerview.BaseViewHolder.Creator

/**
 * KernelSU 风格信息卡（参照 KernelSU Home.kt InfoCard）：
 * 单张卡片内纵向展示 Shizako 版本 / Android / ABI / 服务状态 / Dhizuku / 已授权应用数，
 * 右下角「复制」按钮把全部信息写入剪贴板。
 * data = ServiceStatus to AuthorizedAppsCount（离线快照会在数字后标注「上次记录」）。
 */
class InfoCardViewHolder(private val binding: HomeInfoCardBinding, root: View) :
    BaseViewHolder<Pair<ServiceStatus, AuthorizedAppsCount>>(root) {

    companion object {
        val CREATOR = Creator<Pair<ServiceStatus, AuthorizedAppsCount>> { inflater: LayoutInflater, parent: ViewGroup? ->
            val binding = HomeInfoCardBinding.inflate(inflater, parent, false)
            InfoCardViewHolder(binding, binding.root)
        }
    }

    init {
        binding.infoCopy.setOnClickListener { copyAll() }
    }

    override fun onBind() {
        val context = itemView.context
        val (status, grantedCount) = data

        binding.valueShizako.text = BuildConfig.VERSION_NAME
        binding.valueAndroid.text = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        binding.valueAbi.text = Build.SUPPORTED_ABIS?.firstOrNull() ?: "-"

        val running = status.isRunning
        val user = ServerIdentity.fromUid(status.uid).label
        binding.valueService.text =
            if (running) context.getString(R.string.home_info_service_running, user)
            else context.getString(R.string.home_info_service_not_running)

        binding.valueDhizuku.text = context.getString(
            if (isDhizukuActive(context)) R.string.home_info_dhizuku_active
            else R.string.home_info_dhizuku_inactive
        )

        // 服务在线：binder 实算的真实数量；服务离线：上次在线快照，明确标注「上次记录」。
        binding.valueApps.text = if (grantedCount.fromCache) {
            context.getString(R.string.home_info_apps_last_known, grantedCount.count)
        } else {
            context.getString(R.string.home_info_apps_count, grantedCount.count)
        }
    }

    /** KernelSU InfoCard 同款：把 "label: value" 逐行复制到剪贴板 */
    private fun copyAll() {
        val context = itemView.context
        val rows = listOf(
            context.getString(R.string.app_name) to binding.valueShizako.text,
            context.getString(R.string.home_info_android) to binding.valueAndroid.text,
            context.getString(R.string.home_info_abi) to binding.valueAbi.text,
            context.getString(R.string.home_info_service) to binding.valueService.text,
            context.getString(R.string.home_info_dhizuku) to binding.valueDhizuku.text,
            context.getString(R.string.home_info_apps) to binding.valueApps.text,
        )
        val text = rows.joinToString("\n") { (label, value) -> "$label: $value" }
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), text))
        Toast.makeText(context, R.string.home_info_copied, Toast.LENGTH_SHORT).show()
    }

    /**
     * 判定收敛到 [DhizukuSettings.isActive]：模式开关打开 **且** 确实是 Device Owner。
     * 以前这里自己写了一份裸的 isDeviceOwnerApp 判定，关掉模式开关后会与激活页打架。
     */
    private fun isDhizukuActive(context: Context): Boolean = DhizukuSettings.isActive(context)
}
