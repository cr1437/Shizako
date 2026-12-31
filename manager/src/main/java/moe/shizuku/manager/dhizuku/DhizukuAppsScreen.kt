package moe.shizuku.manager.dhizuku

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.shizuku.manager.R
import moe.shizuku.manager.ui.hint.HintCard
import moe.shizuku.manager.ui.hint.HintNote
import moe.shizuku.manager.ui.hint.HintPage
import moe.shizuku.manager.ui.hint.HintPalette
import moe.shizuku.manager.ui.hint.HintPrimaryButton
import moe.shizuku.manager.ui.hint.HintSecondaryButton
import moe.shizuku.manager.ui.hint.HintSectionTitle
import moe.shizuku.manager.ui.hint.itemEntrance
import moe.shizuku.manager.utils.AppIconCache

/** 一个已授权的 Dhizuku 应用。 */
data class DhizukuApp(
    val uid: Int,
    val packageName: String,
    val label: String,
    val info: ApplicationInfo?,
)

/**
 * 「被调教的小可爱们」的**第二页**：Dhizuku（设备所有者）授权管理。
 *
 * 原来这块在设置/工具箱里（`DhizukuManageFragment` 那一套），现在归到应用这一栏，
 * 和「Shizako 授权应用」并排两页：都是"哪个应用能借我的特权"，放一起才顺。
 */
@Composable
fun DhizukuAppsScreen(
    palette: HintPalette,
    listState: LazyListState,
    adminState: DhizukuAdminState,
    externalOwnerLabel: String?,
    transferSupported: Boolean,
    apps: List<DhizukuApp>,
    activating: Boolean,
    clearingDeviceOwner: Boolean,
    clearingDeviceAdmin: Boolean,
    onRevoke: (DhizukuApp) -> Unit,
    onRefresh: () -> Unit,
    onActivate: () -> Unit,
    onViewCommand: () -> Unit,
    onClearDeviceOwner: () -> Unit,
    onClearDeviceAdmin: () -> Unit,
    onClearProfileOwner: () -> Unit,
    onCollapsedChange: (Boolean) -> Unit,
    // F1：多选（与 Shizako 页独立维护，状态由 AppsFragment 持有）
    selectionMode: Boolean = false,
    selectedUids: Set<Int> = emptySet(),
    onEnterSelection: () -> Unit = {},
    onToggleSelection: (DhizukuApp) -> Unit = {},
    /** F6：直接进「权限模板」（预设模板就在里面），和右上角菜单同一个入口 */
    onOpenTemplates: () -> Unit = {},
    /** 正在把设备所有者转出给其它应用 */
    transferringOut: Boolean = false,
    /** 打开「转移设备所有者」目标选择 */
    onTransferOut: () -> Unit = {},
) {
    HintPage(listState = listState, onCollapsedChange = onCollapsedChange) {
        item {
            Box(modifier = Modifier.itemEntrance(0)) {
                HintNote(
                    palette = palette,
                    iconRes = R.drawable.ic_dhizuku_24dp,
                    text = stringResource(
                        when (adminState) {
                            DhizukuAdminState.DEVICE_OWNER -> R.string.dhizuku_device_owner_enabled
                            DhizukuAdminState.PROFILE_OWNER -> R.string.dhizuku_profile_owner_enabled
                            DhizukuAdminState.DEVICE_ADMIN -> R.string.dhizuku_device_admin_enabled
                            DhizukuAdminState.NONE -> R.string.dhizuku_device_owner_disabled
                        }
                    ),
                    secondary = stringResource(
                        when (adminState) {
                            DhizukuAdminState.DEVICE_ADMIN -> R.string.dhizuku_device_admin_desc
                            DhizukuAdminState.PROFILE_OWNER -> R.string.dhizuku_profile_owner_desc
                            else -> R.string.dhizuku_device_owner_desc
                        }
                    ),
                )
            }
        }

        if (adminState != DhizukuAdminState.DEVICE_OWNER) {
            item {
                Box(modifier = Modifier.itemEntrance(1)) {
                    HintCard(palette = palette) {
                        externalOwnerLabel?.let { ownerLabel ->
                            Text(
                                text = stringResource(
                                    R.string.dhizuku_external_owner_note,
                                    ownerLabel,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.onCard,
                            )
                        }
                        HintPrimaryButton(
                            palette = palette,
                            text = stringResource(
                                if (activating && externalOwnerLabel != null)
                                    R.string.dhizuku_transfer_running
                                else if (activating) R.string.activation_dhizuku_activating
                                else if (externalOwnerLabel != null) R.string.dhizuku_transfer_action
                                else R.string.activation_method_action_activate
                            ),
                            enabled = (externalOwnerLabel == null || transferSupported) &&
                                !activating &&
                                !clearingDeviceAdmin,
                            onClick = onActivate,
                        )
                        HintSecondaryButton(
                            palette = palette,
                            text = stringResource(R.string.activation_method_action_view_command),
                            onClick = onViewCommand,
                        )
                        if (adminState == DhizukuAdminState.DEVICE_ADMIN) {
                            HintSecondaryButton(
                                palette = palette,
                                text = stringResource(
                                    if (clearingDeviceAdmin) R.string.dhizuku_clear_admin_running
                                    else R.string.dhizuku_clear_admin_action
                                ),
                                enabled = !clearingDeviceAdmin && !activating,
                                onClick = onClearDeviceAdmin,
                            )
                        } else if (adminState == DhizukuAdminState.PROFILE_OWNER) {
                            HintSecondaryButton(
                                palette = palette,
                                text = stringResource(
                                    if (clearingDeviceAdmin) R.string.dhizuku_clear_admin_running
                                    else R.string.dhizuku_clear_profile_owner_action
                                ),
                                enabled = !clearingDeviceAdmin && !activating,
                                onClick = onClearProfileOwner,
                            )
                        }
                    }
                }
            }
        }

        if (adminState == DhizukuAdminState.DEVICE_OWNER) {
            item {
                Box(modifier = Modifier.itemEntrance(1)) {
                    HintCard(palette = palette) {
                        HintSectionTitle(
                            palette = palette,
                            text = stringResource(R.string.dhizuku_clear_owner_section),
                        )
                        Text(
                            text = stringResource(R.string.dhizuku_clear_owner_summary),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onCard,
                        )
                        // issue #12：成为设备所有者后必须有退出路径（adb 移不掉非 testOnly 的 admin）
                        HintSecondaryButton(
                            palette = palette,
                            text = stringResource(
                                if (clearingDeviceOwner) R.string.dhizuku_clear_owner_running
                                else R.string.dhizuku_clear_owner_action,
                            ),
                            enabled = !clearingDeviceOwner && !transferringOut,
                            onClick = onClearDeviceOwner,
                        )
                        // 把设备所有者转给另一个声明了 support-transfer-ownership 的 Device Admin 应用
                        HintSecondaryButton(
                            palette = palette,
                            text = stringResource(
                                if (transferringOut) R.string.dhizuku_transfer_out_running
                                else R.string.dhizuku_transfer_out_action,
                            ),
                            enabled = !transferringOut && !clearingDeviceOwner && !clearingDeviceAdmin,
                            onClick = onTransferOut,
                        )
                    }
                }
            }
        }

        item {
            Box(modifier = Modifier.itemEntrance(2)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.weight(1f)) {
                        HintSectionTitle(
                            palette = palette,
                            text = stringResource(R.string.dhizuku_manage_title),
                        )
                    }
                    // F6：模板入口（三个预设都在里面）。放在多选旁边，因为「先选模板再套用」
                    // 是在这一页操作 —— 之前只有右上角 ⋮ 菜单里能进，用户找不到预设。
                    if (!selectionMode) {
                        TextButton(onClick = onOpenTemplates) {
                            Text(
                                text = stringResource(R.string.template_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.accent,
                            )
                        }
                    }
                    // F1：进入多选（长按卡片同样可以进入）
                    if (!selectionMode && apps.isNotEmpty()) {
                        TextButton(onClick = onEnterSelection) {
                            Text(
                                text = stringResource(R.string.batch_title_multi_select),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }

        if (apps.isEmpty()) {
            item {
                Box(modifier = Modifier.itemEntrance(2)) {
                    HintCard(palette = palette) {
                        Text(
                            text = stringResource(R.string.dhizuku_manage_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onCard,
                        )
                        HintSecondaryButton(
                            palette = palette,
                            text = stringResource(R.string.dhizuku_refresh),
                            onClick = onRefresh,
                        )
                    }
                }
            }
        } else {
            items(apps, key = { it.uid }) { app ->
                Box(modifier = Modifier.itemEntrance(3)) {
                    HintCard(
                        palette = palette,
                        modifier = Modifier.pointerInput(app.uid, selectionMode) {
                            detectTapGestures(
                                onTap = { if (selectionMode) onToggleSelection(app) },
                                // 长按：未进入多选则先进入，再选中该行
                                onLongPress = {
                                    if (!selectionMode) onEnterSelection()
                                    onToggleSelection(app)
                                },
                            )
                        },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (selectionMode) {
                                Checkbox(
                                    checked = app.uid in selectedUids,
                                    onCheckedChange = null,
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            DhizukuIcon(app)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.onCard,
                                )
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.bodySmall
                                        .copy(fontFamily = FontFamily.Monospace),
                                    color = palette.variant,
                                )
                            }
                        }
                        // 多选态下收起「撤销」按钮：这一下点哪儿都只改选择，避免误触
                        if (!selectionMode) {
                            HintSecondaryButton(
                                palette = palette,
                                text = stringResource(R.string.dhizuku_revoke_action),
                                onClick = { onRevoke(app) },
                            )
                        }
                    }
                }
            }
        }

        item {
            Box(modifier = Modifier.itemEntrance(4)) {
                HintCard(palette = palette) {
                    HintSectionTitle(
                        palette = palette,
                        text = stringResource(R.string.dhizuku_what_title),
                    )
                    Text(
                        text = stringResource(R.string.dhizuku_what_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onCard,
                    )
                }
            }
        }
    }
}

@Composable
private fun DhizukuIcon(app: DhizukuApp) {
    val context = LocalContext.current
    var bitmap by remember(app.packageName) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(app.packageName) {
        val info = app.info ?: return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val size = (48 * context.resources.displayMetrics.density).toInt()
                AppIconCache.getOrLoadBitmap(context, info, info.uid / 100000, size)
                    ?.asImageBitmap()
            }.getOrNull()
        }
    }
    Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
        } else {
            // 加载不出来就留一个空位，别让行高跳
            Spacer(Modifier.size(40.dp))
        }
    }
}

/** 读一遍本地授权白名单（uid → 包名 / 名称 / 图标信息）。纯查询，不修改任何状态。 */
fun loadDhizukuApps(packageManager: PackageManager): List<DhizukuApp> {
    val out = ArrayList<DhizukuApp>()
    for (uid in DhizukuSettings.grantedUids()) {
        val packageName = packageManager.getPackagesForUid(uid)?.firstOrNull() ?: continue
        val info = runCatching { packageManager.getApplicationInfo(packageName, 0) }.getOrNull()
        val label = info?.let {
            runCatching { packageManager.getApplicationLabel(it).toString() }.getOrNull()
        } ?: packageName
        out.add(DhizukuApp(uid, packageName, label, info))
    }
    return out
}

/**
 * 清理本地白名单里已没有可解析包的 uid（应用已卸载）。
 *
 * 只在 PackageManager 明确返回空/无包时清理；查询本身抛异常（服务暂时不可用）时保持
 * 原样，避免误删仍有效的授权。清理合并为一次写回，减少并发覆盖窗口。
 *
 * @return 被清理的 uid 列表
 */
fun pruneUninstalledDhizukuGrants(packageManager: PackageManager): List<Int> {
    val stale = DhizukuSettings.grantedUids().filter { uid ->
        try {
            packageManager.getPackagesForUid(uid).isNullOrEmpty()
        } catch (_: Throwable) {
            false
        }
    }
    if (stale.isNotEmpty()) {
        DhizukuSettings.revokeMany(stale)
    }
    return stale
}
