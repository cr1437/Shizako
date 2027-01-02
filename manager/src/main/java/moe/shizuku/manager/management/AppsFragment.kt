package moe.shizuku.manager.management

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.widget.SearchView
import androidx.activity.addCallback
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.isVisible
import androidx.core.view.MenuItemCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import moe.shizuku.manager.MainActivity
import moe.shizuku.manager.R
import moe.shizuku.manager.app.AdaptiveTextHelper
import moe.shizuku.manager.batch.BatchApp
import moe.shizuku.manager.batch.BatchFlow
import moe.shizuku.manager.batch.BatchTarget
import moe.shizuku.manager.batch.BatchType
import moe.shizuku.manager.batch.TemplateListActivity
import moe.shizuku.manager.databinding.FragmentAppsBinding
import moe.shizuku.manager.dhizuku.DhizukuApp
import moe.shizuku.manager.dhizuku.loadDhizukuApps
import moe.shizuku.manager.dhizuku.pruneUninstalledDhizukuGrants
import moe.shizuku.manager.ui.glass.GlassViewButtons
import moe.shizuku.manager.ui.hint.resolveHintPalette
import rikka.lifecycle.Status
import rikka.recyclerview.fixEdgeEffect
import rikka.shizuku.Shizuku
import java.util.Locale
import java.util.Objects

/**
 * KernelSU 风格「应用管理」Tab：大标题折叠栏 + 搜索 + 下拉刷新 + 统一应用列表。
 *
 * Shizako 与 Dhizuku 两条授权通道的应用合并在同一张列表里：每个应用名旁的小徽章
 * 说明它属于哪个通道（同时支持两边的显示两枚）；只属于一个通道的行用开关直接授权，
 * 同时支持两个通道的行通过「管理」弹窗展开两个开关（递进披露）。Dhizuku 的激活 /
 * 撤销 / 转移统一放在「一站式激活」页，不在应用列表里重复入口。
 */
class AppsFragment : Fragment() {

    private val viewModel by appsViewModel()
    private lateinit var adapter: AppsAdapter

    private var binding: FragmentAppsBinding? = null

    /** Shizako 服务返回的应用列表（服务在线时才有） */
    private var shizakoPackages: List<PackageInfo> = emptyList()
    /** Dhizuku 支持的应用（本地 PackageManager 扫描，不依赖 Shizako 服务） */
    private var dhizukuApps: List<DhizukuApp> = emptyList()
    /** Dhizuku 列表刷新序号：后台加载完成后只有最新一次的结果会被采用 */
    private var dhizukuRefreshSeq = 0
    /** 下拉手势进度（0..1），驱动顶部 Material 3 LoadingIndicator */
    private var pullProgress = 0f

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        // 服务起来了：自动加载两个通道的列表
        view?.post {
            updateActivationState()
            viewModel.load()
            refreshDhizuku()
        }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        view?.post {
            shizakoPackages = emptyList()
            rebuildList()
            updateActivationState()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val binding = FragmentAppsBinding.inflate(inflater, container, false)
        this.binding = binding
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = binding ?: return
        // 顶部刷新指示器：用当前强调色并放大到 44dp，避免在亮色壁纸上变成淡灰小点
        val palette = resolveHintPalette(requireContext())
        binding.loadingIndicator.setIndicatorColor(palette.accent.toArgb())
        binding.loadingIndicator.setIndicatorSize((44f * resources.displayMetrics.density).toInt())
        adapter = AppsAdapter(requireContext())
        // F1：多选状态变化 → 更新标题「已选 N 项」与底部操作栏；授权变化 → 刷新计数与白名单
        adapter.setListener(object : AppsAdapter.Listener {
            override fun onSelectionChanged() {
                updateBatchBar()
            }

            override fun onEnterSelectionMode() {
                updateBatchBar()
            }

            override fun onPermissionChanged() {
                if (isServiceAvailable()) viewModel.load(true)
                refreshDhizuku()
            }
        })

        binding.toolbar.title = getString(R.string.home_app_management_title)
        binding.toolbar.inflateMenu(R.menu.menu_apps)
        binding.appBar.post { applyAppsToolbarColors() }

        // 从工具箱 push 进来时（上一级就是工具箱）当次级页用：给返回箭头，
        // 从底栏 Tab 进来时不加（那是顶层页，右上角也没有"上一级"）
        val nav = runCatching { findNavController() }.getOrNull()
        if (nav?.previousBackStackEntry?.destination?.id == R.id.toolbox_fragment) {
            binding.toolbar.setNavigationIcon(R.drawable.ic_baseline_arrow_back_24)
            binding.toolbar.setNavigationOnClickListener { nav.navigateUp() }
        }
        val searchItem = binding.toolbar.menu.findItem(R.id.menu_search)
        (searchItem?.actionView as? SearchView)?.setOnQueryTextListener(
            object : SearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(query: String?): Boolean = false

                override fun onQueryTextChange(newText: String?): Boolean {
                    adapter.setQuery(newText)
                    return true
                }
            }
        )

        viewModel.packages.observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    binding.swipeRefresh.isRefreshing = false
                    pullProgress = 0f
                    updateLoadingIndicator()
                    shizakoPackages = it.data ?: emptyList()
                    rebuildList()
                }
                Status.ERROR -> {
                    binding.swipeRefresh.isRefreshing = false
                    pullProgress = 0f
                    updateLoadingIndicator()
                    val tr = it.error
                    Toast.makeText(context, Objects.toString(tr, "unknown"), Toast.LENGTH_SHORT).show()
                    tr?.printStackTrace()
                }
                Status.LOADING -> {
                }
            }
        }
        if (viewModel.packages.value == null && isServiceAvailable()) {
            binding.swipeRefresh.isRefreshing = true
            updateLoadingIndicator()
            viewModel.load()
        }

        val recyclerView = binding.list
        recyclerView.adapter = adapter
        // 列表尺寸不随内容变化（RecyclerView 是 match_parent）：告诉它一声，
        // 适配器增删项时就不必再走一次 requestLayout。
        recyclerView.setHasFixedSize(true)
        recyclerView.fixEdgeEffect()
        // 亚克力悬浮导航遮挡避让：末项可完整滚到胶囊上方
        recyclerView.updatePadding(bottom = resources.getDimensionPixelSize(R.dimen.ksu_content_bottom_padding))

        // 隐藏 SwipeRefreshLayout 自带的圆圈箭头：改由上方 LoadingIndicator 呈现 M3 加载反馈
        binding.swipeRefresh.setColorSchemeColors(android.graphics.Color.TRANSPARENT)
        binding.swipeRefresh.setProgressBackgroundColorSchemeColor(android.graphics.Color.TRANSPARENT)
        binding.swipeRefresh.onPullProgress = { progress ->
            pullProgress = progress
            updateLoadingIndicator()
        }
        binding.swipeRefresh.setOnRefreshListener {
            // 松手触发刷新后下拉进度归零：刷新期间由 isRefreshing 维持指示器，
            // 刷新结束后即使手势进度残留也不会让指示器一直停在顶部。
            pullProgress = 0f
            if (isServiceAvailable()) {
                viewModel.load()
            } else {
                binding.swipeRefresh.isRefreshing = false
                updateActivationState()
            }
            updateLoadingIndicator()
            // Dhizuku 列表不依赖 Shizako 服务，下拉时一并刷新
            refreshDhizuku()
        }

        // 未激活提示 / 离线提示条里的「去激活」按钮
        val goActivate = View.OnClickListener {
            it.context.startActivity(
                MainActivity.destinationIntent(it.context, R.id.activation_fragment)
            )
        }
        binding.activationPromptAction.setOnClickListener(goActivate)
        binding.appsOfflineBannerAction.setOnClickListener(goActivate)
        // 玻璃风格下：离线提示条改为淡强调色玻璃 + 细描边，按钮用强调色玻璃胶囊
        GlassViewButtons.styleBanner(
            binding.appsOfflineBanner,
            binding.appsOfflineBannerText,
            requireContext(),
        )
        GlassViewButtons.stylePrimary(requireContext(), binding.appsOfflineBannerAction)

        // F1~F7：底部多选操作栏 + 返回键处理
        setupBatchBar()

        // 右上角菜单：推荐应用（下载引导页）。
        // F-Droid 版把这一项直接摘掉（下载并安装第三方 APK 不合政策）—— 见 fdroid/FdroidBuild.kt
        if (!moe.shizuku.manager.fdroid.FdroidBuild.allowOneClickInject) {
            binding.toolbar.menu.findItem(R.id.menu_recommended_apps)?.isVisible = false
        }
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.menu_recommended_apps -> {
                    findNavController().navigate(
                        R.id.apps_download_fragment,
                        null,
                        moe.shizuku.manager.app.NavMotion.pageOptions(),
                    )
                    true
                }

                R.id.menu_multi_select -> {
                    enterSelectionMode()
                    true
                }

                R.id.menu_templates -> {
                    startActivity(Intent(requireContext(), TemplateListActivity::class.java))
                    true
                }

                R.id.menu_storage_proxy -> {
                    startActivity(
                        Intent(
                            requireContext(),
                            moe.shizuku.manager.storage.StorageProxyActivity::class.java,
                        )
                    )
                    true
                }

                else -> false
            }
        }

        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        refreshDhizuku()
        updateActivationState()
    }

    override fun onResume() {
        super.onResume()
        if (!::adapter.isInitialized) return
        updateActivationState()
        // 回到前台（例如从授权弹窗返回）必须从服务重新读一次：
        // 只 notifyDataSetChanged 会继续显示旧的授权集，导致刚撤销/重授的应用列表不更新。
        if (isServiceAvailable()) viewModel.load()
        adapter.notifyDataSetChanged()
        // Dhizuku 列表同理：授权弹窗、系统设置或外部 owner 都可能改动白名单。
        refreshDhizuku()
    }

    /** 服务是否可用（未激活时不能问服务要 Shizako 应用列表） */
    private fun isServiceAvailable(): Boolean = try {
        Shizuku.pingBinder()
    } catch (e: Throwable) {
        false
    }

    /**
     * 统一列表的可见性：
     * - 服务在线：显示列表（空列表由 EmptyViewHolder 兜底）；
     * - 服务离线但有 Dhizuku 应用：继续显示列表，并在顶部挂离线提示条；
     * - 服务离线且无任何可显示应用：整页显示「请先激活」。
     */
    private fun updateActivationState() {
        val binding = binding ?: return
        val available = isServiceAvailable()
        // 服务掉线后旧的 Shizuku 应用列表不能继续留在统一列表里：下拉刷新 / onResume 时
        // binder 死亡回调可能还没到，这里先清掉再重建成「仅 Dhizuku 应用」。
        if (!available && shizakoPackages.isNotEmpty()) {
            shizakoPackages = emptyList()
            rebuildList()
            return
        }
        val showList = available || dhizukuApps.isNotEmpty()
        binding.activationPrompt.isVisible = !showList
        binding.swipeRefresh.isVisible = showList
        binding.appsOfflineBanner.isVisible = !available && showList
        if (!showList || !available) {
            binding.swipeRefresh.isRefreshing = false
        }
        if (!showList) {
            pullProgress = 0f
        }
        updateLoadingIndicator()
        if (binding.activationPrompt.isVisible) {
            binding.activationPrompt.post { applyActivationPromptTextColors() }
        }
        binding.appBar.post { applyAppsToolbarColors() }
    }

    /**
     * 顶部 Material 3 LoadingIndicator：
     * - 下拉过程中随手势进度淡入并向下位移；
     * - 松手刷新期间固定在顶部持续播放波浪形变。
     */
    private fun updateLoadingIndicator() {
        val binding = binding ?: return
        val indicator = binding.loadingIndicator
        val refreshing = binding.swipeRefresh.isRefreshing
        val progress = if (refreshing) 1f else pullProgress.coerceIn(0f, 1f)
        val visible = refreshing || progress > 0.01f
        indicator.isVisible = visible
        if (!visible) return
        val density = resources.displayMetrics.density
        indicator.alpha = if (refreshing) 1f else 0.3f + 0.7f * progress
        indicator.translationY = (1f - progress) * -36f * density
        val scale = 0.82f + 0.18f * progress
        indicator.scaleX = scale
        indicator.scaleY = scale
    }

    /**
     * 玻璃页的提示层直接压在窗口背景上，按该区域背后的图片选黑白字，
     * 不沿用全局深色 / 浅色主题。
     */
    private fun applyActivationPromptTextColors() {
        val binding = binding ?: return
        if (!moe.shizuku.manager.app.ThemeHelper.isGlassPipeline()) return
        val sample = AdaptiveTextHelper.resolveBehind(binding.activationPrompt) ?: return
        binding.activationPromptTitle.setTextColor(sample.colors.title)
        binding.activationPromptBody.setTextColor(sample.colors.body)
        binding.activationPromptIcon.setColorFilter(sample.colors.title)
        binding.activationPromptAction.setTextColor(sample.colors.title)
    }

    /** 玻璃顶栏直接透出背景，标题和菜单图标也要按顶栏区域明暗切换。 */
    private fun applyAppsToolbarColors() {
        val binding = binding ?: return
        if (!moe.shizuku.manager.app.ThemeHelper.isGlassPipeline()) return
        val color = AdaptiveTextHelper.resolveBehind(binding.appBar)?.colors?.title ?: return
        val tint = ColorStateList.valueOf(color)
        binding.toolbar.setTitleTextColor(color)
        binding.toolbar.navigationIcon?.setTint(color)
        binding.toolbar.overflowIcon?.setTint(color)
        for (index in 0 until binding.toolbar.menu.size()) {
            val item = binding.toolbar.menu.getItem(index)
            MenuItemCompat.setIconTintList(item, tint)
            item.icon?.setTint(color)
        }
    }

    // ---------------- 数据合并 ----------------

    /**
     * 把 Shizako 服务返回的应用与本地扫描到的 Dhizuku 支持应用合并成一张表。
     * 同一个包（同 uid）同时支持两边时只保留一行，并同时带上两枚通道徽章。
     */
    private fun rebuildList() {
        if (!::adapter.isInitialized) return
        val pm = context?.packageManager
        val dhizukuKeys = HashSet<String>()
        for (d in dhizukuApps) {
            dhizukuKeys.add("${d.packageName}@${d.uid}")
        }
        val merged = ArrayList<ManagedApp>()
        val seen = HashSet<String>()
        for (pi in shizakoPackages) {
            val ai = pi.applicationInfo ?: continue
            val pkg = pi.packageName ?: continue
            val key = "$pkg@${ai.uid}"
            if (!seen.add(key)) continue
            val label = runCatching { pm?.getApplicationLabel(ai)?.toString() }
                .getOrNull()?.takeIf { it.isNotEmpty() } ?: pkg
            merged.add(
                ManagedApp(
                    packageName = pkg,
                    uid = ai.uid,
                    label = label,
                    packageInfo = pi,
                    shizakoSupported = true,
                    dhizukuSupported = dhizukuKeys.contains(key),
                )
            )
        }
        for (d in dhizukuApps) {
            val key = "${d.packageName}@${d.uid}"
            val info = d.info ?: continue
            if (!seen.add(key)) continue
            val pi = PackageInfo().apply {
                packageName = d.packageName
                applicationInfo = info
            }
            merged.add(
                ManagedApp(
                    packageName = d.packageName,
                    uid = d.uid,
                    label = d.label,
                    packageInfo = pi,
                    shizakoSupported = false,
                    dhizukuSupported = true,
                )
            )
        }
        merged.sortWith(compareBy({ it.label.lowercase(Locale.ROOT) }, { it.packageName }))
        adapter.updateData(merged)
        updateActivationState()
    }

    /**
     * 刷新 Dhizuku 支持列表（纯查询，后台线程）。
     *
     * 先一次性清掉已卸载应用的残留授权再读列表；完成后合并进统一列表。
     * 查询失败时保留旧数据，不把页面清空。
     */
    private fun refreshDhizuku() {
        val context = context ?: return
        val seq = ++dhizukuRefreshSeq
        val appContext = context.applicationContext
        Thread {
            runCatching {
                pruneUninstalledDhizukuGrants(appContext.packageManager)
                val apps = loadDhizukuApps(appContext.packageManager)
                activity?.runOnUiThread {
                    if (seq == dhizukuRefreshSeq && isAdded) {
                        dhizukuApps = apps
                        rebuildList()
                        updateBatchBar()
                    }
                }
            }
        }.start()
    }

    // ---------------- F1/F2/F3/F5/F7：多选 / 批量 / 模板 ----------------

    private fun setupBatchBar() {
        val binding = binding ?: return
        binding.batchCancel.setOnClickListener { exitSelectionMode() }
        binding.batchSelectAll.setOnClickListener { adapter.selectAll() }
        binding.batchInvert.setOnClickListener { adapter.invertSelection() }
        // 悬浮胶囊底栏：MD3 用不透明 surface；玻璃风格只铺一层淡玻璃，
        // 不能继续使用 colorSurface，否则会在壁纸上留下整块实色。
        val radius = 18f * resources.displayMetrics.density
        val glass = moe.shizuku.manager.app.ThemeHelper.isGlassPipeline()
        val fill = if (glass) {
            requireContext().getColor(R.color.glass_card_fill_top)
        } else {
            runCatching {
                rikka.core.util.ResourceUtils.resolveColor(
                    requireContext().theme,
                    com.google.android.material.R.attr.colorSurface,
                )
            }.getOrNull() ?: 0
        }
        binding.batchBar.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(fill)
            if (glass) {
                setStroke(
                    (0.8f * resources.displayMetrics.density).toInt().coerceAtLeast(1),
                    requireContext().getColor(R.color.glass_card_stroke),
                )
            }
        }

        binding.batchGrant.setOnClickListener { startBatch(BatchType.GRANT) }
        binding.batchRevoke.setOnClickListener { startBatch(BatchType.REVOKE) }
        binding.batchTemplate.setOnClickListener { startTemplateApply() }

        // 返回键：多选态下先退出多选（规格 F1），否则走正常返回
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            val selecting = ::adapter.isInitialized && adapter.isSelectionMode
            if (selecting) {
                exitSelectionMode()
            } else {
                isEnabled = false
                requireActivity().onBackPressedDispatcher.onBackPressed()
            }
        }
    }

    private fun enterSelectionMode() {
        if (!::adapter.isInitialized || !adapter.hasData()) return
        adapter.setSelectionMode(true)
        updateBatchBar()
    }

    private fun exitSelectionMode() {
        if (::adapter.isInitialized && adapter.isSelectionMode) {
            adapter.setSelectionMode(false)
        }
        updateBatchBar()
    }

    private fun updateBatchBar() {
        val binding = binding ?: return
        if (!::adapter.isInitialized) return
        val selecting = adapter.isSelectionMode
        binding.batchBar.isVisible = selecting
        if (!selecting) {
            binding.toolbarLayout.title = getString(R.string.home_app_management_title)
            return
        }
        val count = adapter.selectedCount()
        binding.toolbarLayout.title = getString(R.string.batch_selected_count, count)
        val has = count > 0
        binding.batchGrant.isEnabled = has
        binding.batchRevoke.isEnabled = has
        binding.batchTemplate.isEnabled = has
        binding.batchBar.post { applyBatchBarTextColors() }
    }

    private fun applyBatchBarTextColors() {
        val binding = binding ?: return
        if (!moe.shizuku.manager.app.ThemeHelper.isGlassPipeline()) return
        val color = AdaptiveTextHelper.resolveBehind(binding.batchBar)?.colors?.title ?: return
        listOf(
            binding.batchSelectAll,
            binding.batchInvert,
            binding.batchGrant,
            binding.batchRevoke,
            binding.batchTemplate,
            binding.batchCancel,
        ).forEach { it.setTextColor(color) }
    }

    private fun toBatchApps(apps: List<ManagedApp>): List<BatchApp> =
        apps.map { BatchApp(it.packageName, it.uid, it.label) }

    /** F2/F3：批量授予或撤销（执行前一定先经 F4 确认框）。 */
    private fun startBatch(type: BatchType) {
        val activity = activity ?: return
        val selected = adapter.selectedApps()
        if (selected.isEmpty()) return
        val shizako = selected.filter { it.shizakoSupported }
        val dhizuku = selected.filter { it.dhizukuSupported }
        when {
            shizako.isNotEmpty() && dhizuku.isEmpty() -> runShizakoBatch(activity, type, shizako)
            dhizuku.isNotEmpty() && shizako.isEmpty() -> runDhizukuBatch(activity, type, dhizuku)
            shizako.isNotEmpty() && dhizuku.isNotEmpty() ->
                chooseBatchChannel(activity, type, shizako, dhizuku)
        }
    }

    private fun runShizakoBatch(activity: Activity, type: BatchType, apps: List<ManagedApp>) {
        BatchFlow.run(
            activity,
            BatchFlow.Request(type, BatchTarget.SHIZUKU, toBatchApps(apps)),
        ) { onBatchFinished() }
    }

    private fun runDhizukuBatch(activity: Activity, type: BatchType, apps: List<ManagedApp>) {
        if (type == BatchType.GRANT) {
            // F3：先选委派 scopes，再把同一组应用到所有选中应用
            BatchFlow.pickScopes(activity, emptySet()) { scopes ->
                BatchFlow.run(
                    activity,
                    BatchFlow.Request(
                        BatchType.GRANT,
                        BatchTarget.DHIZUKU_DELEGATE,
                        toBatchApps(apps),
                        scopes,
                    ),
                ) { onBatchFinished() }
            }
        } else {
            BatchFlow.run(
                activity,
                BatchFlow.Request(type, BatchTarget.DHIZUKU_DELEGATE, toBatchApps(apps)),
            ) { onBatchFinished() }
        }
    }

    /**
     * 选中的应用同时覆盖两条通道时，先问这次批量落到哪条通道；
     * 只选了一类通道时直接走，不弹多余的框（递进披露）。
     */
    private fun chooseBatchChannel(
        activity: Activity,
        type: BatchType,
        shizako: List<ManagedApp>,
        dhizuku: List<ManagedApp>,
    ) {
        val items = arrayOf(
            getString(R.string.batch_choose_channel_shizako, shizako.size),
            getString(R.string.batch_choose_channel_dhizuku, dhizuku.size),
        )
        com.google.android.material.dialog.MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.batch_choose_channel_title)
            .setItems(items) { _, which ->
                if (which == 0) runShizakoBatch(activity, type, shizako)
                else runDhizukuBatch(activity, type, dhizuku)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .also { moe.shizuku.manager.ui.glass.GlassWindow.applyIfGlass(it) }
    }

    /** F7：模板套用（差异预览 → 只新增）。模板会同时处理 Shizako 权限与 Dhizuku 委派。 */
    private fun startTemplateApply() {
        val activity = activity ?: return
        val selected = adapter.selectedApps()
        if (selected.isEmpty()) return
        BatchFlow.pickTemplateAndApply(activity, toBatchApps(selected)) { onBatchFinished() }
    }

    private fun onBatchFinished() {
        exitSelectionMode()
        if (isServiceAvailable()) viewModel.load()
        refreshDhizuku()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        binding = null
    }
}
