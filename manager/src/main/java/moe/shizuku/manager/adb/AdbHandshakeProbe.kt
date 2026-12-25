package moe.shizuku.manager.adb

import moe.shizuku.manager.adb.AdbProtocol.A_AUTH
import moe.shizuku.manager.adb.AdbProtocol.A_CNXN
import moe.shizuku.manager.adb.AdbProtocol.A_MAXDATA
import moe.shizuku.manager.adb.AdbProtocol.A_STLS
import moe.shizuku.manager.adb.AdbProtocol.A_VERSION
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 只针对 `127.0.0.1` 的轻量 ADB 握手探测结果。 */
internal enum class AdbProbeResult {
    /** adbd 回了 A_STLS：这是无线调试的 ADB TLS 端口。 */
    TLS,

    /** adbd 回了 A_CNXN / A_AUTH：这是经典（非 TLS）ADB 端口。 */
    PLAIN,

    /** 能连上，但对 ADB 握手头没有给出合法应答（不是 ADB 服务）。 */
    NOT_ADB,

    /** 回环 TCP 连不上。 */
    UNREACHABLE;

    val isAdb: Boolean get() = this == TLS || this == PLAIN
}

/**
 * ADB 握手的「只看头」探测：只用于在把候选交给 [AdbStarter] 之前确认它真的是 adbd。
 *
 * 行为被刻意压到最小：
 * - 只连 `127.0.0.1`；
 * - 只发一个与 [AdbClient.connect] 首个包相同的 A_CNXN，然后读 24 字节应答头；
 * - 校验 ADB magic（command 取反）与握手阶段命令（STLS / AUTH / CNXN）；
 * - 不做 TLS 握手、不发签名 / 公钥 —— 因此**不会触发设备上的授权确认框**，
 *   也完全不读写密钥。
 *
 * 非 ADB 服务最多被连接一次、被短超时（默认 300ms 连接 + 1s 读）对待，
 * 不会被 [AdbStarter] 的 8 次重试拖住。
 */
internal object AdbHandshakeProbe {

    private const val HOST = "127.0.0.1"
    private const val HEADER_LENGTH = 24

    /** 只读头；data_length 只需在合理范围（真实握手数据最大 4096）。 */
    private const val MAX_HANDSHAKE_DATA_LENGTH = 1 shl 20

    /**
     * 纯函数：校验 24 字节 ADB 应答头并归类。坏 magic、过短的包、非握手命令都判为 NOT_ADB。
     */
    fun classify(header: ByteArray): AdbProbeResult {
        if (header.size < HEADER_LENGTH) return AdbProbeResult.NOT_ADB
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val command = buffer.int
        buffer.int // arg0
        buffer.int // arg1
        val dataLength = buffer.int
        buffer.int // data_crc32
        val magic = buffer.int
        if (magic != command.inv()) return AdbProbeResult.NOT_ADB
        if (dataLength < 0 || dataLength > MAX_HANDSHAKE_DATA_LENGTH) return AdbProbeResult.NOT_ADB
        return when (command) {
            A_STLS -> AdbProbeResult.TLS
            A_CNXN, A_AUTH -> AdbProbeResult.PLAIN
            else -> AdbProbeResult.NOT_ADB
        }
    }

    /**
     * 向 `127.0.0.1:[port]` 发一次 A_CNXN 并读取应答头。
     * 任何异常都映射成 [AdbProbeResult]，不会抛出。
     */
    fun probe(
        port: Int,
        connectTimeoutMs: Int = 300,
        readTimeoutMs: Int = 1_000,
    ): AdbProbeResult {
        if (port !in 1..65535) return AdbProbeResult.UNREACHABLE
        val socket = Socket()
        var connected = false
        try {
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(HOST, port), connectTimeoutMs.coerceAtLeast(1))
            connected = true
            // 兜底扫描 ephemeral 端口时，内核可能把同一个端口选成源端口，形成 TCP 自连接；
            // 那样读到的是我们自己刚写进去的 A_CNXN，会被误判成 ADB。本地端口 == 目标端口
            // 只可能是自连接（真正的监听者占着该端口，内核不会把它再分给客户端），直接拒绝。
            if (socket.localPort == port) return AdbProbeResult.NOT_ADB
            socket.soTimeout = readTimeoutMs.coerceAtLeast(1)
            val output = socket.getOutputStream()
            output.write(AdbMessage(A_CNXN, A_VERSION, A_MAXDATA, "host::").toByteArray())
            output.flush()

            val header = ByteArray(HEADER_LENGTH)
            val input = socket.getInputStream()
            var offset = 0
            while (offset < HEADER_LENGTH) {
                val read = input.read(header, offset, HEADER_LENGTH - offset)
                if (read < 0) return AdbProbeResult.NOT_ADB
                offset += read
            }
            return classify(header)
        } catch (_: SecurityException) {
            return AdbProbeResult.UNREACHABLE
        } catch (_: IOException) {
            return if (connected) AdbProbeResult.NOT_ADB else AdbProbeResult.UNREACHABLE
        } finally {
            runCatching { socket.close() }
        }
    }
}
