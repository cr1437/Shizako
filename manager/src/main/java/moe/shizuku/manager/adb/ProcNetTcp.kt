package moe.shizuku.manager.adb

import java.net.InetAddress

/** 本机监听地址相对 `127.0.0.1` 的可达性分类。 */
internal enum class BindScope {
    /** `::` / `0.0.0.0`（含 `::ffff:0.0.0.0`）：通配绑定，从回环可以连到。 */
    WILDCARD,

    /** `127.0.0.1` / `::1` / `::ffff:127.0.0.1`：回环绑定。 */
    LOOPBACK,

    /** 具体局域网 / 链路本地地址：连 `127.0.0.1` 连不到，直接排除。 */
    OTHER,
}

/**
 * `/proc/net/tcp{,6}` 里一条处于 LISTEN(0A) 状态的 TCP socket 元数据。
 *
 * 只读内核暴露的 socket 元数据（地址、端口、状态、uid）；不碰进程内容，
 * 更不碰任何密钥文件。
 */
internal data class ListeningSocket(
    val port: Int,
    val uid: Int,
    val address: String,
    val scope: BindScope,
    val ipv6: Boolean,
) {
    fun describe(): String =
        "port=$port uid=$uid bind=$address family=${if (ipv6) "tcp6" else "tcp"}"
}

/**
 * 解析 `/proc/net/tcp` 与 `/proc/net/tcp6`，并按「最可能是本机 adbd」排序。
 *
 * 内核行为（net/ipv4/tcp_ipv4.c、net/ipv6/tcp_ipv6.c）：
 * ```
 *   sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode
 *    0: 0100007F:1F90 00000000:0000 0A 00000000:00000000 00:00000000 00000000  2000        0 25301 1 ...
 * ```
 * 地址按「每个 32 位字的主机字节序」打印：IPv4 `127.0.0.1` 是 `0100007F`；
 * IPv6 `::1` 是 `...01000000`，`::ffff:127.0.0.1` 是
 * `0000000000000000FFFF00000100007F`。端口 `%04X` 则是正常数值
 * （`8FF9` = 36857），不需要字节交换。
 */
internal object ProcNetTcp {

    const val STATE_LISTEN = 0x0A

    const val AID_ROOT = 0
    const val AID_SYSTEM = 1000
    const val AID_SHELL = 2000

    /** 只有这些 UID 才可能跑 adbd：shell（量产机）、root（root 版 adbd）、system。 */
    val ADB_UIDS = setOf(AID_ROOT, AID_SYSTEM, AID_SHELL)

    /** 1..1023 是特权 / 公认服务端口，adbd 的无线调试 TLS 端口不会落在这里。 */
    const val MIN_ADBD_PORT = 1024
    const val MAX_PORT = 65535

    /** 明确不是 adbd 的常见本地服务端口，避免无谓握手：adb server、mDNS、投屏。 */
    val DENIED_PORTS = setOf(5037, 5353, 6466, 6467)

    /** 无线调试随机端口通常落在 Linux ephemeral 范围（Android 默认 32768–60999）。 */
    val EPHEMERAL_RANGE = 32768..60999

    /** `/proc` 不可读时的最后兜底扫描范围；同时覆盖 IANA ephemeral 上半段。 */
    val SWEEP_RANGE = 32768..65535

    private val WHITESPACE = Regex("\\s+")

    /**
     * 解析一份 `/proc/net/tcp`（[ipv6] = false）或 `/proc/net/tcp6`（true）内容。
     * 只返回状态为 LISTEN(0A) 且字段合法的条目；表头、非监听连接与畸形行全部忽略。
     */
    fun parse(text: String, ipv6: Boolean): List<ListeningSocket> {
        val result = ArrayList<ListeningSocket>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val fields = line.split(WHITESPACE)
            if (fields.size < 8) continue
            val slot = fields[0]
            if (slot.length < 2 || !slot.endsWith(":") || !slot.dropLast(1).all(Char::isDigit)) continue
            val state = fields[3].toIntOrNull(16)
            if (state != STATE_LISTEN) continue
            val local = fields[1]
            val separator = local.lastIndexOf(':')
            if (separator <= 0 || separator == local.length - 1) continue
            val addressHex = local.substring(0, separator)
            val portHex = local.substring(separator + 1)
            if (addressHex.length != if (ipv6) 32 else 8) continue
            if (portHex.isEmpty() || portHex.length > 4) continue
            if (!isHex(addressHex) || !isHex(portHex)) continue
            val port = portHex.toInt(16)
            if (port !in 1..MAX_PORT) continue
            val uid = fields[7].toIntOrNull() ?: continue
            if (uid < 0) continue

            val (address, scope) = if (ipv6) parseIpv6(addressHex) else parseIpv4(addressHex)
            result.add(ListeningSocket(port, uid, address, scope, ipv6))
        }
        return result
    }

    /**
     * 过滤出可以交给 `127.0.0.1` 探测的候选，并排序（高优先级在前）。
     *
     * 排序目标：`::` / wildcard 上的 ephemeral shell uid 端口（无线调试 TLS 的典型形态）
     * 最优先；其次 loopback 上的 shell 端口；再次 root / system 等其它候选。
     */
    fun rank(
        sockets: List<ListeningSocket>,
        excludePorts: Set<Int> = emptySet(),
    ): List<ListeningSocket> {
        val bestByPort = LinkedHashMap<Int, ListeningSocket>()
        for (socket in sockets) {
            if (!isEligible(socket, excludePorts)) continue
            val existing = bestByPort[socket.port]
            if (existing == null || priority(socket) > priority(existing)) {
                bestByPort[socket.port] = socket
            }
        }
        return bestByPort.values.sortedWith(
            compareByDescending<ListeningSocket> { priority(it) }.thenBy { it.port },
        )
    }

    /**
     * `/proc` 不可读 / 没有候选时的最后兜底端口列表：仅 `127.0.0.1` 的 ephemeral 范围，
     * 去掉已试过和明确非 ADB 的端口。纯逻辑，供扫描器与单测使用。
     */
    fun ephemeralSweepPorts(excludePorts: Set<Int>): IntArray {
        val result = ArrayList<Int>(SWEEP_RANGE.last - SWEEP_RANGE.first + 1)
        for (port in SWEEP_RANGE) {
            if (port in excludePorts || port in DENIED_PORTS) continue
            result.add(port)
        }
        return result.toIntArray()
    }

    private fun isEligible(socket: ListeningSocket, excludePorts: Set<Int>): Boolean {
        if (socket.port !in MIN_ADBD_PORT..MAX_PORT) return false
        if (socket.uid !in ADB_UIDS) return false
        if (socket.scope == BindScope.OTHER) return false
        if (socket.port in excludePorts) return false
        if (socket.port in DENIED_PORTS) return false
        return true
    }

    private fun priority(socket: ListeningSocket): Int {
        var score = when (socket.uid) {
            AID_SHELL -> 300
            AID_ROOT -> 200
            AID_SYSTEM -> 100
            else -> 0
        }
        score += when (socket.scope) {
            BindScope.WILDCARD -> 60
            BindScope.LOOPBACK -> 30
            BindScope.OTHER -> 0
        }
        if (socket.port in EPHEMERAL_RANGE) score += 20
        if (socket.ipv6) score += 5
        return score
    }

    private fun parseIpv4(hex: String): Pair<String, BindScope> {
        val value = hex.toLong(16)
        // 内核按主机字节序打印每个 32 位字：0100007F => 127.0.0.1。
        val a = (value and 0xFF).toInt()
        val b = ((value shr 8) and 0xFF).toInt()
        val c = ((value shr 16) and 0xFF).toInt()
        val d = ((value shr 24) and 0xFF).toInt()
        val scope = when (value) {
            0L -> BindScope.WILDCARD
            0x0100007FL -> BindScope.LOOPBACK
            else -> BindScope.OTHER
        }
        return "$a.$b.$c.$d" to scope
    }

    private fun parseIpv6(hex: String): Pair<String, BindScope> {
        val bytes = ByteArray(16)
        for (word in 0 until 4) {
            val value = hex.substring(word * 8, word * 8 + 8).toLong(16)
            for (index in 0 until 4) {
                bytes[word * 4 + index] = ((value shr (8 * index)) and 0xFF).toByte()
            }
        }
        if (bytes.all { it.toInt() == 0 }) return "::" to BindScope.WILDCARD
        if (isIpv4Mapped(bytes)) {
            val v4 = bytes.copyOfRange(12, 16)
            val address = "::ffff:${v4[0].toInt() and 0xFF}.${v4[1].toInt() and 0xFF}.${v4[2].toInt() and 0xFF}.${v4[3].toInt() and 0xFF}"
            val scope = when {
                v4.all { it.toInt() == 0 } -> BindScope.WILDCARD
                v4[0].toInt() == 127 && v4[1].toInt() == 0 && v4[2].toInt() == 0 && v4[3].toInt() == 1 -> BindScope.LOOPBACK
                else -> BindScope.OTHER
            }
            return address to scope
        }
        val loopback = (0 until 15).all { bytes[it].toInt() == 0 } && bytes[15].toInt() == 1
        if (loopback) return "::1" to BindScope.LOOPBACK
        val address = runCatching { InetAddress.getByAddress(bytes).hostAddress }.getOrNull() ?: hex
        return address to BindScope.OTHER
    }

    private fun isIpv4Mapped(bytes: ByteArray): Boolean {
        for (index in 0 until 10) {
            if (bytes[index].toInt() != 0) return false
        }
        return bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()
    }

    private fun isHex(value: String): Boolean =
        value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
}
