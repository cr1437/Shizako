package moe.shizuku.manager.adb

import android.content.Context
import android.util.Log
import moe.shizuku.manager.AppConstants
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.activation.ActivationRunner
import rikka.shizuku.Shizuku

/**
 * Keeps adbd's classic port in persist.adb.tcp.port across reboots.
 *
 * The shell uid normally cannot write adbd's persistent property, while root and
 * the Samsung system uid can. Persisting the preference only after a successful
 * write and read-back keeps the switch from claiming a reboot recovery that the
 * platform refused.
 */
object AdbPortPersistence {

    private const val TAG = "AdbPortPersistence"
    private const val PROPERTY = "persist.adb.tcp.port"

    enum class Outcome {
        APPLIED,
        REFUSED,
        UNKNOWN,
        UNAVAILABLE,
    }

    fun setEnabled(context: Context, enabled: Boolean): Outcome {
        if (!Shizuku.pingBinder()) return Outcome.UNAVAILABLE

        val port = if (enabled) AdbStarter.TCP_MODE_PORT else 0
        val write = ActivationRunner.run("setprop $PROPERTY $port", timeoutSeconds = 15)
        val readBack = read()
        val outcome = classify(write.exitCode, readBack, port)

        when (outcome) {
            Outcome.APPLIED -> {
                ShizukuSettings.setPersistAdbPortEnabled(enabled)
                if (enabled) ShizukuSettings.setTcpMode(true)
                Log.i(TAG, "$PROPERTY=$port confirmed")
            }
            Outcome.REFUSED -> Log.w(
                TAG,
                "$PROPERTY write refused (exit=${write.exitCode}, readBack=$readBack): ${write.output}",
            )
            Outcome.UNKNOWN -> Log.w(
                TAG,
                "Could not confirm $PROPERTY (exit=${write.exitCode}): ${write.output}",
            )
            Outcome.UNAVAILABLE -> Unit
        }
        return outcome
    }

    fun read(): Int? {
        if (!Shizuku.pingBinder()) return null
        val result = ActivationRunner.run("getprop $PROPERTY", timeoutSeconds = 10)
        if (result.error != null || result.timedOut) return null
        return result.output.lineSequence()
            .map(String::trim)
            .firstNotNullOfOrNull(String::toIntOrNull)
    }

    internal fun classify(
        exitCode: Int,
        readBack: Int?,
        wanted: Int,
    ): Outcome = when {
        readBack == wanted -> Outcome.APPLIED
        exitCode > 0 || readBack != null -> Outcome.REFUSED
        else -> Outcome.UNKNOWN
    }
}
