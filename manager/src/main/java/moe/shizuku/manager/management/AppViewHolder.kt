package moe.shizuku.manager.management

import android.content.pm.PackageInfo
import android.text.method.LinkMovementMethod
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.isVisible
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import moe.shizuku.manager.Helps
import moe.shizuku.manager.R
import moe.shizuku.manager.app.AdaptiveTextHelper
import moe.shizuku.manager.authorization.AuthorizationManager
import moe.shizuku.manager.databinding.AppListItemBinding
import moe.shizuku.manager.ktx.toHtml
import moe.shizuku.manager.utils.AppIconCache
import moe.shizuku.manager.utils.ShizukuSystemApis
import moe.shizuku.manager.utils.UserHandleCompat
import rikka.html.text.HtmlCompat
import rikka.recyclerview.BaseViewHolder
import rikka.recyclerview.BaseViewHolder.Creator
import rikka.shizuku.Shizuku

class AppViewHolder(private val binding: AppListItemBinding) : BaseViewHolder<PackageInfo>(binding.root), View.OnClickListener {

    companion object {
        @JvmField
        val CREATOR = Creator<PackageInfo> { inflater: LayoutInflater, parent: ViewGroup? -> AppViewHolder(AppListItemBinding.inflate(inflater, parent, false)) }
    }


    private val icon get() = binding.icon
    private val name get() = binding.title
    private val pkg get() = binding.summary
    private val switchWidget get() = binding.switchWidget
    private val root get() = binding.requiresRoot

    init {
        itemView.filterTouchesWhenObscured = true
        itemView.setOnClickListener(this)
        // F1：长按进入多选并选中该行
        itemView.setOnLongClickListener {
            val appsAdapter = adapter as? AppsAdapter ?: return@setOnLongClickListener false
            appsAdapter.onItemLongClick(data)
            true
        }
    }

    private inline val packageName get() = data.packageName
    private inline val ai get() = data.applicationInfo!!
    private inline val uid get() = ai.uid

    private var loadIconJob: Job? = null

    override fun onClick(v: View) {
        val context = v.context
        // 多选态：点击整行 = 切换选中，不再触发单应用授予/撤销（避免误触，规格 F1）
        val selectionAdapter = adapter as? AppsAdapter
        if (selectionAdapter?.isSelectionMode == true) {
            selectionAdapter.toggleSelection(data)
            return
        }
        try {
            if (AuthorizationManager.granted(packageName, uid)) {
                AuthorizationManager.revoke(packageName, uid)
            } else {
                AuthorizationManager.grant(packageName, uid)
            }
        } catch (e: SecurityException) {
            val uid = try {
                Shizuku.getUid()
            } catch (ex: Throwable) {
                return
            }
            if (uid != 0) {
                val dialog = MaterialAlertDialogBuilder(context)
                        .setTitle(R.string.app_management_dialog_adb_is_limited_title)
                        .setMessage(context.getString(R.string.app_management_dialog_adb_is_limited_message, Helps.ADB.get()).toHtml(HtmlCompat.FROM_HTML_OPTION_TRIM_WHITESPACE))
                        .setPositiveButton(android.R.string.ok, null)
                        .create()
                dialog.setOnShowListener {
                    (it as AlertDialog).findViewById<TextView>(android.R.id.message)?.movementMethod = LinkMovementMethod.getInstance()
                }
                try {
                    dialog.show()
                } catch (ignored: Throwable) {
                }
            }
        }
        adapter.notifyItemChanged(adapterPosition, Any())
    }

    override fun onBind() {
        val pm = itemView.context.packageManager
        val userId = UserHandleCompat.getUserId(uid)
        // 【性能】先查图标缓存：命中直接上屏，避免每次绑定都同步全量加载图标；
        // 未命中才退回占位加载（随后异步替换为正确尺寸的位图）。
        // 注意 peek 不再传 measuredWidth：新建的 view 还没布局时它是 0，会让缓存键与
        // 异步加载路径对不上（详见 AppIconCache.iconSizePx）。
        val cachedIcon = AppIconCache.peekCachedBitmap(context, ai, ai.uid / 100000)
        if (cachedIcon != null) {
            icon.setImageBitmap(cachedIcon)
        } else {
            icon.setImageDrawable(ai.loadIcon(pm))
        }
        name.text = if (userId != UserHandleCompat.myUserId()) {
            // 其他用户的应用信息要问服务要，服务没在跑时退回普通标签
            val label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault("")
            val userInfo = runCatching { ShizukuSystemApis.getUserInfo(userId) }.getOrNull()
            if (userInfo != null) "$label - ${userInfo.name} ($userId)" else "$label ($userId)"
        } else {
            ai.loadLabel(pm)
        }
        pkg.text = ai.packageName
        if (moe.shizuku.manager.app.ThemeHelper.isGlassPipeline()) {
            val boundPackageName = packageName
            itemView.post {
                if (itemView.isAttachedToWindow && data.packageName == boundPackageName) {
                    AdaptiveTextHelper.applyToCard(itemView, name, pkg)
                }
            }
        }
        switchWidget.isChecked = AuthorizationManager.granted(packageName, uid)
        // F1：多选态下左侧出勾选框、右侧开关收起（避免"这一下到底点的是哪个"）
        val appsAdapter = adapter as? AppsAdapter
        val selecting = appsAdapter?.isSelectionMode == true
        binding.checkbox.isVisible = selecting
        binding.checkbox.isChecked = selecting && appsAdapter?.isSelected(packageName) == true
        switchWidget.isVisible = !selecting
        root.visibility = if (ai.metaData != null && ai.metaData.getBoolean("moe.shizuku.client.V3_REQUIRES_ROOT")) View.VISIBLE else View.GONE

        loadIconJob = AppIconCache.loadIconBitmapAsync(context, ai, ai.uid / 100000, icon)
    }

    override fun onBind(payloads: List<Any>) {
        val appsAdapter = adapter as? AppsAdapter
        val selecting = appsAdapter?.isSelectionMode == true
        binding.checkbox.isVisible = selecting
        binding.checkbox.isChecked = selecting && appsAdapter?.isSelected(packageName) == true
        switchWidget.isVisible = !selecting
        switchWidget.isChecked = AuthorizationManager.granted(packageName, uid)
    }

    override fun onRecycle() {
        if (loadIconJob?.isActive == true) {
            loadIconJob?.cancel()
        }
    }
}
