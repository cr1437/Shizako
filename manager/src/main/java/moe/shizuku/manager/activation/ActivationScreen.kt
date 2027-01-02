package moe.shizuku.manager.activation

import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloat
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import moe.shizuku.manager.R
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.adb.AdbStarter
import moe.shizuku.manager.dhizuku.DhizukuAdminState
import moe.shizuku.manager.starter.ServiceStartHelper
import moe.shizuku.manager.ui.hint.HintCard
import moe.shizuku.manager.ui.hint.HintPage
import moe.shizuku.manager.ui.hint.itemEntrance
import moe.shizuku.manager.ui.hint.HintPalette
import moe.shizuku.manager.ui.hint.HintPrimaryButton
import moe.shizuku.manager.ui.hint.HintSecondaryButton
import moe.shizuku.manager.ui.hint.HintStep
import moe.shizuku.manager.utils.EnvironmentUtils

/** 服务当前跑在什么身份下。 */
enum class ServiceMode { NOT_RUNNING, ROOT, SYSTEM, ADB }

/** 激活页状态，由 Fragment 单向下发。 */
@Immutable
data class ActivationUiState(
    val serviceMode: ServiceMode = ServiceMode.NOT_RUNNING,
    val dhizukuActive: Boolean = false,
    /**
     * 设备**真实**的管理身份（不受「Dhizuku 模式」软开关影响）。
     *
     * Owner 必须优先于普通 Device Admin，否则撤销入口会调用错的系统 API。
     */
    val dhizukuAdminState: DhizukuAdminState = DhizukuAdminState.NONE,
    /** 设置里的「Dhizuku 模式」总开关：关掉时本页按钮要置灰（此前只有引导页做了，本页点了只弹 Toast） */
    val dhizukuModeEnabled: Boolean = true,
    /** 已激活、且提供 Dhizuku Provider 的其它 Device Owner；非空时可直接走协议接管 */
    val externalDhizukuOwnerLabel: String? = null,
    val dhizukuTransferSupported: Boolean = false,
    val rooted: Boolean = false,
    /** Exact Samsung FOTA package is present as uid 1000 with its Main activity. */
    val fotaStartSupported: Boolean = false,
    val activatingDhizuku: Boolean = false,
    /** 正在撤销 Device Owner（issue #12 的退出路径，进行中时按钮转圈/禁用） */
    val clearingDhizuku: Boolean = false,
    /** 正在撤销普通 Device Admin（非 Device Owner） */
    val clearingDhizukuAdmin: Boolean = false,
    /** 正在撤销 Profile Owner（非 Device Owner） */
    val clearingDhizukuProfileOwner: Boolean = false,
    /** 正在把设备所有者转移给其它应用 */
    val transferringDhizukuOut: Boolean = false,
    val supportsWirelessAdb: Boolean = true,
    val isMiui: Boolean = false,
    val adbCommand: String = "",
    /** 本地有可用于连接的 adb 私钥（不代表设备一定还认它，见 [pairingConfirmed]） */
    val paired: Boolean = false,
    /**
     * 是否**确认**配对成功过。
     *
     * 密钥在用户点下「确定」发起配对的那一刻就生成了，配对码错、端口不通、中途取消
     * 都会把它留在本地 —— 只看 [paired] 就显示「已配对」，就会出现「明明没配上、
     * 界面却说已配对」。所以状态显示要认这份成功记录。
     */
    val pairingConfirmed: Boolean = false,
    /** 有「修改安全设置」权限，可以自己开无线调试再启动 */
    val canAutoAdbStart: Boolean = false,
    /** 正在用已配对信息启动服务 */
    val adbStarting: Boolean = false,
) {
    val serviceRunning: Boolean get() = serviceMode != ServiceMode.NOT_RUNNING
}

/**
 * 一站式激活页（Jetpack Compose + 双风格）。
 *
 * 卡片/步骤/按钮全部走 [moe.shizuku.manager.ui.hint] 里的公共组件：
 * MD3 = Material 3 tonal 卡片与 M3 按钮；玻璃 = 半透明玻璃卡片 + 折射描边 + 发光胶囊按钮。
 */
@Composable
fun ActivationScreen(
    state: ActivationUiState,
    palette: HintPalette,
    listState: LazyListState,
    onStartRoot: () -> Unit,
    onStartSystem: () -> Unit,
    onStartPairing: () -> Unit,
    onStartAdbPaired: () -> Unit,
    /** 手动指定端口直连（mDNS 被系统/VPN 拦、或 ADB 已经开在固定端口时用） */
    onManualConnect: (Int) -> Unit,
    onForgetPairing: () -> Unit,
    onOpenDevelopmentSettings: () -> Unit,
    onCopyAdbCommand: () -> Unit,
    onSendAdbCommand: () -> Unit,
    onActivateDhizuku: () -> Unit,
    onViewDhizukuCommand: () -> Unit,
    /** 撤销 Device Owner（issue #12）：成为设备所有者后必须留一条退出路径 */
    onClearDhizukuOwner: () -> Unit,
    /** 撤销普通 Device Admin；只在真实状态为 [DhizukuAdminState.DEVICE_ADMIN] 时可用 */
    onClearDhizukuAdmin: () -> Unit,
    /** 撤销 Profile Owner；只在真实状态为 [DhizukuAdminState.PROFILE_OWNER] 时可用 */
    onClearDhizukuProfileOwner: () -> Unit,
    /** 打开「转移设备所有者」目标选择（Android 9+） */
    onTransferDhizukuOwner: () -> Unit,
    /** 反向转移：把 Device Owner 归还给其它 Dhizuku 兼容管理器 */
    onTransferDhizukuBack: () -> Unit = {},
    onOpenTerminal: () -> Unit,
    onCollapsedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 已激活（服务在跑）时，四种激活方式就不需要了 —— 默认收起来，
    // 只留一个「查看激活方式」入口（服务万一挂了还能回去重新激活）。
    // 注意：状态必须在 HintPage 之外声明（它的 content 是 LazyListScope，不是 @Composable）。
    var showMethods by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(false)
    }
    val methodsVisible = !state.serviceRunning || showMethods

    // 持久 TCP 模式提示（照搬 Shevery）：服务以 ADB 方式跑着、但还没开 TCP 模式时弹一次询问。
    // 开启后 ADB 会绑到本机 5555 —— 断网、无线调试被系统关掉，也能直接连回来。
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showTcpPrompt by remember { mutableStateOf(false) }
    var tcpDoNotRemind by remember { mutableStateOf(false) }
    var tcpPromptShown by remember { mutableStateOf(false) }

    // 应用内配对（照搬 Shevery）：在分屏/多窗口里直接用对话框配对（系统要求配对对话框保持可见）
    val activity = context.findActivity()
    val inPairingWindow = activity != null && (
        activity.isInMultiWindowMode ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && (activity.display?.displayId ?: -1) > 0)
        )
    var showPairDialog by remember { mutableStateOf(false) }
    // 手动指定端口直连：mDNS 发现不到（GrapheneOS 开 VPN / 华为鸿蒙拦组播）、
    // 或者 adbd 已经开在固定端口时的另一条路
    var showManualPortDialog by remember { mutableStateOf(false) }
    LaunchedEffect(state.serviceMode, state.serviceRunning) {
        if (!tcpPromptShown &&
            state.serviceMode == ServiceMode.ADB &&
            !ShizukuSettings.isTcpMode() &&
            !ShizukuSettings.isTcpModePromptSuppressed()
        ) {
            tcpPromptShown = true
            showTcpPrompt = true
        }
    }

    HintPage(
        listState = listState,
        onCollapsedChange = onCollapsedChange,
        modifier = modifier,
        // 页面本身有横向推入动画，卡片阶梯晚 120ms 再开始，避免两层动画打架
    ) {
        item { Box(modifier = Modifier.itemEntrance(0)) { StatusCard(state, palette) } }

        // 已经配对过（服务没在跑）：给一排「不用再配对」的按钮 —— 重启后一键把服务拉起来
        if (state.paired && !state.serviceRunning) {
            item {
                Box(modifier = Modifier.itemEntrance(1)) {
                    QuickStartCard(
                        state = state,
                        palette = palette,
                        onStart = onStartAdbPaired,
                        onPairAgain = {
                        if (inPairingWindow) showPairDialog = true else onStartPairing()
                    },
                        onForget = onForgetPairing,
                    )
                }
            }
        }

        if (state.serviceRunning) {
            item {
                Box(modifier = Modifier.itemEntrance(1)) {
                    HintCard(palette = palette) {
                        Text(
                            text = stringResource(R.string.activation_methods_collapsed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onCard,
                        )
                        HintSecondaryButton(
                            palette = palette,
                            text = stringResource(
                                if (showMethods) R.string.activation_methods_hide
                                else R.string.activation_methods_show
                            ),
                            onClick = { showMethods = !showMethods },
                        )
                    }
                }
            }
        }

        if (methodsVisible) {

        item { Box(modifier = Modifier.itemEntrance(1)) {
            MethodCard(
                iconRes = R.drawable.ic_root_24dp,
                titleRes = R.string.activation_method_root,
                tagRes = R.string.activation_tag_easiest,
                descriptionRes = R.string.activation_root_desc_detail,
                stepsRes = R.string.activation_root_steps,
                palette = palette,
            ) {
                HintPrimaryButton(
                    palette = palette,
                    text = stringResource(R.string.activation_method_action_start),
                    enabled = !state.serviceRunning && state.rooted,
                    onClick = onStartRoot,
                )
            }
        }}

        if (state.fotaStartSupported) {
            item { Box(modifier = Modifier.itemEntrance(2)) {
                MethodCard(
                    iconRes = R.drawable.ic_root_24dp,
                    titleRes = R.string.activation_method_system,
                    tagRes = R.string.activation_tag_samsung,
                    descriptionRes = R.string.activation_system_desc_detail,
                    stepsRes = R.string.activation_system_steps,
                    palette = palette,
                ) {
                    HintPrimaryButton(
                        palette = palette,
                        text = stringResource(R.string.activation_method_action_start),
                        enabled = !state.serviceRunning,
                        onClick = onStartSystem,
                    )
                }
            }}
        }

        if (state.supportsWirelessAdb) {
            item { Box(modifier = Modifier.itemEntrance(2)) {
                MethodCard(
                    iconRes = R.drawable.ic_wireless_adb_24dp,
                    titleRes = R.string.activation_method_wireless_adb,
                    tagRes = R.string.activation_tag_android11,
                    descriptionRes = R.string.activation_wadb_desc_detail,
                    stepsRes = R.string.activation_wadb_steps,
                    palette = palette,
                ) {
                    HintPrimaryButton(
                        palette = palette,
                        text = stringResource(
                            if (state.paired) R.string.activation_wadb_action_start_paired
                            else R.string.activation_wadb_action_pair
                        ),
                        enabled = !state.serviceRunning,
                        onClick = {
                        when {
                            state.paired -> onStartAdbPaired()
                            inPairingWindow -> showPairDialog = true
                            else -> onStartPairing()
                        }
                    },
                    )
                    if (state.paired) {
                        HintSecondaryButton(
                            palette = palette,
                            text = stringResource(R.string.activation_quick_start_action_repair),
                            enabled = !state.serviceRunning,
                            onClick = {
                                if (inPairingWindow) showPairDialog = true else onStartPairing()
                            },
                        )
                    }
                    // 本地有密钥、却没有配对成功的记录（多半是上一次配对没成功留下的）：
                    // 不能让「启动（已配对）」冒充确定的事实 —— 说清楚，并给出下一步动作
                    if (state.paired && !state.pairingConfirmed) {
                        Text(
                            text = stringResource(R.string.activation_pairing_unconfirmed),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.error,
                        )
                    }
                    HintSecondaryButton(
                        palette = palette,
                        text = stringResource(R.string.activation_wadb_action_open_settings),
                        enabled = !state.serviceRunning,
                        onClick = onOpenDevelopmentSettings,
                    )
                    // 自己指定端口直连：自动发现失败时唯一的出路，也是「adbd 已经开在
                    // 5555」时最快的激活方式（配对对话框只解决配对，解决不了发现）
                    HintSecondaryButton(
                        palette = palette,
                        text = stringResource(R.string.activation_wadb_action_manual),
                        enabled = !state.serviceRunning,
                        onClick = { showManualPortDialog = true },
                    )
                    if (state.isMiui) {
                        Text(
                            text = stringResource(R.string.adb_pairing_tutorial_content_miui),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.error,
                        )
                    }
                }
            }}
        }

        item { Box(modifier = Modifier.itemEntrance(3)) {
            MethodCard(
                iconRes = R.drawable.ic_adb_24dp,
                titleRes = R.string.activation_method_adb,
                tagRes = R.string.activation_tag_computer,
                descriptionRes = R.string.activation_adb_desc_detail,
                stepsRes = R.string.activation_adb_steps,
                palette = palette,
            ) {
                SelectionContainer {
                    Text(
                        text = state.adbCommand,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = palette.onCard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (palette.style == moe.shizuku.manager.ui.hint.HintStyle.MD3) {
                                    palette.card
                                } else {
                                    palette.glassFillTop
                                }
                            )
                            .padding(12.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HintSecondaryButton(
                        palette = palette,
                        text = stringResource(R.string.activation_adb_action_copy),
                        onClick = onCopyAdbCommand,
                        modifier = Modifier.weight(1f),
                    )
                    HintSecondaryButton(
                        palette = palette,
                        text = stringResource(R.string.activation_adb_action_send),
                        onClick = onSendAdbCommand,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = stringResource(R.string.activation_adb_tcp_mode_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.variant,
                )
            }
        }}

        } // end if (methodsVisible)

        item { Box(modifier = Modifier.itemEntrance(3)) {
            MethodCard(
                iconRes = R.drawable.ic_dhizuku_24dp,
                titleRes = R.string.activation_method_dhizuku,
                tagRes = R.string.activation_tag_persistent,
                descriptionRes = R.string.activation_dhizuku_desc_detail,
                stepsRes = R.string.activation_dhizuku_steps,
                palette = palette,
            ) {
                Text(
                    text = stringResource(R.string.activation_dhizuku_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.error,
                )
                state.externalDhizukuOwnerLabel?.let { ownerLabel ->
                    Text(
                        text = stringResource(R.string.dhizuku_external_owner_note, ownerLabel),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.onCard,
                    )
                }
                if (state.dhizukuAdminState != DhizukuAdminState.DEVICE_OWNER) {
                    HintPrimaryButton(
                        palette = palette,
                        modifier = Modifier.fillMaxWidth(),
                        text = stringResource(
                            if (state.activatingDhizuku && state.externalDhizukuOwnerLabel != null)
                                R.string.dhizuku_transfer_running
                            else if (state.activatingDhizuku) R.string.activation_dhizuku_activating
                            else if (state.externalDhizukuOwnerLabel != null) R.string.dhizuku_transfer_action
                            else R.string.activation_method_action_activate
                        ),
                        enabled = (
                            state.serviceRunning ||
                                (state.externalDhizukuOwnerLabel != null && state.dhizukuTransferSupported)
                            ) &&
                            !state.activatingDhizuku &&
                            !state.clearingDhizukuAdmin &&
                            !state.clearingDhizukuProfileOwner &&
                            state.dhizukuModeEnabled,
                        onClick = onActivateDhizuku,
                    )
                }
                if (
                    state.dhizukuAdminState == DhizukuAdminState.DEVICE_ADMIN ||
                    state.dhizukuAdminState == DhizukuAdminState.PROFILE_OWNER
                ) {
                    val profileOwner = state.dhizukuAdminState == DhizukuAdminState.PROFILE_OWNER
                    val clearing = if (profileOwner) {
                        state.clearingDhizukuProfileOwner
                    } else {
                        state.clearingDhizukuAdmin
                    }
                    Text(
                        text = stringResource(
                            if (profileOwner) R.string.dhizuku_profile_owner_desc
                            else R.string.dhizuku_device_admin_desc
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.variant,
                    )
                    HintSecondaryButton(
                        palette = palette,
                        modifier = Modifier.fillMaxWidth(),
                        text = stringResource(
                            if (clearing) R.string.dhizuku_clear_admin_running
                            else if (profileOwner) R.string.dhizuku_clear_profile_owner_action
                            else R.string.dhizuku_clear_admin_action
                        ),
                        enabled = !clearing && !state.activatingDhizuku,
                        onClick = if (profileOwner) {
                            onClearDhizukuProfileOwner
                        } else {
                            onClearDhizukuAdmin
                        },
                    )
                } else if (state.dhizukuAdminState == DhizukuAdminState.DEVICE_OWNER) {
                    // issue #12：设备所有者状态必须能自己退出（adb 帮不上忙）
                    HintSecondaryButton(
                        palette = palette,
                        modifier = Modifier.fillMaxWidth(),
                        text = stringResource(
                            if (state.clearingDhizuku) R.string.dhizuku_clear_owner_running
                            else R.string.dhizuku_clear_owner_action
                        ),
                        enabled = !state.clearingDhizuku && !state.transferringDhizukuOut,
                        onClick = onClearDhizukuOwner,
                    )
                    // 把设备所有者交给另一个声明了 support-transfer-ownership 的 Device Admin 应用
                    HintSecondaryButton(
                        palette = palette,
                        modifier = Modifier.fillMaxWidth(),
                        text = stringResource(
                            if (state.transferringDhizukuOut) R.string.dhizuku_transfer_out_running
                            else R.string.dhizuku_transfer_out_action
                        ),
                        enabled = !state.clearingDhizuku && !state.transferringDhizukuOut,
                        onClick = onTransferDhizukuOwner,
                    )
                    // 反向转移：归还给其它已安装的 Dhizuku 兼容管理器
                    HintSecondaryButton(
                        palette = palette,
                        modifier = Modifier.fillMaxWidth(),
                        text = stringResource(
                            if (state.transferringDhizukuOut) R.string.dhizuku_transfer_out_running
                            else R.string.dhizuku_transfer_back_action
                        ),
                        enabled = !state.clearingDhizuku && !state.transferringDhizukuOut,
                        onClick = onTransferDhizukuBack,
                    )
                }
                HintSecondaryButton(
                    palette = palette,
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(R.string.activation_method_action_view_command),
                    onClick = onViewDhizukuCommand,
                )
            }
        }}

        item { Box(modifier = Modifier.itemEntrance(5)) { TerminalCard(state, palette, onOpenTerminal) } }

        item { Box(modifier = Modifier.itemEntrance(6)) { FaqCard(palette) } }
    }

    // 持久 TCP 模式提示（照搬 Shevery 的 tcp_prompt_dialog 设计）
    if (showTcpPrompt) {
        TcpModePromptDialog(
            palette = palette,
            doNotRemind = tcpDoNotRemind,
            onDoNotRemindChange = { tcpDoNotRemind = it },
            onEnable = {
                showTcpPrompt = false
                if (tcpDoNotRemind) ShizukuSettings.setTcpModePromptSuppressed(true)
                ShizukuSettings.setTcpMode(true)
                // 立刻把当前连接切到 TCP 5555（用现存端口发 tcpip:5555，再重连启动）
                scope.launch(Dispatchers.IO) {
                    runCatching {
                        val port = EnvironmentUtils.getLiveAdbTcpPort().takeIf { it > 0 }
                            ?: ShizukuSettings.getLastAdbPort().takeIf { it > 0 }
                            ?: -1
                        if (port > 0) {
                            AdbStarter.start("127.0.0.1", port, context.applicationContext)
                        }
                    }
                }
            },
            onDismiss = {
                showTcpPrompt = false
                if (tcpDoNotRemind) ShizukuSettings.setTcpModePromptSuppressed(true)
            },
        )
    }

    // 应用内配对对话框（照搬 Shevery 的 AdbPairDialog 设计）：分屏里配对，直连本机回环
    if (showPairDialog && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        AdbPairDialog(
            palette = palette,
            inPairingWindow = inPairingWindow,
            onDismissRequest = { showPairDialog = false },
            onPairSuccess = {
                showPairDialog = false
                Toast.makeText(
                    context,
                    context.getString(R.string.notification_adb_pairing_succeed_title),
                    Toast.LENGTH_SHORT,
                ).show()
                // 配对完成 → 通过（刚配好的）无线调试把服务拉起来，TCP 模式下会自动切到 5555
                scope.launch(Dispatchers.IO) {
                    runCatching { ServiceStartHelper.startAdb(context.applicationContext) }
                }
            },
        )
    }

    // 手动指定端口直连
    if (showManualPortDialog) {
        ManualConnectDialog(
            palette = palette,
            onDismiss = { showManualPortDialog = false },
            onConnect = { port ->
                showManualPortDialog = false
                onManualConnect(port)
            },
        )
    }
}

/**
 * 「手动连接」端口输入弹窗。
 *
 * 老实现在 zako2.12 重构底栏时被删过一轮（[moe.shizuku.manager.starter.StarterFragment]
 * 里 startAdb(host, port) 一度没有调用方），导致 mDNS 发现不到端口的机器彻底没路走。
 * 这里保留入口：不依赖配对、不依赖 mDNS，直接把本机某个 ADB TCP 端口连上。
 * 典型场景是 adbd 已经开在 5555（`adb tcpip 5555` 过），或者设备本身就监听固定端口。
 */
@Composable
private fun ManualConnectDialog(
    palette: HintPalette,
    onDismiss: () -> Unit,
    onConnect: (Int) -> Unit,
) {
    val context = LocalContext.current

    // 预填优先级：已经在监听的端口 > 系统属性里配的端口 > 5555
    val defaultPort = remember {
        runCatching {
            EnvironmentUtils.getLiveAdbTcpPort().takeIf { it > 0 }
                ?: EnvironmentUtils.getAdbTcpPort().takeIf { it > 0 }
                ?: AdbStarter.TCP_MODE_PORT
        }.getOrDefault(AdbStarter.TCP_MODE_PORT)
    }

    var portText by remember { mutableStateOf(defaultPort.toString()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                painter = painterResource(R.drawable.ic_wireless_adb_24dp),
                contentDescription = null,
                tint = palette.accent,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.activation_wadb_manual_title),
                style = MaterialTheme.typography.titleLarge,
                color = palette.onCard,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.activation_wadb_manual_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.variant,
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = {
                        portText = it.filter(Char::isDigit).take(5)
                        error = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.dialog_adb_port)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    isError = error != null,
                    supportingText = {
                        Text(
                            error ?: stringResource(
                                R.string.activation_wadb_manual_hint,
                                AdbStarter.TCP_MODE_PORT,
                            )
                        )
                    },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val port = portText.toIntOrNull() ?: -1
                    if (port !in 1..65535) {
                        error = context.getString(R.string.dialog_adb_invalid_port)
                        return@Button
                    }
                    onConnect(port)
                },
            ) {
                Text(stringResource(R.string.activation_wadb_manual_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
}

/** 「启用持久 TCP 模式？」弹窗（照搬 Shevery 的 tcp_prompt_dialog 设计 + 本项目配色）。 */
@Composable
private fun TcpModePromptDialog(
    palette: HintPalette,
    doNotRemind: Boolean,
    onDoNotRemindChange: (Boolean) -> Unit,
    onEnable: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.tcp_prompt_dialog_title),
                style = MaterialTheme.typography.titleLarge,
                color = palette.onCard,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.tcp_prompt_dialog_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.variant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onDoNotRemindChange(!doNotRemind) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = doNotRemind,
                        onCheckedChange = onDoNotRemindChange,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.tcp_prompt_dialog_do_not_remind),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onCard,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onEnable) {
                Text(stringResource(R.string.tcp_prompt_dialog_enable))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.tcp_prompt_dialog_later))
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
}

/**
 * 「已经配对过，直接启动」卡：一条主按钮 + 两个次要按钮。
 *
 * 配对信息（adb 私钥）存在本地，重启后不用再配对 —— 这里直接走无线调试把启动脚本跑起来。
 */
@Composable
private fun QuickStartCard(
    state: ActivationUiState,
    palette: HintPalette,
    onStart: () -> Unit,
    onPairAgain: () -> Unit,
    onForget: () -> Unit,
) {
    HintCard(palette = palette) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_wireless_adb_24dp),
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier
                    .size(32.dp)
                    .padding(4.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.activation_quick_start_title),
                style = MaterialTheme.typography.titleMedium,
                color = palette.onCard,
                modifier = Modifier.weight(1f),
            )
            TagChip(R.string.activation_tag_android11, palette)
        }
        Text(
            text = stringResource(R.string.activation_quick_start_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onCard,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (!state.canAutoAdbStart) {
            Text(
                text = stringResource(R.string.activation_quick_start_hint_secure_settings),
                style = MaterialTheme.typography.bodySmall,
                color = palette.variant,
            )
        }
        Spacer(Modifier.height(4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HintPrimaryButton(
                palette = palette,
                text = stringResource(
                    if (state.adbStarting) R.string.activation_toast_starting
                    else R.string.activation_quick_start_action_start
                ),
                enabled = !state.serviceRunning && !state.adbStarting,
                onClick = onStart,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HintSecondaryButton(
                    palette = palette,
                    text = stringResource(R.string.activation_quick_start_action_repair),
                    onClick = onPairAgain,
                    modifier = Modifier.weight(1f),
                )
                HintSecondaryButton(
                    palette = palette,
                    text = stringResource(R.string.activation_quick_start_action_forget),
                    onClick = onForget,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 终端入口卡：服务运行中才可用（原来挂在首页，现挪到本页）。 */
@Composable
private fun TerminalCard(
    state: ActivationUiState,
    palette: HintPalette,
    onOpenTerminal: () -> Unit,
) {
    MethodCard(
        iconRes = R.drawable.ic_terminal_24,
        titleRes = R.string.home_terminal_title,
        tagRes = R.string.activation_tag_terminal,
        descriptionRes = R.string.home_terminal_description,
        stepsRes = if (state.serviceRunning) {
            R.string.activation_terminal_steps_ready
        } else {
            R.string.activation_terminal_steps_not_running
        },
        palette = palette,
    ) {
        HintPrimaryButton(
            palette = palette,
            text = stringResource(R.string.activation_terminal_action_open),
            enabled = state.serviceRunning,
            onClick = onOpenTerminal,
        )
    }
}

// ---------------- 页面内的小组件（都基于双风格公共卡片） ----------------

/** 当前状态卡：两个状态行 + 状态圆点。 */
@Composable
private fun StatusCard(state: ActivationUiState, palette: HintPalette) {
    HintCard(palette = palette) {
        SectionTitle(R.string.activation_section_status, palette)
        Spacer(Modifier.height(4.dp))
        StatusRow(
            labelRes = R.string.activation_status_service,
            value = stringResource(
                when (state.serviceMode) {
                    ServiceMode.NOT_RUNNING -> R.string.activation_status_not_running
                    ServiceMode.ROOT -> R.string.activation_status_running_root
                    ServiceMode.SYSTEM -> R.string.activation_status_running_system
                    ServiceMode.ADB -> R.string.activation_status_running_adb
                }
            ),
            running = state.serviceRunning,
            palette = palette,
        )
        StatusRow(
            labelRes = R.string.activation_status_dhizuku,
            // 必须带名词参数：约 45 种语言的译文形如「%1$s · 已激活」，
            // 不带参数调用会把字面量 %1$s 显示出来（中英文没有占位符，传了也无影响）。
            value = stringResource(
                if (state.dhizukuActive) R.string.activation_status_activated
                else R.string.activation_status_not_activated,
                "Shizako",
            ),
            running = state.dhizukuActive,
            palette = palette,
        )
    }
}

/** 状态圆点：只在绘制阶段读动画值（不触发重组） */
@Composable
private fun StatusDot(color: Color, alpha: Float) {
    Box(
        modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .graphicsLayer { this.alpha = alpha }
            .background(color),
    )
}

@Composable
private fun StatusRow(
    @StringRes labelRes: Int,
    value: String,
    running: Boolean,
    palette: HintPalette,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // 【性能】状态点呼吸只在**真的在跑**时才建这个无限动画。
        // 以前是无条件 rememberInfiniteTransition（靠 draw 里 if(running) 把值忽略掉），
        // 动画本身照样每帧 tick —— 页面不动的时候也在持续刷帧、唤醒渲染线程。
        if (running) {
            val infinite = androidx.compose.animation.core.rememberInfiniteTransition(label = "statusDot")
            val pulse by infinite.animateFloat(
                initialValue = 1f,
                targetValue = 0.35f,
                animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                    animation = androidx.compose.animation.core.tween(1100),
                    repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
                ),
                label = "statusDotAlpha",
            )
            StatusDot(palette.accent, pulse)
        } else {
            StatusDot(palette.variant.copy(alpha = 0.5f), 1f)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.variant,
            modifier = Modifier.weight(1f),
        )
        AnimatedContent(
            targetState = value,
            label = "statusValue",
        ) { text ->
            Text(
                text = text,
                // 动画中的文字：TextMotion.Animated 让字号/行高变化也平滑（官方 API）
                style = MaterialTheme.typography.bodyMedium.copy(
                    textMotion = androidx.compose.ui.text.style.TextMotion.Animated,
                ),
                fontWeight = FontWeight.Bold,
                color = if (running) palette.accent else palette.onCard,
            )
        }
    }
}

/** 方式卡：图标 + 标题 + 标签 + 说明 + 步骤 + 操作。 */
@Composable
private fun MethodCard(
    @DrawableRes iconRes: Int,
    @StringRes titleRes: Int,
    @StringRes tagRes: Int,
    @StringRes descriptionRes: Int,
    @StringRes stepsRes: Int,
    palette: HintPalette,
    actions: @Composable () -> Unit,
) {
    HintCard(palette = palette) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier
                    .size(32.dp)
                    .padding(4.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                color = palette.onCard,
                modifier = Modifier.weight(1f),
            )
            TagChip(tagRes, palette)
        }
        Text(
            text = stringResource(descriptionRes),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onCard,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            text = stringResource(stepsRes),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.variant,
        )
        Spacer(Modifier.height(4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
    }
}

/** 右上角标签：MD3 = secondaryContainer；玻璃 = 主题色薄纱。 */
@Composable
private fun TagChip(@StringRes textRes: Int, palette: HintPalette) {
    if (palette.style == moe.shizuku.manager.ui.hint.HintStyle.MD3) {
        // MD3：官方 Surface 容器 + 主题 shape（由 MaterialExpressiveTheme 提供）
        androidx.compose.material3.Surface(
            shape = MaterialTheme.shapes.small,
            color = palette.tagBackground,
            contentColor = palette.onTagBackground,
        ) {
            Text(
                text = stringResource(textRes),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        return
    }
    val glass = palette.style == moe.shizuku.manager.ui.hint.HintStyle.GLASS
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (glass) palette.accent.copy(alpha = 0.18f) else palette.tagBackground)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = stringResource(textRes),
            style = MaterialTheme.typography.labelSmall,
        // 自适应：标签底是强调色薄纱（玻璃）或 secondaryContainer（MD3），字按合成后的实际底色挑可读色
        color = if (glass) {
            moe.shizuku.manager.ui.hint.ensureReadable(
                palette.accent,
                moe.shizuku.manager.ui.theme.Contrast.flatten(
                    palette.accent.copy(alpha = 0.18f),
                    palette.cardSurface,
                ),
            )
        } else {
            moe.shizuku.manager.ui.hint.ensureReadable(palette.onTagBackground, palette.tagBackground)
        },
        )
    }
}

@Composable
private fun SectionTitle(@StringRes textRes: Int, palette: HintPalette) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.titleMedium,
        color = palette.onCard,
    )
}

@Composable
private fun FaqCard(palette: HintPalette) {
    HintCard(palette = palette) {
        SectionTitle(R.string.activation_section_faq, palette)
        FaqItem(R.string.activation_faq_reboot_q, R.string.activation_faq_reboot_a, palette)
        FaqItem(R.string.activation_faq_which_q, R.string.activation_faq_which_a, palette)
        FaqItem(R.string.activation_faq_fail_q, R.string.activation_faq_fail_a, palette)
    }
}

@Composable
private fun FaqItem(@StringRes questionRes: Int, @StringRes answerRes: Int, palette: HintPalette) {
    Column(modifier = Modifier.padding(top = 4.dp)) {
        Text(
            text = stringResource(questionRes),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = palette.onCard,
        )
        Text(
            text = stringResource(answerRes),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.variant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
