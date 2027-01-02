package moe.shizuku.manager.management

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.widget.SearchView
import androidx.activity.addCallback
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.view.isVisible
import androidx.core.view.MenuItemCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView.AdapterDataObserver
import moe.shizuku.manager.MainActivity
import moe.shizuku.manager.R
import moe.shizuku.manager.activation.ActivationRunner
import moe.shizuku.manager.app.AdaptiveTextHelper
import moe.shizuku.manager.batch.BatchApp
import moe.shizuku.manager.batch.BatchFlow
import moe.shizuku.manager.batch.BatchTarget
import moe.shizuku.manager.batch.BatchType
import moe.shizuku.manager.batch.TemplateListActivity
import moe.shizuku.manager.databinding.FragmentAppsBinding
import moe.shizuku.manager.dhizuku.DhizukuApp
import moe.shizuku.manager.dhizuku.DhizukuAdminState
import moe.shizuku.manager.dhizuku.DhizukuAppsScreen
import moe.shizuku.manager.dhizuku.DhizukuOwnershipTransfer
import moe.shizuku.manager.dhizuku.DhizukuSettings
import moe.shizuku.manager.dhizuku.DhizukuTransferResult
import moe.shizuku.manager.dhizuku.DhizukuTransferTarget
import moe.shizuku.manager.dhizuku.loadDhizukuApps
import moe.shizuku.manager.dhizuku.pruneUninstalledDhizukuGrants
import moe.shizuku.manager.ui.glass.GlassOptionSlider
import moe.shizuku.manager.ui.hint.HintStyle
import moe.shizuku.manager.ui.hint.resolveHintPalette
import moe.shizuku.manager.ui.theme.setShizakoContent
import rikka.lifecycle.Status
import rikka.recyclerview.fixEdgeEffect
import rikka.shizuku.Shizuku
import java.util.Objects

/**
 * KernelSU 风格「应用管理」Tab：大标题折叠栏 + 搜索 + 下拉刷新 + 授权应用列表。
 * 逻辑迁移自原 ApplicationManagementActivity。
 *
 * 服务没在跑（还没激活）时整个列表换成「请先激活」提示 —— 列表里的每一项都要问服务
 * 「这个应用授权了吗」，没有 binder 时问不了，也不该让主人看到一堆空开关。
 */
class AppsFragment : Fragment() {

    private val viewModel by appsViewModel()
    private lateinit var adapter: AppsAdapter

    private var binding: FragmentAppsBinding? = null

    /** 顶部两页：0 = Shizako 应用 / 1 = Dhizuku 应用（Compose 滑块驱动） */
    private var selectedPage by mutableStateOf(0)

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        // 服务起来了：自动加载列表
        view?.post {
            updateActivationState()
            viewModel.load()
        }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        view?.post {
            adapter.updateData(emptyList())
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
        adapter = AppsAdapter(requireContext())
        // F1：多选状态变化 → 更新标题「已选 N 项」与底部操作栏
        adapter.setListener(object : AppsAdapter.Listener {
            override fun onSelectionChanged() {
                updateBatchBar()
            }

            override fun onEnterSelectionMode() {
                updateBatchBar()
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
                    adapter.updateData(it.data)
                }
                Status.ERROR -> {
                    binding.swipeRefresh.isRefreshing = false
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

        binding.swipeRefresh.setOnRefreshListener {
            if (isServiceAvailable()) {
                viewModel.load()
            } else {
                binding.swipeRefresh.isRefreshing = false
                updateActivationState()
            }
        }

        // 未激活提示里的「去激活」按钮
        binding.activationPromptAction.setOnClickListener {
            it.context.startActivity(
                MainActivity.destinationIntent(it.context, R.id.activation_fragment)
            )
        }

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

        // 两页：Shizako 授权应用 / Dhizuku 授权应用（与设置里「界面风格」同款 Compose 滑块）
        setupSegmentedHeader()

        setupDhizukuPage()

        adapter.registerAdapterDataObserver(object : AdapterDataObserver() {
            override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) {
                if (isServiceAvailable()) viewModel.load(true)
            }
        })

        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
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
        // Dhizuku 页同样不能靠 30 秒缓存跳过：授权弹窗、系统设置或外部 owner 都可能改动白名单，
        // 查询完全在后台线程做，不会阻塞回前台动画。
        if (selectedPage == 1) refreshDhizuku()
    }

    /** 服务是否可用（未激活时不能问服务要列表，也不该绑定开关状态） */
    private fun isServiceAvailable(): Boolean = try {
        Shizuku.pingBinder()
    } catch (e: Throwable) {
        false
    }

    /** 未激活：只显示「请先激活」提示；已激活：显示列表（Dhizuku 页不受影响） */
    private fun updateActivationState() {
        val binding = binding ?: return
        val available = isServiceAvailable()
        val onFirstPage = selectedPage <= 0

        binding.activationPrompt.isVisible = !available && onFirstPage
        binding.swipeRefresh.isVisible = available && onFirstPage
        if (!available || !onFirstPage) {
            binding.swipeRefresh.isRefreshing = false
        }
        if (binding.activationPrompt.isVisible) {
            binding.activationPrompt.post { applyActivationPromptTextColors() }
        }
        binding.appBar.post { applyAppsToolbarColors() }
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

    // ---------------- F1/F2/F3/F5/F7：多选 / 批量 / 模板 ----------------

    /** Dhizuku 页自己的多选状态（与 Shizako 页**互不影响**，规格 F1） */
    private var dhizukuSelectionMode by mutableStateOf(false)
    private var dhizukuSelectedUids by mutableStateOf<Set<Int>>(emptySet())

    private fun isDhizukuPage(): Boolean = selectedPage == 1

    private fun setupBatchBar() {
        val binding = binding ?: return
        binding.batchCancel.setOnClickListener { exitSelectionMode() }
        binding.batchSelectAll.setOnClickListener {
            if (isDhizukuPage()) {
                dhizukuSelectedUids = dhizukuApps.map { it.uid }.toSet()
                updateBatchBar()
            } else {
                adapter.selectAll()
            }
        }
        binding.batchInvert.setOnClickListener {
            if (isDhizukuPage()) {
                val all = dhizukuApps.map { it.uid }.toSet()
                dhizukuSelectedUids = all - dhizukuSelectedUids
                updateBatchBar()
            } else {
                adapter.invertSelection()
            }
        }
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
            val selecting = if (isDhizukuPage()) dhizukuSelectionMode else adapter.isSelectionMode
            if (selecting) {
                exitSelectionMode()
            } else {
                isEnabled = false
                requireActivity().onBackPressedDispatcher.onBackPressed()
            }
        }
    }

    private fun enterSelectionMode() {
        if (isDhizukuPage()) {
            if (dhizukuApps.isEmpty()) {
                Toast.makeText(context, R.string.dhizuku_manage_empty, Toast.LENGTH_SHORT).show()
                return
            }
            dhizukuSelectedUids = emptySet()
            dhizukuSelectionMode = true
        } else {
            if (!isServiceAvailable()) {
                updateActivationState()
                return
            }
            adapter.setSelectionMode(true)
        }
        updateBatchBar()
    }

    private fun exitSelectionMode() {
        if (isDhizukuPage()) {
            dhizukuSelectionMode = false
            dhizukuSelectedUids = emptySet()
        } else if (::adapter.isInitialized) {
            adapter.setSelectionMode(false)
        }
        updateBatchBar()
    }

    private fun updateBatchBar() {
        val binding = binding ?: return
        if (!::adapter.isInitialized) return
        val selecting = if (isDhizukuPage()) dhizukuSelectionMode else adapter.isSelectionMode
        binding.batchBar.isVisible = selecting
        if (!selecting) {
            binding.toolbarLayout.title = getString(R.string.home_app_management_title)
            return
        }
        val count = if (isDhizukuPage()) dhizukuSelectedUids.size else adapter.selectedCount()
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

    private fun selectedBatchApps(): List<BatchApp> {
        if (isDhizukuPage()) {
            return dhizukuApps.filter { it.uid in dhizukuSelectedUids }
                .map { BatchApp(it.packageName, it.uid, it.label) }
        }
        val context = context ?: return emptyList()
        val pm = context.packageManager
        return adapter.selectedPackages().mapNotNull { pi ->
            val info = pi.applicationInfo ?: return@mapNotNull null
            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pi.packageName)
            BatchApp(pi.packageName, info.uid, label)
        }
    }

    /** F2/F3：批量授予或撤销（执行前一定先经 F4 确认框）。 */
    private fun startBatch(type: BatchType) {
        val activity = activity ?: return
        val apps = selectedBatchApps()
        if (apps.isEmpty()) return
        if (isDhizukuPage()) {
            if (type == BatchType.GRANT) {
                // F3：先选委派 scopes，再把同一组应用到所有选中应用
                BatchFlow.pickScopes(activity, emptySet()) { scopes ->
                    BatchFlow.run(
                        activity,
                        BatchFlow.Request(BatchType.GRANT, BatchTarget.DHIZUKU_DELEGATE, apps, scopes),
                    ) { onBatchFinished() }
                }
            } else {
                BatchFlow.run(
                    activity,
                    BatchFlow.Request(BatchType.REVOKE, BatchTarget.DHIZUKU_DELEGATE, apps),
                ) { onBatchFinished() }
            }
        } else {
            BatchFlow.run(
                activity,
                BatchFlow.Request(type, BatchTarget.SHIZUKU, apps),
            ) { onBatchFinished() }
        }
    }

    /** F7：模板套用（差异预览 → 只新增）。 */
    private fun startTemplateApply() {
        val activity = activity ?: return
        val apps = selectedBatchApps()
        if (apps.isEmpty()) return
        BatchFlow.pickTemplateAndApply(activity, apps) { onBatchFinished() }
    }

    private fun onBatchFinished() {
        exitSelectionMode()
        if (isServiceAvailable()) viewModel.load()
        refreshDhizuku()
    }

    /**
     * 顶部两页滑块（Shizako 应用 / Dhizuku 应用）：
     * 照搬设置里「界面风格」那一项 —— 玻璃风格用 GlassOptionSlider（可拖动 + 弹簧吸附），
     * MD3 用 M3 分段按钮；配色走同一份 HintPalette（强调色 + onAccent + variant）。
     */
    private fun setupSegmentedHeader() {
        val binding = binding ?: return

        binding.appsSegmented.setShizakoContent {
            val style = moe.shizuku.manager.ui.style.UiStyle.current
            val palette = remember(style) { resolveHintPalette(requireContext()) }
            val adaptive = remember(style) {
                AdaptiveTextHelper.resolveBehind(binding.appsSegmented)
            }
            val backgroundIsDark = adaptive?.luminance?.let {
                it <= AdaptiveTextHelper.DEFAULT_LUMINANCE_THRESHOLD
            }
            val glassText = when (backgroundIsDark) {
                true -> Color.White.copy(alpha = 0.84f)
                false -> Color.Black.copy(alpha = 0.78f)
                null -> palette.variant
            }
            val glassTrack = when (backgroundIsDark) {
                true -> Color.White.copy(alpha = 0.10f)
                false -> Color.Black.copy(alpha = 0.08f)
                null -> Color.White.copy(alpha = 0.10f)
            }
            val glassEdge = when (backgroundIsDark) {
                true -> Color.White.copy(alpha = 0.38f)
                false -> Color.Black.copy(alpha = 0.24f)
                null -> Color.White.copy(alpha = 0.38f)
            }
            val labels = listOf(
                getString(R.string.apps_tab_shizako),
                getString(R.string.apps_tab_dhizuku),
            )
            val onSelected: (Int) -> Unit = { index ->
                if (index != selectedPage) {
                    selectedPage = index
                    showPage(index == 1)
                }
            }

            if (palette.style == HintStyle.GLASS) {
                // 和设置里「界面风格」同款：玻璃滑块，拖动 + 点击 + 弹簧吸附
                GlassOptionSlider(
                    options = labels,
                    selectedIndex = selectedPage.coerceIn(0, labels.lastIndex),
                    onSelected = onSelected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    thumbColor = palette.accent,
                    thumbContentColor = palette.onAccent,
                    unselectedContentColor = glassText,
                    trackColor = glassTrack,
                    edgeColor = glassEdge,
                )
            } else {
                // MD3：官方 Material 3 Expressive 单选 ButtonGroup（替代旧版 SegmentedButton）
                moe.shizuku.manager.ui.md3.Md3SingleChoiceButtonGroup(
                    labels = labels,
                    selectedIndex = selectedPage.coerceIn(0, labels.lastIndex),
                    onSelected = onSelected,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    // ---------------- 第二页：Dhizuku 授权管理 ----------------

    private var dhizukuApps by mutableStateOf<List<DhizukuApp>>(emptyList())
    private var dhizukuAdminState by mutableStateOf(DhizukuAdminState.NONE)
    private var dhizukuExternalOwnerLabel by mutableStateOf<String?>(null)
    private var dhizukuTransferSupported by mutableStateOf(false)
    private var dhizukuActivating by mutableStateOf(false)
    /** 正在撤销 Device Owner（issue #12） */
    private var dhizukuClearingOwner by mutableStateOf(false)
    /** 正在撤销普通 Device Admin（非 Device Owner） */
    private var dhizukuClearingAdmin by mutableStateOf(false)
    /** 正在把 Shizako 的设备所有者转出给其它应用 */
    private var dhizukuTransferringOut by mutableStateOf(false)
    private val dhizukuListState = LazyListState()

    /** 刷新序号：后台加载完成后只有"最新一次"的结果会被采用 */
    private var dhizukuRefreshSeq = 0

    private fun showPage(dhizuku: Boolean) {
        val binding = binding ?: return
        // 和页面转场同一组曲线：新页淡入 + 从右侧轻滑 12dp，旧页反向淡出
        val offset = 12f * resources.displayMetrics.density
        val interpolator = android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)
        val inView = if (dhizuku) binding.dhizukuContainer else binding.pageShizako
        val outView = if (dhizuku) binding.pageShizako else binding.dhizukuContainer

        outView.animate().cancel()
        inView.animate().cancel()
        outView.animate()
            .alpha(0f)
            .translationX(-offset)
            .setDuration(160)
            .setInterpolator(interpolator)
            .withEndAction { if (outView.alpha == 0f) outView.visibility = View.GONE }
            .start()
        inView.visibility = View.VISIBLE
        inView.alpha = 0f
        inView.translationX = offset
        inView.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(200)
            .setInterpolator(interpolator)
            .start()

        updateActivationState()
        // 切页：底部操作栏跟随当前页自己的多选状态（两页独立）
        updateBatchBar()
        // 【性能】切页不再重复加载：Dhizuku 列表走缓存 ——
        // 打开页时加载一次；只有授权变更 / 回前台（数据过期）才刷新；切页瞬间零查询。
    }

    private fun setupDhizukuPage() {
        val binding = binding ?: return
        val composeView = androidx.compose.ui.platform.ComposeView(requireContext()).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        binding.dhizukuContainer.addView(composeView)
        composeView.setShizakoContent {
            val style = moe.shizuku.manager.ui.style.UiStyle.current
            val palette = androidx.compose.runtime.remember(style) {
                moe.shizuku.manager.ui.hint.resolveHintPalette(requireContext())
            }
            DhizukuAppsScreen(
                palette = palette,
                listState = dhizukuListState,
                adminState = dhizukuAdminState,
                externalOwnerLabel = dhizukuExternalOwnerLabel,
                transferSupported = dhizukuTransferSupported,
                apps = dhizukuApps,
                activating = dhizukuActivating,
                clearingDeviceOwner = dhizukuClearingOwner,
                clearingDeviceAdmin = dhizukuClearingAdmin,
                onRevoke = ::revokeDhizuku,
                onGrant = ::grantDhizuku,
                onRefresh = { refreshDhizuku() },
                onActivate = ::activateDhizuku,
                onViewCommand = ::showDhizukuCommand,
                onClearDeviceOwner = ::clearDhizukuOwner,
                onClearDeviceAdmin = ::clearDhizukuAdmin,
                onClearProfileOwner = ::clearDhizukuProfileOwner,
                transferringOut = dhizukuTransferringOut,
                onTransferOut = ::chooseDhizukuTransferTarget,
                onCollapsedChange = { expanded -> binding.appBar.setExpanded(expanded, true) },
                // F1：Dhizuku 页的多选（与 Shizako 页独立维护）
                selectionMode = dhizukuSelectionMode,
                selectedUids = dhizukuSelectedUids,
                onEnterSelection = { enterSelectionMode() },
                onToggleSelection = { app ->
                    dhizukuSelectedUids = if (app.uid in dhizukuSelectedUids) {
                        dhizukuSelectedUids - app.uid
                    } else {
                        dhizukuSelectedUids + app.uid
                    }
                    updateBatchBar()
                },
                onOpenTemplates = {
                    startActivity(Intent(requireContext(), TemplateListActivity::class.java))
                },
            )
        }
        refreshDhizuku()
    }

    /**
     * 刷新 Dhizuku 授权列表（带缓存）。
     *
     * 【性能】① 查询走 PackageManager 的 IPC，以前在 UI 线程上跑 —— 正好落在切页那一瞬间，
     * 会卡一下；现在整段挪到后台线程，回主线程只做状态赋值（序号防串场）。
     * ② 切页本身不重复加载；回前台、授权变更或用户点「重新加载」时会重新查询。
     * 不再用 30 秒缓存跳过回前台刷新，否则从授权弹窗返回会继续显示旧列表。
     * 列表保持"旧数据直到新数据就绪"，过程里不会闪空态。
     */
    private fun refreshDhizuku() {
        val context = context ?: return
        val seq = ++dhizukuRefreshSeq
        val appContext = context.applicationContext
        Thread {
            // 用真实管理身份而不是 isActive：软开关关掉后仍要能从这里退出（issue #12）
            val adminState = DhizukuSettings.adminState(appContext)
            val externalOwner = DhizukuOwnershipTransfer.findExternalDeviceOwner(appContext)
            // 先一次性清掉已卸载应用的残留授权，再读列表（纯查询）；清理只在确认无包时发生
            pruneUninstalledDhizukuGrants(appContext.packageManager)
            val apps = loadDhizukuApps(appContext.packageManager)
            activity?.runOnUiThread {
                // 期间又刷新过 / 页面已销毁：丢弃这次结果
                if (seq == dhizukuRefreshSeq && isAdded) {
                    dhizukuAdminState = adminState
                    dhizukuExternalOwnerLabel = externalOwner?.label
                    dhizukuTransferSupported =
                        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P
                    dhizukuApps = apps
                    // 授权在别处被撤销 / 应用被卸载：多选集合里不能留已经不存在的 uid
                    val alive = apps.mapTo(HashSet()) { it.uid }
                    if (!alive.containsAll(dhizukuSelectedUids)) {
                        dhizukuSelectedUids = dhizukuSelectedUids.filter { it in alive }.toSet()
                    }
                    if (dhizukuSelectionMode && apps.isEmpty()) {
                        dhizukuSelectionMode = false
                    }
                    updateBatchBar()
                }
            }
        }.start()
    }

    private fun revokeDhizuku(app: DhizukuApp) {
        val context = context ?: return
        com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle(R.string.dhizuku_revoke_title)
            .setMessage(getString(R.string.dhizuku_revoke_message, app.label))
            .setPositiveButton(R.string.dhizuku_revoke_confirm) { _, _ ->
                DhizukuSettings.revoke(app.uid)
                refreshDhizuku()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .also { moe.shizuku.manager.ui.glass.GlassWindow.applyIfGlass(it) }
    }

    /**
     * 给一个支持 Dhizuku 但还没授权的应用直接授权（写入本地白名单）。
     *
     * 白名单本身不区分激活状态，Provider 在给 binder 前会重新校验 Device Owner 与
     * 软开关，所以这里不做额外的激活检查 —— 与 Shizako 页的开关语义一致。
     */
    private fun grantDhizuku(app: DhizukuApp) {
        DhizukuSettings.grant(app.uid)
        refreshDhizuku()
    }

    /** 激活设备所有者：和激活页同一个命令、同一套反馈 */
    private fun activateDhizuku() {
        val context = context ?: return
        // 「Dhizuku 模式」关掉后不允许再激活（否则开关只是 UI 假象）
        if (!DhizukuSettings.isModeEnabled()) {
            Toast.makeText(context, R.string.dhizuku_mode_off_toast, Toast.LENGTH_SHORT).show()
            return
        }
        if (dhizukuActivating) return
        dhizukuActivating = true
        val appContext = context.applicationContext ?: context
        // 外部 owner 发现（activeAdmins / isDeviceOwnerApp / resolveContentProvider）与
        // 所有权转移都是 Binder IPC，不能在主线程做（与 refreshDhizuku 的教训一致）。
        Thread {
            val externalOwner = DhizukuOwnershipTransfer.findExternalDeviceOwner(appContext)
            if (
                externalOwner != null &&
                android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P
            ) {
                activity?.runOnUiThread {
                    dhizukuActivating = false
                    refreshDhizuku()
                    Toast.makeText(
                        appContext,
                        R.string.dhizuku_transfer_unsupported,
                        Toast.LENGTH_LONG,
                    ).show()
                }
            } else if (externalOwner != null) {
                val result = DhizukuOwnershipTransfer.transfer(appContext, externalOwner)
                activity?.runOnUiThread {
                    dhizukuActivating = false
                    refreshDhizuku()
                    when (result) {
                        DhizukuTransferResult.Success -> Toast.makeText(
                            appContext,
                            R.string.dhizuku_transfer_success,
                            Toast.LENGTH_LONG,
                        ).show()
                        is DhizukuTransferResult.Failure -> Toast.makeText(
                            appContext,
                            getString(
                                R.string.home_dhizuku_activate_failed,
                                getString(DhizukuOwnershipTransfer.messageRes(result)),
                            ),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            } else {
                val result = ActivationRunner.run(DhizukuSettings.setDeviceOwnerCommand)
                activity?.runOnUiThread {
                    dhizukuActivating = false
                    refreshDhizuku()
                    if (result.success || DhizukuSettings.isActive(appContext)) {
                        Toast.makeText(appContext, R.string.home_dhizuku_activate_success, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(
                            appContext,
                            getString(
                                R.string.home_dhizuku_activate_failed,
                                result.output.ifEmpty { "unknown error" }.lineSequence().firstOrNull() ?: "",
                            ),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }
        }.start()
    }

    /**
     * 选择接收设备所有者的应用：后台枚举候选（Binder / PackageManager 查询），主线程弹选择框。
     */
    private fun chooseDhizukuTransferTarget() {
        val context = context ?: return
        if (dhizukuTransferringOut) return
        val appContext = context.applicationContext ?: context
        Thread {
            val targets = DhizukuOwnershipTransfer.findTransferTargets(appContext)
            activity?.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                if (targets.isEmpty()) {
                    Toast.makeText(
                        appContext,
                        R.string.dhizuku_transfer_out_no_target,
                        Toast.LENGTH_LONG,
                    ).show()
                    return@runOnUiThread
                }
                val labels = targets
                    .map { "${it.label} - ${it.packageName}" }
                    .toTypedArray()
                com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
                    .setTitle(R.string.dhizuku_transfer_out_title)
                    .setItems(labels) { _, which ->
                        confirmDhizukuTransferOut(targets[which])
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                    .also { moe.shizuku.manager.ui.glass.GlassWindow.applyIfGlass(it) }
            }
        }.start()
    }

    private fun confirmDhizukuTransferOut(target: DhizukuTransferTarget) {
        val context = context ?: return
        if (dhizukuTransferringOut) return
        com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle(R.string.dhizuku_transfer_out_confirm_title)
            .setMessage(getString(R.string.dhizuku_transfer_out_confirm_message, target.label))
            .setPositiveButton(R.string.dhizuku_transfer_out_confirm_action) { _, _ ->
                startDhizukuTransferOut(target)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .also { moe.shizuku.manager.ui.glass.GlassWindow.applyIfGlass(it) }
    }

    private fun startDhizukuTransferOut(target: DhizukuTransferTarget) {
        val context = context ?: return
        if (dhizukuTransferringOut) return
        dhizukuTransferringOut = true
        val appContext = context.applicationContext ?: context
        val targetLabel = target.label
        Thread {
            val result = DhizukuOwnershipTransfer.transferTo(appContext, target)
            activity?.runOnUiThread {
                dhizukuTransferringOut = false
                refreshDhizuku()
                when (result) {
                    DhizukuTransferResult.Success -> Toast.makeText(
                        appContext,
                        getString(R.string.dhizuku_transfer_out_success, targetLabel),
                        Toast.LENGTH_LONG,
                    ).show()
                    is DhizukuTransferResult.Failure -> Toast.makeText(
                        appContext,
                        getString(
                            R.string.home_dhizuku_activate_failed,
                            getString(DhizukuOwnershipTransfer.messageRes(result)),
                        ),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }.start()
    }

    /**
     * 撤销 Device Owner（issue #12）。
     *
     * 只有 Device Owner 自己能清掉自己：走 [DhizukuSettings.clearDeviceOwner]，
     * `adb shell dpm remove-active-admin` 对正式包（非 testOnly admin）无效。
     */
    private fun clearDhizukuOwner() {
        val context = context ?: return
        if (dhizukuClearingOwner) return
        com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle(R.string.dhizuku_clear_owner_title)
            .setMessage(R.string.dhizuku_clear_owner_message)
            .setPositiveButton(R.string.dhizuku_clear_owner_action) { _, _ ->
                dhizukuClearingOwner = true
                val appContext = context.applicationContext
                Thread {
                    val error = DhizukuSettings.clearDeviceOwner(appContext)
                    activity?.runOnUiThread {
                        dhizukuClearingOwner = false
                        if (error == null) {
                            Toast.makeText(appContext, R.string.dhizuku_clear_owner_success, Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(
                                appContext,
                                getString(R.string.dhizuku_clear_owner_failed, error),
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                        refreshDhizuku()
                    }
                }.start()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .also { moe.shizuku.manager.ui.glass.GlassWindow.applyIfGlass(it) }
    }

    /** 撤销普通 Device Admin；Device Owner 必须继续走独立的 clearDeviceOwner。 */
    private fun clearDhizukuAdmin() {
        val context = context ?: return
        if (dhizukuClearingAdmin) return
        com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle(R.string.dhizuku_clear_admin_title)
            .setMessage(R.string.dhizuku_clear_admin_message)
            .setPositiveButton(R.string.dhizuku_clear_admin_action) { _, _ ->
                dhizukuClearingAdmin = true
                val appContext = context.applicationContext
                Thread {
                    val error = DhizukuSettings.clearDeviceAdmin(appContext)
                    activity?.runOnUiThread {
                        dhizukuClearingAdmin = false
                        if (error == null) {
                            Toast.makeText(appContext, R.string.dhizuku_clear_admin_success, Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(
                                appContext,
                                getString(R.string.dhizuku_clear_admin_failed, error),
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                        refreshDhizuku()
                    }
                }.start()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .also { moe.shizuku.manager.ui.glass.GlassWindow.applyIfGlass(it) }
    }

    private fun clearDhizukuProfileOwner() {
        val context = context ?: return
        if (dhizukuClearingAdmin) return
        com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle(R.string.dhizuku_clear_profile_owner_title)
            .setMessage(R.string.dhizuku_clear_profile_owner_message)
            .setPositiveButton(R.string.dhizuku_clear_profile_owner_action) { _, _ ->
                dhizukuClearingAdmin = true
                val appContext = context.applicationContext
                Thread {
                    val error = DhizukuSettings.clearProfileOwner(appContext)
                    activity?.runOnUiThread {
                        dhizukuClearingAdmin = false
                        if (error == null) {
                            Toast.makeText(
                                appContext,
                                R.string.dhizuku_clear_profile_owner_success,
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            Toast.makeText(
                                appContext,
                                getString(R.string.dhizuku_clear_profile_owner_failed, error),
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                        refreshDhizuku()
                    }
                }.start()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .also { moe.shizuku.manager.ui.glass.GlassWindow.applyIfGlass(it) }
    }

    private fun showDhizukuCommand() {
        val context = context ?: return
        com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle(R.string.activation_method_action_view_command)
            .setMessage(
                rikka.html.text.HtmlCompat.fromHtml(
                    getString(
                        R.string.home_dhizuku_dialog_view_command_message,
                        // 展示**电脑端**命令（带 adb shell）：设备内那条在设备上跑不了
                        DhizukuSettings.pcSetDeviceOwnerCommand,
                    ),
                ),
            )
            .setPositiveButton(R.string.home_adb_dialog_view_command_copy_button) { _, _ ->
                if (rikka.core.util.ClipboardUtils.put(context, DhizukuSettings.pcSetDeviceOwnerCommand)) {
                    Toast.makeText(
                        context,
                        getString(R.string.toast_copied_to_clipboard, DhizukuSettings.pcSetDeviceOwnerCommand),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
            .also { moe.shizuku.manager.ui.glass.GlassWindow.applyIfGlass(it) }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        binding = null
    }
}
