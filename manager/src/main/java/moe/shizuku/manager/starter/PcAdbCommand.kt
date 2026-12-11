package moe.shizuku.manager.starter

/**
 * Builds the command shown for activation from a computer.
 *
 * `adb tcpip` restarts adbd. Keeping the host commands on separate lines works
 * in PowerShell, cmd, and POSIX shells, unlike `&&`.
 */
internal object PcAdbCommand {

    fun build(
        internalCommand: String,
        tcpMode: Boolean,
        tcpPort: Int,
    ): String {
        val shellCommand = "adb shell $internalCommand"
        if (!tcpMode) return shellCommand

        return buildString {
            append("adb tcpip ")
            append(tcpPort)
            append('\n')
            append("adb wait-for-device")
            append('\n')
            append(shellCommand)
        }
    }
}
