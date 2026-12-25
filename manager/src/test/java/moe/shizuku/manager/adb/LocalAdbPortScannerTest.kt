package moe.shizuku.manager.adb

import moe.shizuku.manager.adb.AdbProtocol.A_AUTH
import moe.shizuku.manager.adb.AdbProtocol.A_CNXN
import moe.shizuku.manager.adb.AdbProtocol.A_MAXDATA
import moe.shizuku.manager.adb.AdbProtocol.A_OPEN
import moe.shizuku.manager.adb.AdbProtocol.A_STLS
import moe.shizuku.manager.adb.AdbProtocol.A_STLS_VERSION
import moe.shizuku.manager.adb.AdbProtocol.A_VERSION
import moe.shizuku.manager.adb.AdbProtocol.ADB_AUTH_TOKEN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 本机 ADB 端口兜底的纯 JVM 回归测试（不需要模拟器）。
 *
 * 覆盖：/proc/net/tcp 与 tcp6 解析、LISTEN(0A) 过滤、uid/地址分类、畸形行、
 * 候选排序与排除、ADB 握手头分类、ephemeral 兜底范围。
 */
class LocalAdbPortScannerTest {

    private val header =
        "  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode"

    /** 按内核 /proc/net/tcp{,6} 的字段顺序拼一行；只用于构造测试数据。 */
    private fun tcpLine(
        local: String,
        uid: String = "2000",
        state: String = "0A",
    ): String =
        "   0: $local 00000000:0000 $state 00000000:00000000 00:00000000 00000000 $uid        0 1000 1 0000000000000000 100 0 0 10 0"

    @Test
    fun parsesIpv4ListenersAndSkipsMalformedRows() {
        val text = listOf(
            header,
            tcpLine("0100007F:15B3"), // 127.0.0.1:5555 uid 2000
            tcpLine("00000000:0CEA", uid = "1000"), // 0.0.0.0:3306 uid 1000
            tcpLine("0101A8C0:8FF9"), // 192.168.1.1:36857 -> 非回环，保留给后续过滤
            tcpLine("0100007F:1F90", state = "01"), // ESTABLISHED，不是监听
            tcpLine("0100007F:1F90", state = "06"), // TIME_WAIT，不是监听
            "   9: 0100007F:ZZZZ 00000000:0000 0A 00000000:00000000 00:00000000 00000000  2000        0 1000",
            "  10: 0100007F:1F90 00000000:0000 0A 00000000:00000000 00:00000000 00000000",
            "  11: 0100007F:1F90 00000000:0000 0A 00000000:00000000 00:00000000 00000000  uid 0 1000",
            "  12: 0100007F:0000 00000000:0000 0A 00000000:00000000 00:00000000 00000000  2000        0 1000",
            "  xx: 0100007F:1F90 00000000:0000 0A 00000000:00000000 00:00000000 00000000  2000        0 1000",
            "  14: 0100007F:1F900 00000000:0000 0A 00000000:00000000 00:00000000 00000000  2000        0 1000",
            "  15: 0100007F:1F90 00000000:0000 0X 00000000:00000000 00:00000000 00000000  2000        0 1000",
            "  16: 0100007F:1F90 00000000:0000 0B 00000000:00000000 00:00000000 00000000  2000        0 1000",
            "  17: 0100007F1F90 00000000:0000 0A 00000000:00000000 00:00000000 00000000  2000        0 1000",
            "  18: 0100007F00:1F90 00000000:0000 0A 00000000:00000000 00:00000000 00000000  2000        0 1000",
            "garbage",
            "",
        ).joinToString("\n")

        val parsed = ProcNetTcp.parse(text, ipv6 = false)
        assertEquals(listOf(5555, 3306, 36857), parsed.map { it.port })
        assertEquals(ListeningSocket(5555, 2000, "127.0.0.1", BindScope.LOOPBACK, false), parsed[0])
        assertEquals(ListeningSocket(3306, 1000, "0.0.0.0", BindScope.WILDCARD, false), parsed[1])
        assertEquals(ListeningSocket(36857, 2000, "192.168.1.1", BindScope.OTHER, false), parsed[2])
    }

    @Test
    fun parsesTcp6WildcardShellListenerFromWirelessDebugging() {
        val text = listOf(
            header,
            tcpLine("00000000000000000000000000000000:8FF9"), // :: : 36857 uid 2000（issue #34 现场形态）
            tcpLine("00000000000000000000000000000000:8FF9", state = "01"), // 非监听行必须忽略
        ).joinToString("\n")

        val parsed = ProcNetTcp.parse(text, ipv6 = true)
        assertEquals(1, parsed.size)
        val socket = parsed.single()
        assertEquals(36857, socket.port)
        assertEquals(2000, socket.uid)
        assertEquals("::", socket.address)
        assertEquals(BindScope.WILDCARD, socket.scope)
        assertTrue(socket.ipv6)
        assertEquals("port=36857 uid=2000 bind=:: family=tcp6", socket.describe())
    }

    @Test
    fun classifiesTcp6LoopbackMappedAndOtherAddresses() {
        val text = listOf(
            header,
            tcpLine("00000000000000000000000001000000:15B3"), // ::1:5555
            tcpLine("0000000000000000FFFF00000100007F:A895"), // ::ffff:127.0.0.1:43157
            tcpLine("0000000000000000FFFF000000000000:8FFB"), // ::ffff:0.0.0.0:36859
            tcpLine("000080FE000000000000000000000000:9C41"), // fe80:: : 40001
            tcpLine("0".repeat(31) + ":15B3"), // 地址长度非法
            tcpLine("00000000000000000000000001000000:15B3", state = "01"), // 非监听
        ).joinToString("\n")

        val byPort = ProcNetTcp.parse(text, ipv6 = true).associateBy { it.port }
        assertEquals(setOf(5555, 43157, 36859, 40001), byPort.keys)
        assertEquals("::1", byPort.getValue(5555).address)
        assertEquals(BindScope.LOOPBACK, byPort.getValue(5555).scope)
        assertEquals("::ffff:127.0.0.1", byPort.getValue(43157).address)
        assertEquals(BindScope.LOOPBACK, byPort.getValue(43157).scope)
        assertEquals("::ffff:0.0.0.0", byPort.getValue(36859).address)
        assertEquals(BindScope.WILDCARD, byPort.getValue(36859).scope)
        assertEquals(BindScope.OTHER, byPort.getValue(40001).scope)
        assertTrue(byPort.values.all { it.ipv6 })
    }

    @Test
    fun ranksWildcardEphemeralShellListenerBeforeOtherCandidates() {
        val tcp = listOf(
            tcpLine("00000000:9088"), // 0.0.0.0:37000 shell ephemeral
            tcpLine("00000000:A410", uid = "10123"), // 普通 App uid：排除
            tcpLine("00000000:14E9"), // 5353 mDNS：明确非 ADB
            tcpLine("00000000:13AD", uid = "0"), // 5037 adb server：明确非 ADB
            tcpLine("00000000:0035", uid = "0"), // 53：特权端口
            tcpLine("00000000:15B3"), // 0.0.0.0:5555（与 tcp6 重复，优先级更低）
            tcpLine("0100007F:A028", uid = "1000"), // 127.0.0.1:41000 system
            tcpLine("0101A8C0:9C42"), // 192.168.1.1:40002：非回环
            tcpLine("00000000:AFC8"), // 0.0.0.0:45000：稍后由 excludePorts 排除
        ).joinToString("\n")
        val tcp6 = listOf(
            tcpLine("00000000000000000000000000000000:8FF9"), // :: : 36857 shell ephemeral（最高优先）
            tcpLine("00000000000000000000000000000000:15B3"), // :: : 5555 shell（非 ephemeral）
            tcpLine("0000000000000000FFFF00000100007F:A895"), // ::ffff:127.0.0.1:43157 shell ephemeral
            tcpLine("00000000000000000000000000000000:9C40", uid = "0"), // :: : 40000 root ephemeral
            tcpLine("000080FE000000000000000000000000:9C41"), // fe80:: : 40001（非回环）
        ).joinToString("\n")

        val sockets = ProcNetTcp.parse(tcp, ipv6 = false) + ProcNetTcp.parse(tcp6, ipv6 = true)
        val ranked = ProcNetTcp.rank(sockets, excludePorts = setOf(45000))

        assertEquals(listOf(36857, 37000, 5555, 43157, 40000, 41000), ranked.map { it.port })
        assertEquals("::", ranked.first().address)
        assertTrue(ranked.first().ipv6)
        assertEquals(BindScope.WILDCARD, ranked[1].scope)
        assertEquals(BindScope.LOOPBACK, ranked.single { it.port == 43157 }.scope)
        // 同端口在 tcp 与 tcp6 同时出现时只保留优先级更高的 tcp6 条目
        assertEquals(1, ranked.count { it.port == 5555 })
        assertTrue(ranked.single { it.port == 5555 }.ipv6)
        assertTrue(ranked.none { it.port in setOf(42000, 5353, 5037, 53, 45000, 40002, 40001) })

        // 已试过的端口不再作为候选；移除 top 后下一个补上
        val withoutTop = ProcNetTcp.rank(sockets, excludePorts = setOf(36857, 45000))
        assertEquals(37000, withoutTop.first().port)
        assertTrue(withoutTop.none { it.port == 36857 })
    }

    @Test
    fun ephemeralSweepStaysInLoopbackRangeAndSkipsTriedPorts() {
        val ports = ProcNetTcp.ephemeralSweepPorts(excludePorts = setOf(32768, 37000, 65535))
        assertTrue(ports.all { it in ProcNetTcp.SWEEP_RANGE })
        assertEquals(ProcNetTcp.SWEEP_RANGE.first + 1, ports.first())
        assertEquals(ProcNetTcp.SWEEP_RANGE.last - 1, ports.last())
        // API37 现场未被旧版扫到的 TLS 端口 42927 必须包含在默认扫描序列里。
        val defaultPorts = ProcNetTcp.ephemeralSweepPorts(emptySet())
        assertTrue(defaultPorts.contains(42927))
        assertEquals(42927 - ProcNetTcp.SWEEP_RANGE.first, defaultPorts.indexOf(42927))
        assertTrue((1 until defaultPorts.size).all { defaultPorts[it - 1] < defaultPorts[it] })
        assertFalse(ports.contains(32768))
        assertFalse(ports.contains(37000))
        assertFalse(ports.contains(65535))
        // 明确非 ADB 的端口与特权端口都不在 ephemeral 扫描范围里
        assertFalse(ports.contains(6466))
        assertFalse(ports.contains(6467))
        assertFalse(ports.contains(53))
        assertFalse(ports.contains(5037))
        assertFalse(ports.contains(5353))
        assertEquals(ProcNetTcp.SWEEP_RANGE.count() - 3, ports.size)
    }

    @Test
    fun handshakeProbeClassifiesStlsAuthAndCnxnResponses() {
        val stls = AdbMessage(A_STLS, A_STLS_VERSION, 0, ByteArray(0)).toByteArray()
        val auth = AdbMessage(A_AUTH, ADB_AUTH_TOKEN, 0, ByteArray(20)).toByteArray()
        val cnxn = AdbMessage(A_CNXN, A_VERSION, A_MAXDATA, "device::").toByteArray()

        assertEquals(AdbProbeResult.TLS, AdbHandshakeProbe.classify(stls))
        assertEquals(AdbProbeResult.PLAIN, AdbHandshakeProbe.classify(auth))
        assertEquals(AdbProbeResult.PLAIN, AdbHandshakeProbe.classify(cnxn))
        assertTrue(AdbProbeResult.TLS.isAdb)
        assertTrue(AdbProbeResult.PLAIN.isAdb)
        assertFalse(AdbProbeResult.NOT_ADB.isAdb)
        assertFalse(AdbProbeResult.UNREACHABLE.isAdb)
    }

    @Test
    fun handshakeProbeRejectsCorruptTruncatedAndNonHandshakeHeaders() {
        val stls = AdbMessage(A_STLS, A_STLS_VERSION, 0, ByteArray(0)).toByteArray()

        val corruptMagic = stls.copyOf().also { it[23] = (it[23].toInt() xor 0x01).toByte() }
        assertEquals(AdbProbeResult.NOT_ADB, AdbHandshakeProbe.classify(corruptMagic))
        assertEquals(AdbProbeResult.NOT_ADB, AdbHandshakeProbe.classify(ByteArray(0)))
        assertEquals(AdbProbeResult.NOT_ADB, AdbHandshakeProbe.classify(ByteArray(23)))
        assertEquals(AdbProbeResult.NOT_ADB, AdbHandshakeProbe.classify(ByteArray(24) { 0x41 }))
        assertEquals(
            AdbProbeResult.NOT_ADB,
            AdbHandshakeProbe.classify(AdbMessage(A_OPEN, 1, 0, "shell:id").toByteArray()),
        )
        val oversized = stls.copyOf().also {
            ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(12, 2_000_000)
        }
        assertEquals(AdbProbeResult.NOT_ADB, AdbHandshakeProbe.classify(oversized))

        // 非法端口在建立 socket 之前就被拒绝；测试永远不连接真实端口
        assertEquals(AdbProbeResult.UNREACHABLE, AdbHandshakeProbe.probe(0, 50, 50))
        assertEquals(AdbProbeResult.UNREACHABLE, AdbHandshakeProbe.probe(65536, 50, 50))
    }
}
