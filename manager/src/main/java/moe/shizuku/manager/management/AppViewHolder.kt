package moe.shizuku.manager.management

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.method.LinkMovementMethod
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.R as MaterialR
import kotlinx.coroutines.Job
import moe.shizuku.manager.Helps
import moe.shizuku.manager.R
import moe.shizuku.manager.app.AdaptiveTextHelper
import moe.shizuku.manager.app.ThemeHelper
import moe.shizuku.manager.authorization.AuthorizationManager
import moe.shizuku.manager.databinding.AppListItemBinding
import moe.shizuku.manager.dhizuku.DhizukuSettings
import moe.shizuku.manager.ktx.toHtml
import moe.shizuku.manager.ui.glass.GlassViewButtons
import moe.shizuku.manager.ui.glass.GlassWindow
import moe.shizuku.manager.utils.AppIconCache
import moe.shizuku.manager.utils.ShizukuSystemApis
import moe.shizuku.manager.utils.UserHandleCompat
import rikka.html.text.HtmlCompat
import rikka.recyclerview.BaseViewHolder
import rikka.recyclerview.BaseViewHolder.Creator
import rikka.shizuku.Shizuku

/**
 * 统一应用列表项：Shizako 与 Dhizuku 的应用共用同一张卡片。
 *
 * - 应用名右侧的小胶囊说明该应用属于哪个通道：`Shizako` / `Dhizuku`（同时支持的显示两枚）；
 *   只是类型标识，授权状态由右侧开关表达。
 * - 只属于一个通道的应用：右侧开关直接切换该通道授权（与旧版 Shizako 列表一致）。
 * - 同时支持两个通道的应用：列表只留「管理」入口，详情开关收进弹窗（递进披露），
 *   避免一行里塞两个开关。
 */
class AppViewHolder(private val binding: AppListItemBinding) : BaseViewHolder<ManagedApp>(binding.root), View.OnClickListener {

    companion object {
        @JvmField
        val CREATOR = Creator<ManagedApp> { inflater: LayoutInflater, parent: ViewGroup? ->
            AppViewHolder(AppListItemBinding.inflate(inflater, parent, false))
        }
    }

    private val icon get() = binding.icon
    private val name get() = binding.title
    private val pkg get() = binding.summary
    private val switchWidget get() = binding.switchWidget
    private val manageAction get() = binding.actionManage
    private val root get() = binding.requiresRoot

    private var loadIconJob: Job? = null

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

    override fun onClick(v: View) {
        val app = data
        val appsAdapter = adapter as? AppsAdapter
        // 多选态：点击整行 = 切换选中，不再触发单应用授予/撤销（避免误触，规格 F1）
        if (appsAdapter?.isSelectionMode == true) {
            appsAdapter.toggleSelection(app)
            return
        }
        when {
            app.shizakoSupported && app.dhizukuSupported -> {
                showPermissionDialog(v.context, app, appsAdapter)
            }
            app.shizakoSupported -> {
                setShizakoGrant(
                    v.context,
                    app,
                    !AuthorizationManager.granted(app.packageName, app.uid),
                    appsAdapter,
                )
            }
            app.dhizukuSupported -> {
                setDhizukuGrant(app, !DhizukuSettings.isGranted(app.uid), appsAdapter)
            }
        }
    }

    override fun onBind() {
        val app = data
        val ai = app.packageInfo.applicationInfo ?: return
        val context = itemView.context
        val pm = context.packageManager
        val userId = UserHandleCompat.getUserId(ai.uid)
        // 【性能】先查图标缓存：命中直接上屏，避免每次绑定都同步全量加载图标；
        // 未命中才退回占位加载（随后异步替换为正确尺寸的位图）。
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

        val shizakoGranted = app.shizakoSupported &&
            AuthorizationManager.granted(app.packageName, app.uid)
        val dhizukuGranted = app.dhizukuSupported && DhizukuSettings.isGranted(app.uid)

        bindBadge(
            binding.badgeShizako,
            supported = app.shizakoSupported,
            filledAttr = MaterialR.attr.colorPrimaryContainer,
            onFilledAttr = MaterialR.attr.colorOnPrimaryContainer,
            context = context,
        )
        bindBadge(
            binding.badgeDhizuku,
            supported = app.dhizukuSupported,
            filledAttr = MaterialR.attr.colorSecondaryContainer,
            onFilledAttr = MaterialR.attr.colorOnSecondaryContainer,
            context = context,
        )

        if (ThemeHelper.isGlassPipeline()) {
            val boundKey = app.key
            itemView.post {
                if (itemView.isAttachedToWindow && data.key == boundKey) {
                    AdaptiveTextHelper.applyToCard(itemView, name, pkg)
                }
            }
        }

        // F1：多选态下左侧出勾选框、右侧操作区收起（避免"这一下到底点的是哪个"）
        val appsAdapter = adapter as? AppsAdapter
        val selecting = appsAdapter?.isSelectionMode == true
        binding.checkbox.isVisible = selecting
        binding.checkbox.isChecked = selecting && appsAdapter?.isSelected(app) == true
        binding.actions.isVisible = !selecting
        if (!selecting) {
            val onlyShizako = app.shizakoSupported && !app.dhizukuSupported
            val onlyDhizuku = app.dhizukuSupported && !app.shizakoSupported
            val both = app.shizakoSupported && app.dhizukuSupported
            switchWidget.isVisible = onlyShizako || onlyDhizuku
            manageAction.isVisible = both
            if (onlyShizako) {
                switchWidget.isChecked = shizakoGranted
            } else if (onlyDhizuku) {
                switchWidget.isChecked = dhizukuGranted
            }
            if (both) {
                // 玻璃风格下「管理」按主操作按钮的强调色玻璃胶囊渲染（与激活页主按钮一致）
                GlassViewButtons.stylePrimary(context, manageAction)
                manageAction.setOnClickListener {
                    val latest = data
                    if (latest.key == app.key) {
                        showPermissionDialog(context, latest, appsAdapter)
                    } else {
                        showPermissionDialog(context, app, appsAdapter)
                    }
                }
            } else {
                manageAction.setOnClickListener(null)
            }
        }
        root.visibility = if (ai.metaData != null && ai.metaData.getBoolean("moe.shizuku.client.V3_REQUIRES_ROOT")) View.VISIBLE else View.GONE

        loadIconJob?.cancel()
        loadIconJob = AppIconCache.loadIconBitmapAsync(context, ai, ai.uid / 100000, icon)
    }

    override fun onBind(payloads: List<Any>) {
        onBind()
    }

    override fun onRecycle() {
        if (loadIconJob?.isActive == true) {
            loadIconJob?.cancel()
        }
    }

    // ---------------- 授权切换 ----------------

    private fun setShizakoGrant(
        context: Context,
        app: ManagedApp,
        grant: Boolean,
        appsAdapter: AppsAdapter?,
    ) {
        try {
            if (grant) {
                AuthorizationManager.grant(app.packageName, app.uid)
            } else {
                AuthorizationManager.revoke(app.packageName, app.uid)
            }
        } catch (e: SecurityException) {
            val callerUid = try {
                Shizuku.getUid()
            } catch (ex: Throwable) {
                return
            }
            if (callerUid != 0) {
                showAdbLimitedDialog(context)
            }
        }
        if (appsAdapter != null) {
            appsAdapter.notifyAppChanged(app)
        } else if (adapterPosition >= 0) {
            adapter?.notifyItemChanged(adapterPosition)
        }
    }

    private fun setDhizukuGrant(app: ManagedApp, grant: Boolean, appsAdapter: AppsAdapter?) {
        if (grant) {
            DhizukuSettings.grant(app.uid)
        } else {
            DhizukuSettings.revoke(app.uid)
        }
        if (appsAdapter != null) {
            appsAdapter.notifyAppChanged(app)
        } else if (adapterPosition >= 0) {
            adapter?.notifyItemChanged(adapterPosition)
        }
    }

    /** 同时支持 Shizako 与 Dhizuku 的应用：两个通道的开关按需放进这里（递进披露）。 */
    private fun showPermissionDialog(
        context: Context,
        app: ManagedApp,
        appsAdapter: AppsAdapter?,
    ) {
        val dialogView = LayoutInflater.from(context)
            .inflate(R.layout.dialog_app_permissions, null)
        val shizakoSwitch = dialogView.findViewById<MaterialSwitch>(R.id.perm_switch_shizako)
        val dhizukuSwitch = dialogView.findViewById<MaterialSwitch>(R.id.perm_switch_dhizuku)
        shizakoSwitch.isChecked = AuthorizationManager.granted(app.packageName, app.uid)
        dhizukuSwitch.isChecked = DhizukuSettings.isGranted(app.uid)
        shizakoSwitch.setOnCheckedChangeListener { _, checked ->
            setShizakoGrant(context, app, checked, appsAdapter)
        }
        dhizukuSwitch.setOnCheckedChangeListener { _, checked ->
            setDhizukuGrant(app, checked, appsAdapter)
        }
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(app.label)
            .setView(dialogView)
            .setPositiveButton(android.R.string.ok, null)
            .create()
        dialog.show()
        GlassWindow.applyIfGlass(dialog)
    }

    /**
     * 通道徽章：只表明「这个应用属于 Shizako 还是 Dhizuku」。
     * 授权状态由右侧开关（或「管理」弹窗里的开关）表达，徽章不重复编码状态。
     * 圆角与列表内其它胶囊（8dp）保持一致。
     */
    private fun bindBadge(
        badge: TextView,
        supported: Boolean,
        filledAttr: Int,
        onFilledAttr: Int,
        context: Context,
    ) {
        badge.isVisible = supported
        if (!supported) return
        val density = context.resources.displayMetrics.density
        val shape = GradientDrawable().apply {
            setShape(GradientDrawable.RECTANGLE)
            cornerRadius = 8f * density
            setColor(resolveThemeColor(context, filledAttr))
        }
        badge.background = shape
        badge.setTextColor(resolveThemeColor(context, onFilledAttr))
    }

    private fun resolveThemeColor(context: Context, attr: Int): Int = try {
        rikka.core.util.ResourceUtils.resolveColor(context.theme, attr)
    } catch (t: Throwable) {
        Color.GRAY
    }

    private fun showAdbLimitedDialog(context: Context) {
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.app_management_dialog_adb_is_limited_title)
            .setMessage(
                context.getString(R.string.app_management_dialog_adb_is_limited_message, Helps.ADB.get())
                    .toHtml(HtmlCompat.FROM_HTML_OPTION_TRIM_WHITESPACE)
            )
            .setPositiveButton(android.R.string.ok, null)
            .create()
        dialog.setOnShowListener {
            (it as AlertDialog).findViewById<TextView>(android.R.id.message)?.movementMethod =
                LinkMovementMethod.getInstance()
        }
        try {
            dialog.show()
            GlassWindow.applyIfGlass(dialog)
        } catch (ignored: Throwable) {
        }
    }
}
