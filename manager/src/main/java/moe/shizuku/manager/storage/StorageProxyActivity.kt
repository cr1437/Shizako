package moe.shizuku.manager.storage

import android.os.Bundle
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import moe.shizuku.manager.ui.style.AppSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import moe.shizuku.manager.R
import moe.shizuku.manager.app.AppActivity
import moe.shizuku.manager.databinding.FragmentSubPageBinding
import moe.shizuku.manager.ui.hint.HintCard
import moe.shizuku.manager.ui.hint.HintNote
import moe.shizuku.manager.ui.hint.HintPage
import moe.shizuku.manager.ui.hint.HintPalette
import moe.shizuku.manager.ui.hint.HintSecondaryButton
import moe.shizuku.manager.ui.hint.itemEntrance
import moe.shizuku.manager.ui.hint.resolveHintPalette
import moe.shizuku.manager.ui.style.UiStyle
import moe.shizuku.manager.ui.theme.setShizakoContent

/**
 * Third-party storage-proxy grants.
 *
 * App data backup/restore no longer has a UI; the privileged storage API and
 * its per-application capability switch remain available to trusted clients.
 */
class StorageProxyActivity : AppActivity() {

    private lateinit var shell: FragmentSubPageBinding
    private var grants by mutableStateOf<List<StorageProxyGrant.Entry>>(emptyList())
    private val listState = LazyListState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        shell = FragmentSubPageBinding.inflate(layoutInflater)
        setContentView(shell.root)
        shell.toolbar.title = getString(R.string.storage_proxy_title)
        shell.toolbar.setNavigationOnClickListener { finish() }

        val composeView = ComposeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        shell.contentContainer.addView(composeView)
        composeView.setShizakoContent {
            val style = UiStyle.current
            val palette = remember(style) { resolveHintPalette(this@StorageProxyActivity) }
            StorageProxyScreen(
                grants = grants,
                palette = palette,
                listState = listState,
                onToggleGrant = ::setGrant,
                onRefresh = ::loadGrants,
                onShowInfo = ::showProxyInfo,
                onCollapsedChange = { expanded -> shell.appBar.setExpanded(expanded, true) },
            )
        }
        loadGrants()
    }

    private fun loadGrants() {
        Thread({
            val list = runCatching { StorageProxyGrant.load(this) }.getOrDefault(emptyList())
            runOnUiThread { grants = list }
        }, "storage-grants").start()
    }

    private fun setGrant(entry: StorageProxyGrant.Entry, enabled: Boolean) {
        if (!StorageProxyGrant.set(entry.uid, enabled)) {
            Toast.makeText(this, R.string.storage_no_service, Toast.LENGTH_SHORT).show()
            return
        }
        loadGrants()
    }

    private fun showProxyInfo() {
        Thread({
            val info = StorageProxyClient.info() ?: getString(R.string.storage_no_service)
            val layer = StorageProxyClient.lastLayer() ?: "-"
            val text = info + "\n\nlastLayer=" + layer
            runOnUiThread {
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.storage_proxy_info)
                    .setMessage(text)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
                    .also { moe.shizuku.manager.ui.glass.GlassWindow.applyIfGlass(it) }
            }
        }, "storage-info").start()
    }
}

@Composable
private fun StorageProxyScreen(
    grants: List<StorageProxyGrant.Entry>,
    palette: HintPalette,
    listState: LazyListState,
    onToggleGrant: (StorageProxyGrant.Entry, Boolean) -> Unit,
    onRefresh: () -> Unit,
    onShowInfo: () -> Unit,
    onCollapsedChange: (Boolean) -> Unit,
) {
    HintPage(
        listState = listState,
        onCollapsedChange = onCollapsedChange,
        // 独立 Activity 没有底栏；NavUiState 是进程级残留态，不能按它有底栏来留白
        reserveNavSpace = false,
    ) {
        item {
            HintNote(
                palette = palette,
                iconRes = R.drawable.ic_warning_24,
                text = stringResource(R.string.storage_grant_note),
                secondary = stringResource(R.string.storage_grant_note_secondary),
                modifier = Modifier.itemEntrance(1),
            )
        }
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.itemEntrance(2),
            ) {
                HintSecondaryButton(
                    palette = palette,
                    text = stringResource(R.string.storage_action_refresh),
                    onClick = onRefresh,
                )
                HintSecondaryButton(
                    palette = palette,
                    text = stringResource(R.string.storage_proxy_info),
                    onClick = onShowInfo,
                )
            }
        }
        if (grants.isEmpty()) {
            item {
                HintCard(palette = palette, modifier = Modifier.itemEntrance(3)) {
                    Text(
                        text = stringResource(R.string.storage_grant_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.variant,
                    )
                }
            }
        }
        // 多用户/工作资料下同一包名会有多个 uid，必须用 uid 作 key，否则 Compose 会因重复 key 崩溃
        items(grants, key = { it.uid }) { entry ->
            HintCard(palette = palette, modifier = Modifier.itemEntrance(3)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = entry.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.onCard,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = entry.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.variant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    AppSwitch(
                        checked = entry.granted,
                        onCheckedChange = { onToggleGrant(entry, it) },
                    )
                }
            }
        }
        item { Spacer(Modifier.height(96.dp)) }
    }
}
