package moe.shizuku.manager.adb

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import moe.shizuku.manager.R
import moe.shizuku.manager.starter.ServiceStartHelper

/**
 * Reads the visible Android Settings pairing dialog and completes pairing without
 * asking the user to type the six-digit code.
 *
 * The service is scoped by accessibility_service_config.xml to the known Settings
 * packages. It auto-disables after one attempt or a short timeout, and never logs or
 * persists the pairing code.
 */
class AdbPairingAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pairingJob: Job? = null
    private var lastCode: String? = null

    private val timeout = Runnable {
        if (pairingJob?.isActive != true) disableSelf()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        lastCode = null
        mainHandler.removeCallbacks(timeout)
        mainHandler.postDelayed(timeout, ENABLED_TIMEOUT_MS)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || pairingJob?.isActive == true) return
        if (!isSettingsPackage(event.packageName?.toString())) return

        val dialog = readPairingDialog() ?: return
        if (dialog.code == lastCode) return
        lastCode = dialog.code
        startPairing(dialog)
    }

    private fun readPairingDialog(): PairingDialog? {
        val roots = runCatching { windows }.getOrNull()
            .orEmpty()
            .mapNotNull { window ->
                window.root?.takeIf { isSettingsPackage(it.packageName?.toString()) }
            }
        if (roots.isEmpty()) return null

        val texts = mutableListOf<String>()
        roots.forEach { collectText(it, texts) }
        return PairingTextParser.parse(texts)
    }

    private fun startPairing(dialog: PairingDialog) {
        pairingJob = scope.launch {
            val port = dialog.port ?: discoverPairingPort()
            if (port == null) {
                finish(R.string.notification_adb_pairing_failed_title)
                return@launch
            }

            val result = AdbPairingRunner.pair(this@AdbPairingAccessibilityService, dialog.code, listOf(port))
            mainHandler.post {
                if (result.success) {
                    stopService(Intent(this@AdbPairingAccessibilityService, AdbPairingService::class.java))
                    Toast.makeText(
                        this@AdbPairingAccessibilityService,
                        R.string.notification_adb_pairing_succeed_text,
                        Toast.LENGTH_LONG,
                    ).show()
                    ServiceStartHelper.startAdb(this@AdbPairingAccessibilityService)
                } else {
                    Log.w(TAG, "Automatic pairing failed: ${result.error?.javaClass?.simpleName}")
                    Toast.makeText(
                        this@AdbPairingAccessibilityService,
                        R.string.adb_pairing_auto_failed,
                        Toast.LENGTH_LONG,
                    ).show()
                }
                disableSelf()
            }
        }
    }

    private suspend fun discoverPairingPort(): Int? = withTimeoutOrNull(PAIRING_DISCOVERY_TIMEOUT_MS) {
        suspendCancellableCoroutine { continuation ->
            lateinit var mdns: AdbMdns
            mdns = AdbMdns(this@AdbPairingAccessibilityService, AdbMdns.TLS_PAIRING) { port ->
                if (port > 0 && continuation.isActive) {
                    mdns.stop()
                    continuation.resume(port)
                }
            }
            continuation.invokeOnCancellation { mdns.stop() }
            mdns.start()
        }
    }

    private fun finish(message: Int) {
        mainHandler.post {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            disableSelf()
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        scope.cancel()
        super.onDestroy()
    }

    private fun collectText(node: AccessibilityNodeInfo, output: MutableList<String>) {
        node.text?.toString()?.takeIf(String::isNotBlank)?.let(output::add)
        node.contentDescription?.toString()?.takeIf(String::isNotBlank)?.let(output::add)
        for (index in 0 until node.childCount) {
            node.getChild(index)?.let { collectText(it, output) }
        }
    }

    companion object {
        private const val TAG = "AdbPairingAccessibility"
        private const val ENABLED_TIMEOUT_MS = 2 * 60_000L
        private const val PAIRING_DISCOVERY_TIMEOUT_MS = 8_000L

        private val SETTINGS_PACKAGES = setOf(
            "com.android.settings",
            "com.android.tv.settings",
            "com.google.android.apps.wearable.settings",
        )

        private fun isSettingsPackage(packageName: String?): Boolean =
            packageName in SETTINGS_PACKAGES

        fun component(context: Context): ComponentName =
            ComponentName(context, AdbPairingAccessibilityService::class.java)

        fun isEnabled(context: Context): Boolean {
            val expected = component(context).flattenToString()
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ).orEmpty()
            return enabled.split(':').any {
                ComponentName.unflattenFromString(it)?.flattenToString() == expected
            }
        }

        /**
         * Tries to enable the scoped reader through WRITE_SECURE_SETTINGS. A fresh
         * install normally cannot do this, so failure is an ordinary path that sends
         * the user to the accessibility details screen.
         */
        fun tryEnable(context: Context): Boolean {
            if (context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            if (isEnabled(context)) return true

            val component = component(context).flattenToString()
            val current = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ).orEmpty()
            val updated = listOf(current, component)
                .filter(String::isNotBlank)
                .joinToString(":")
            return runCatching {
                Settings.Secure.putString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    updated,
                )
                Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
                isEnabled(context)
            }.getOrDefault(false)
        }

        fun openEnableSettings(context: Context) {
            // API 31 guards ACCESSIBILITY_DETAILS_SETTINGS with the signature
            // OPEN_ACCESSIBILITY_DETAILS_SETTINGS permission, so the public
            // accessibility list is the only reliable destination.
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
        }

        fun openDeveloperOptions(context: Context) {
            val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
            }
            runCatching { context.startActivity(intent) }
        }
    }
}

internal data class PairingDialog(
    val code: String,
    val host: String?,
    val port: Int?,
)

internal object PairingTextParser {
    private val codeRegex = Regex("""(?<!\d)\d{6}(?!\d)""")
    private val spacedCodeRegex = Regex("""(?<!\d)(\d{3})[ -]?(\d{3})(?!\d)""")
    private val hostPortRegex = Regex("""(\d{1,3}(?:\.\d{1,3}){3})\s*:\s*(\d{2,5})""")

    fun parse(texts: List<String>): PairingDialog? {
        val code = texts.firstNotNullOfOrNull { text ->
            codeRegex.find(text)?.value
                ?: spacedCodeRegex.find(text)?.let {
                    it.groupValues[1] + it.groupValues[2]
                }
        } ?: return null

        val hostPort = texts.asSequence()
            .mapNotNull(hostPortRegex::find)
            .firstOrNull()
        val port = hostPort?.groupValues?.get(2)?.toIntOrNull()?.takeIf { it in 1..65535 }
        return PairingDialog(
            code = code,
            host = hostPort?.groupValues?.get(1),
            port = port,
        )
    }
}
