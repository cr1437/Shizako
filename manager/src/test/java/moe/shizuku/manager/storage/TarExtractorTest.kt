package moe.shizuku.manager.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import rikka.shizuku.server.storage.TarExtractor
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Locale
import java.util.zip.GZIPOutputStream

/**
 * TarExtractor 的纯 JVM 测试（内存 gzip tar + 临时目录）。
 *
 * `extractReplacing` 的替换与回滚是 B1-01 的数据安全边界：
 * - 正常替换顶层条目，未涉及的同级内容保持不动；
 * - 旧目标移不开时不能丢掉旧数据；
 * - 后续条目失败时，已替换的条目也要回滚；
 * - tar 里的 staging 同名顶层条目不参与替换；
 * - 单文件超过 8 GiB 在写盘前拒绝。
 */
class TarExtractorTest {

    @Test
    fun `extractReplacing replaces top-level entries and keeps unrelated content`() {
        val root = Files.createTempDirectory("shizako-tar-replace-").toFile()
        try {
            val app = File(root, "app")
            assertTrue(app.mkdirs())
            File(app, "old.txt").writeText("old")
            File(root, "single.txt").writeText("old-single")
            File(root, "keep.txt").writeText("keep")
            val unrelated = File(root, "unrelated")
            assertTrue(unrelated.mkdirs())
            File(unrelated, "keep.txt").writeText("keep-too")

            val archive = tarGz(
                TarEntry.dir("app"),
                TarEntry.file("app/new.txt", "new"),
                TarEntry.file("single.txt", "new-single"),
                TarEntry.dir("fresh"),
                TarEntry.file("fresh/hello.txt", "hello"),
            )

            val extracted = TarExtractor.extractReplacing(root, ByteArrayInputStream(archive), noProgress)

            assertEquals(5, extracted)
            assertFalse(File(app, "old.txt").exists())
            assertEquals("new", File(app, "new.txt").readText())
            assertEquals("new-single", File(root, "single.txt").readText())
            assertEquals("keep", File(root, "keep.txt").readText())
            assertEquals("keep-too", File(unrelated, "keep.txt").readText())
            assertEquals("hello", File(root, "fresh/hello.txt").readText())
            assertNoStagingLeft(root)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `extractReplacing keeps old target when it cannot be moved aside`() {
        val root = Files.createTempDirectory("shizako-tar-move-fail-").toFile()
        try {
            val victim = File(root, "victim")
            assertTrue(victim.mkdirs())
            val oldFile = File(victim, "old.txt")
            oldFile.writeText("old")
            val archive = tarGz(
                TarEntry.dir("victim"),
                TarEntry.file("victim/new.txt", "new"),
            )

            FileInputStream(oldFile).use {
                if (!renameBlockedByOpenHandle(root, victim)) {
                    assumeTrue("open file handle does not block directory rename on this platform", false)
                }
                val error = assertThrows(IOException::class.java) {
                    TarExtractor.extractReplacing(root, ByteArrayInputStream(archive), noProgress)
                }
                assertTrue(error.message!!.contains("cannot move existing victim aside"))
            }

            assertEquals("old", oldFile.readText())
            assertFalse(File(victim, "new.txt").exists())
            assertNoStagingLeft(root)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `extractReplacing rolls back earlier entries when a later entry fails`() {
        val root = Files.createTempDirectory("shizako-tar-rollback-").toFile()
        try {
            val first = File(root, "first")
            assertTrue(first.mkdirs())
            File(first, "old.txt").writeText("old-first")
            val second = File(root, "second")
            assertTrue(second.mkdirs())
            val locked = File(second, "old.txt")
            locked.writeText("old-second")
            val archive = tarGz(
                TarEntry.dir("first"),
                TarEntry.file("first/new.txt", "new-first"),
                TarEntry.dir("second"),
                TarEntry.file("second/new.txt", "new-second"),
            )

            FileInputStream(locked).use {
                if (!renameBlockedByOpenHandle(root, second)) {
                    assumeTrue("open file handle does not block directory rename on this platform", false)
                }
                assertThrows(IOException::class.java) {
                    TarExtractor.extractReplacing(root, ByteArrayInputStream(archive), noProgress)
                }
            }

            // 无论 staging 的遍历顺序如何，失败后两个旧目录都必须原样保留。
            assertEquals("old-first", File(first, "old.txt").readText())
            assertFalse(File(first, "new.txt").exists())
            assertEquals("old-second", File(second, "old.txt").readText())
            assertFalse(File(second, "new.txt").exists())
            assertNoStagingLeft(root)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `extractReplacing never moves staging-like top-level entries into destination`() {
        val root = Files.createTempDirectory("shizako-tar-staging-").toFile()
        try {
            val app = File(root, "app")
            assertTrue(app.mkdirs())
            File(app, "old.txt").writeText("old")
            File(root, "keep.txt").writeText("keep")

            val archive = tarGz(
                TarEntry.dir("app"),
                TarEntry.file("app/new.txt", "new"),
                TarEntry.file(".shizako-restore-evil/pwn.txt", "evil"),
                TarEntry.file("keep.txt", "replaced"),
            )

            TarExtractor.extractReplacing(root, ByteArrayInputStream(archive), noProgress)

            assertFalse(File(root, ".shizako-restore-evil").exists())
            assertFalse(File(app, "old.txt").exists())
            assertEquals("new", File(app, "new.txt").readText())
            assertEquals("replaced", File(root, "keep.txt").readText())
            assertNoStagingLeft(root)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `extractReplacing rejects a single file over 8 GiB before writing it`() {
        val root = Files.createTempDirectory("shizako-tar-size-").toFile()
        try {
            File(root, "keep.txt").writeText("keep")
            val archive = tarGz(
                TarEntry.file(
                    "too-large.bin",
                    "",
                    declaredSize = 8L * 1024L * 1024L * 1024L + 1L,
                ),
            )

            val error = assertThrows(IOException::class.java) {
                TarExtractor.extractReplacing(root, ByteArrayInputStream(archive), noProgress)
            }

            assertTrue(error.message!!.contains("tar entry too large"))
            assertEquals("keep", File(root, "keep.txt").readText())
            assertFalse(File(root, "too-large.bin").exists())
            assertNoStagingLeft(root)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `extractReplacing keeps destination intact when a tar entry tries to escape`() {
        val root = Files.createTempDirectory("shizako-tar-escape-").toFile()
        try {
            val victim = File(root, "victim")
            assertTrue(victim.mkdirs())
            File(victim, "old.txt").writeText("old")
            val archive = tarGz(
                TarEntry.dir("victim"),
                TarEntry.file("victim/../../escape.txt", "evil"),
            )

            assertThrows(IOException::class.java) {
                TarExtractor.extractReplacing(root, ByteArrayInputStream(archive), noProgress)
            }

            assertEquals("old", File(victim, "old.txt").readText())
            assertFalse(File(victim, "escape.txt").exists())
            assertFalse(File(root, "escape.txt").exists())
            assertNoStagingLeft(root)
        } finally {
            root.deleteRecursively()
        }
    }

    // ---------------- 测试辅助 ----------------

    /**
     * 探测当前平台在持有文件句柄时是否阻止目录 rename（Windows 默认阻止，Linux 不会）。
     * 探测成功后恢复原目录名，调用方持有的句柄仍指向原文件。
     */
    private fun renameBlockedByOpenHandle(root: File, dir: File): Boolean {
        val probe = File(root, dir.name + "-rename-probe")
        if (probe.exists()) {
            throw AssertionError("probe path already exists: " + probe.absolutePath)
        }
        if (!dir.renameTo(probe)) {
            return true
        }
        if (!probe.renameTo(dir)) {
            throw AssertionError("cannot restore probe directory: " + probe.absolutePath)
        }
        return false
    }

    private fun assertNoStagingLeft(root: File) {
        val leftovers = root.listFiles()
            ?.map { it.name }
            ?.filter { it.startsWith(".shizako-restore-") }
            ?: emptyList()
        assertTrue("staging leftover: $leftovers", leftovers.isEmpty())
    }

    private val noProgress = object : TarExtractor.Progress {
        override fun onEntry(name: String, size: Long) {
        }

        override fun isCancelled(): Boolean = false
    }

    private fun tarGz(vararg entries: TarEntry): ByteArray {
        val bytes = ByteArrayOutputStream()
        GZIPOutputStream(bytes).use { out ->
            for (entry in entries) {
                val header = ByteArray(512)
                putAscii(header, 0, 100, entry.name)
                putOctal(header, 100, 8, if (entry.type == '5') 0b111_101_101L else 0b110_100_100L)
                putOctal(header, 108, 8, 0)
                putOctal(header, 116, 8, 0)
                putOctal(header, 124, 12, entry.declaredSize)
                putOctal(header, 136, 12, 0)
                for (i in 148 until 156) {
                    header[i] = ' '.code.toByte()
                }
                header[156] = entry.type.code.toByte()
                putAscii(header, 257, 6, "ustar") // 262 保持 NUL，magic 为 "ustar\0"
                putAscii(header, 263, 2, "00")
                var checksum = 0
                for (b in header) {
                    checksum += b.toInt() and 0xFF
                }
                val checksumText = String.format(Locale.US, "%06o", checksum)
                    .toByteArray(StandardCharsets.US_ASCII)
                System.arraycopy(checksumText, 0, header, 148, checksumText.size)
                header[154] = 0
                header[155] = ' '.code.toByte()
                out.write(header)
                if (entry.data.isNotEmpty()) {
                    out.write(entry.data)
                    val padding = (512 - entry.data.size % 512) % 512
                    if (padding > 0) {
                        out.write(ByteArray(padding))
                    }
                }
            }
            out.write(ByteArray(1024))
        }
        return bytes.toByteArray()
    }

    private fun putAscii(buffer: ByteArray, offset: Int, length: Int, value: String) {
        val bytes = value.toByteArray(StandardCharsets.US_ASCII)
        require(bytes.size <= length) { "field too small for $value" }
        System.arraycopy(bytes, 0, buffer, offset, bytes.size)
    }

    private fun putOctal(buffer: ByteArray, offset: Int, length: Int, value: Long) {
        val text = java.lang.Long.toOctalString(value)
        require(text.length <= length) { "octal value too large: $value" }
        val bytes = text.toByteArray(StandardCharsets.US_ASCII)
        if (bytes.size == length) {
            // 测量上限用：12 位 size 字段写满 12 个八进制数字（标准格式不会这样写）。
            System.arraycopy(bytes, 0, buffer, offset, length)
            return
        }
        for (i in 0 until length - 1) {
            buffer[offset + i] = '0'.code.toByte()
        }
        System.arraycopy(bytes, 0, buffer, offset + length - 1 - bytes.size, bytes.size)
        buffer[offset + length - 1] = 0
    }

    private class TarEntry(
        val name: String,
        val type: Char,
        val data: ByteArray,
        val declaredSize: Long,
    ) {
        companion object {
            fun file(
                name: String,
                text: String,
                declaredSize: Long = text.toByteArray(StandardCharsets.UTF_8).size.toLong(),
            ): TarEntry {
                return TarEntry(name, '0', text.toByteArray(StandardCharsets.UTF_8), declaredSize)
            }

            fun dir(name: String): TarEntry {
                return TarEntry(name, '5', ByteArray(0), 0)
            }
        }
    }
}
