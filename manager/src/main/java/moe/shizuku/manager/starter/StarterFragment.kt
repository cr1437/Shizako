package moe.shizuku.manager.starter

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.topjohnwu.superuser.CallbackList
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import moe.shizuku.manager.AppConstants.EXTRA
import moe.shizuku.manager.R
import moe.shizuku.manager.ShizukuSettings
import moe.shizuku.manager.adb.AdbClient
import moe.shizuku.manager.adb.AdbKey
import moe.shizuku.manager.adb.AdbKeyException
import moe.shizuku.manager.adb.PreferenceAdbKeyStore
import moe.shizuku.manager.databinding.FragmentSubPageBinding
import moe.shizuku.manager.databinding.FragmentStarterBinding
import rikka.lifecycle.Resource
import rikka.lifecycle.Status
import rikka.lifecycle.viewModels
import rikka.shizuku.Shizuku
import java.net.ConnectException
import javax.net.ssl.SSLProtocolException

private class NotRootedException : Exception()

/**
 * 服务启动输出页（已迁入 Navigation，原 StarterActivity）。
 * 启动参数通过 Navigation arguments 传入（key 与原 Activity extra 相同）。逻辑不变。
 */
class StarterFragment : Fragment() {

    private var shell: FragmentSubPageBinding? = null

    /** 服务起来后延迟关窗用的回调。必须能在视图销毁时撤掉：
     *  以前是匿名 lambda 直接 postDelayed，Fragment 已经不在 FragmentManager 里了
     *  回调还在跑，`findNavController()` 内部调用 `getParentFragmentManager()` 就抛
     *  `IllegalStateException: Fragment StarterFragment{...} not associated with a
     *  fragment manager`（zako3.12 线上崩溃日志）。 */
    private val navigateUpRunnable = Runnable {
        if (!isAdded || isRemoving) return@Runnable
        val nav = runCatching { findNavController() }.getOrNull() ?: return@Runnable
        runCatching { nav.navigateUp() }
    }

    /** 等服务的监听器，销毁时要摘掉，否则会留到下一次 binder 事件上 */
    private var binderReceivedListener: Shizuku.OnBinderReceivedListener? = null

    private var autoCloseArmed = false
    private var systemTimeout: Runnable? = null

    private val viewModel by viewModels {
        ViewModel(
            requireContext().applicationContext,
            arguments?.getBoolean(EXTRA_IS_ROOT, true) ?: true,
            arguments?.getBoolean(EXTRA_IS_SYSTEM, false) ?: false,
            arguments?.getString(EXTRA_HOST),
            arguments?.getInt(EXTRA_PORT, 0) ?: 0
        )
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val shell = FragmentSubPageBinding.inflate(inflater, container, false)
        this.shell = shell
        val binding = FragmentStarterBinding.inflate(inflater, shell.contentContainer, true)

        viewModel.output.observe(viewLifecycleOwner) {
            val output = it.data!!.trim()
            if (!autoCloseArmed && output.endsWith("info: shizuku_starter exit with 0")) {
                autoCloseArmed = true
                viewModel.appendOutput("")
                viewModel.appendOutput("Waiting for service...")

                val listener = object : Shizuku.OnBinderReceivedListener {
                    override fun onBinderReceived() {
                        binderReceivedListener?.let { Shizuku.removeBinderReceivedListener(it) }
                        binderReceivedListener = null
                        viewModel.appendOutput("Service started, this window will be automatically closed in 3 seconds")

                        view?.removeCallbacks(navigateUpRunnable)
                        view?.postDelayed(navigateUpRunnable, 3000)
                    }
                }
                binderReceivedListener = listener
                Shizuku.addBinderReceivedListener(listener)
            } else if (it.status == Status.ERROR) {
                var message = 0
                when (it.error) {
                    is AdbKeyException -> {
                        message = R.string.adb_error_key_store
                    }
                    is NotRootedException -> {
                        message = R.string.start_with_root_failed
                    }
                    is ConnectException -> {
                        message = R.string.cannot_connect_port
                    }
                    is SSLProtocolException -> {
                        message = R.string.adb_pair_required
                    }
                    is FotaAgent.UnavailableException -> {
                        message = R.string.start_failed_system_no_agent
                    }
                }

                if (message != 0) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setMessage(message)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                        .also { moe.shizuku.manager.ui.glass.GlassWindow.applyIfGlass(it) }
                }
            }
            binding.text1.text = output
        }

        return shell.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val shell = shell ?: return
        shell.toolbar.title = getString(R.string.starter)
        shell.toolbar.setNavigationOnClickListener {
            findNavController().navigateUp()
        }

        if (arguments?.getBoolean(EXTRA_IS_SYSTEM, false) == true) {
            val handler = Handler(Looper.getMainLooper())
            val listener = object : Shizuku.OnBinderReceivedListener {
                override fun onBinderReceived() {
                    Shizuku.removeBinderReceivedListener(this)
                    binderReceivedListener = null
                    systemTimeout?.let(handler::removeCallbacks)
                    systemTimeout = null
                    ShizukuSettings.setLastLaunchMode(ShizukuSettings.LaunchMethod.SYSTEM)
                    viewModel.appendOutput("Service started through Samsung system UID")
                    view?.removeCallbacks(navigateUpRunnable)
                    view?.postDelayed(navigateUpRunnable, 3000)
                }
            }
            binderReceivedListener = listener
            Shizuku.addBinderReceivedListener(listener)

            systemTimeout = Runnable {
                if (!isAdded || Shizuku.pingBinder()) return@Runnable
                viewModel.appendOutput("System-UID start timed out")
                MaterialAlertDialogBuilder(requireContext())
                    .setMessage(R.string.start_failed_system_timeout)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
                    .also { moe.shizuku.manager.ui.glass.GlassWindow.applyIfGlass(it) }
            }.also { handler.postDelayed(it, SYSTEM_START_TIMEOUT_MS) }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binderReceivedListener?.let { Shizuku.removeBinderReceivedListener(it) }
        binderReceivedListener = null
        systemTimeout?.let { Handler(Looper.getMainLooper()).removeCallbacks(it) }
        systemTimeout = null
        autoCloseArmed = false
        shell?.root?.removeCallbacks(navigateUpRunnable)
        shell = null
    }

    companion object {

        const val EXTRA_IS_ROOT = "$EXTRA.IS_ROOT"
        const val EXTRA_IS_SYSTEM = "$EXTRA.IS_SYSTEM"
        const val EXTRA_HOST = "$EXTRA.HOST"
        const val EXTRA_PORT = "$EXTRA.PORT"
        private const val SYSTEM_START_TIMEOUT_MS = 90_000L
    }
}

private class ViewModel(context: Context, root: Boolean, system: Boolean, host: String?, port: Int) :
    androidx.lifecycle.ViewModel() {

    private val appContext = context.applicationContext
    private val sb = StringBuilder()
    private val _output = MutableLiveData<Resource<StringBuilder>>()

    val output = _output as LiveData<Resource<StringBuilder>>

    init {
        try {
            if (root) {
                startRoot()
            } else if (system) {
                startSystem()
            } else {
                startAdb(host!!, port)
            }
        } catch (e: Throwable) {
            postResult(e)
        }
    }

    fun appendOutput(line: String) {
        sb.appendLine(line)
        postResult()
    }

    private fun postResult(throwable: Throwable? = null) {
        if (throwable == null)
            _output.postValue(Resource.success(sb))
        else
            _output.postValue(Resource.error(throwable, sb))
    }

    private fun startRoot() {
        sb.append("Starting with root...").append('\n').append('\n')
        postResult()

        GlobalScope.launch(Dispatchers.IO) {
            if (!Shell.getShell().isRoot) {
                Shell.getCachedShell()?.close()
                sb.append('\n').append("Can't open root shell, try again...").append('\n')

                postResult()
                if (!Shell.getShell().isRoot) {
                    sb.append('\n').append("Still not :(").append('\n')
                    postResult(NotRootedException())
                    return@launch
                }
            }

            Shell.cmd(Starter.internalCommand).to(object : CallbackList<String?>() {
                override fun onAddElement(s: String?) {
                    sb.append(s).append('\n')
                    postResult()
                }
            }).submit {
                if (it.code != 0) {
                    sb.append('\n').append("Send this to developer may help solve the problem.")
                    postResult()
                }
            }
        }
    }

    private fun startAdb(host: String, port: Int) {
        sb.append("Starting with wireless adb in port $port...").append('\n').append('\n')
        postResult()

        GlobalScope.launch(Dispatchers.IO) {
            val key = try {
                AdbKey(PreferenceAdbKeyStore(ShizukuSettings.getPreferences()), "shizuku")
            } catch (e: Throwable) {
                e.printStackTrace()
                sb.append('\n').append(Log.getStackTraceString(e))

                postResult(AdbKeyException(e))
                return@launch
            }

            AdbClient(host, port, key).runCatching {
                connect()
                shellCommand(Starter.internalCommand) {
                    sb.append(String(it))
                    postResult()
                }
                close()
            }.onFailure {
                it.printStackTrace()

                sb.append('\n').append(Log.getStackTraceString(it))
                postResult(it)
            }
        }
    }

    private fun startSystem() {
        sb.append("Starting through Samsung FOTA system UID...").append('\n').append('\n')
        postResult()

        GlobalScope.launch(Dispatchers.IO) {
            runCatching {
                FotaAgent.start(appContext)
            }.onFailure {
                sb.append('\n').append(Log.getStackTraceString(it))
                postResult(it)
            }
        }
    }
}
