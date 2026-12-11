package moe.shizuku.manager.adb

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.shizuku.manager.ShizukuSettings
import java.net.ConnectException

/**
 * Shared pairing transaction used by the notification flow and the accessibility
 * reader. The key is committed only after adbd accepts the pairing.
 */
object AdbPairingRunner {

    private const val TAG = "AdbPairingRunner"

    data class Result(val error: Throwable?) {
        val success: Boolean get() = error == null
    }

    suspend fun pair(
        context: Context,
        code: String,
        candidatePorts: Collection<Int>,
    ): Result = withContext(Dispatchers.IO) {
        if (code.length != 6 || !code.all(Char::isDigit)) {
            return@withContext Result(IllegalArgumentException("pairing code must be six digits"))
        }

        val ports = candidatePorts.filter { it in 1..65535 }.distinct()
        if (ports.isEmpty()) {
            return@withContext Result(PairingRunnerAbortedException("no usable pairing port"))
        }

        val preferences = ShizukuSettings.getPreferences()
        val keyStore = DeferredAdbKeyStore(PreferenceAdbKeyStore(preferences))
        val key = try {
            AdbKey(keyStore, "shizuku")
        } catch (error: Throwable) {
            return@withContext Result(AdbKeyException(error))
        }
        val hosts = AdbPairingClient.candidateHosts(context)
        var lastError: Throwable? = null

        for ((index, port) in ports.withIndex()) {
            val result = runCatching {
                AdbPairingClient(hosts, port, code, key).use { it.start() }
            }
            if (result.isSuccess) {
                keyStore.commit()
                AdbPairingState.markPaired(preferences)
                Log.i(TAG, "Wireless debugging paired on port $port")
                return@withContext Result(null)
            }

            lastError = result.exceptionOrNull()
            Log.w(
                TAG,
                "Pairing failed on port $port (${lastError?.javaClass?.simpleName}: ${lastError?.message})",
            )
            if (!shouldTryNextPort(lastError, index < ports.lastIndex)) break
        }

        Result(lastError ?: PairingRunnerAbortedException("pairing failed"))
    }

    internal fun shouldTryNextPort(error: Throwable?, hasNext: Boolean): Boolean =
        hasNext && error is ConnectException
}

internal class PairingRunnerAbortedException(message: String) : IllegalStateException(message)
