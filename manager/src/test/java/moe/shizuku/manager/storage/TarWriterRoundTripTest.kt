package moe.shizuku.manager.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import rikka.shizuku.server.storage.TarExtractor
import rikka.shizuku.server.storage.TarWriter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

/**
 * TarWriter → TarExtractor 的长路径往返（纯 JVM）。
 *
 * ustar 单条目只能放 prefix(155) + name(100)，拆不出来时 TarWriter 以前直接抛
 * "tar entry name too long"，深层目录备份失败；现在改为写 GNU longname（'L'）扩展条目，
 * TarExtractor 也必须能把它还原回完整路径。
 */
class TarWriterRoundTripTest {

    @Test
    fun `long path over ustar limit round trips via GNU longname`() {
        val base = Files.createTempDirectory("shizako-tar-long-").toFile()
        try {
            val src = File(base, "src-root")
            var dir = src
            // 每段 60 个字符、6 层：总路径远超 100 字节 name，且无法拆成 prefix(155)+name(100)
            val segmentNames = (0 until 6).map { i -> "segment-$i-" + "x".repeat(50) }
            for (name in segmentNames) {
                dir = File(dir, name)
            }
            assertTrue(dir.mkdirs())
            val payload = "long-path-content"
            File(dir, "payload.txt").writeText(payload)

            val out = ByteArrayOutputStream()
            TarWriter.write(src, out, null)

            val dst = File(base, "dst-root")
            val count = TarExtractor.extract(dst, ByteArrayInputStream(out.toByteArray()), null)
            assertEquals(8, count) // src-root + 6 层目录 + payload.txt

            var extracted = File(dst, "src-root")
            for (name in segmentNames) {
                extracted = File(extracted, name)
            }
            val restored = File(extracted, "payload.txt")
            assertTrue("restored file should exist: $restored", restored.isFile)
            assertEquals(payload, restored.readText())
        } finally {
            base.deleteRecursively()
        }
    }
}
