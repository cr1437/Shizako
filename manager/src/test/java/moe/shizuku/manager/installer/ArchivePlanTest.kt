package moe.shizuku.manager.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * XAPK / APKS 的归档解析（规格 F6/F7）。
 *
 * 这里不碰 `ZipFile`：解析只吃「ZIP 里有哪些条目」+「manifest.json / toc.pb 的内容」，
 * 所以可以对着构造出来的数据把「base 判定、split 顺序、签名一致性之外的校验、旧格式回退」
 * 全部测到。真实解压/签名/提权安装需要设备，见更新日志里的实测记录。
 */
class ArchivePlanTest {

    private val entriesWithSplits = listOf(
        "manifest.json",
        "base.apk",
        "config.arm64_v8a.apk",
        "config.armeabi_v7a.apk",
        "icon.png",
        "Android/obb/com.foo/main.1.com.foo.obb",
    )

    private val xapkManifest = """
        {
          "xapk_version": 2,
          "package_name": "com.foo",
          "name": "Foo",
          "version_code": "120",
          "version_name": "1.2.0",
          "split_apks": [
            {"file": "base.apk", "id": "base"},
            {"file": "config.arm64_v8a.apk", "id": "config.arm64_v8a"},
            {"file": "config.armeabi_v7a.apk", "id": "config.armeabi_v7a"}
          ],
          "obb": [
            {"file": "Android/obb/com.foo/main.1.com.foo.obb"}
          ]
        }
    """.trimIndent()

    @Test
    fun `plain apk plan is a single base split`() {
        val plan = ArchivePlanner.planPlainApk()
        assertEquals(PlanSource.PLAIN_APK, plan.source)
        assertEquals(1, plan.splits.size)
        assertEquals("base.apk", plan.splits[0].sessionName)
        assertTrue(plan.splits[0].isBase)
    }

    @Test
    fun `xapk manifest yields base first and obb list`() {
        val plan = ArchivePlanner.planXapk(entriesWithSplits, xapkManifest)
        assertEquals(PlanSource.XAPK_MANIFEST, plan.source)
        assertEquals("com.foo", plan.packageName)
        assertEquals("1.2.0", plan.versionName)
        assertEquals(120L, plan.versionCode)
        assertEquals(3, plan.splits.size)
        assertEquals("base.apk", plan.splits[0].sessionName)
        assertEquals("base.apk", plan.base.entryPath)
        assertEquals(1, plan.obbs.size)
        assertEquals("main.1.com.foo.obb", plan.obbs[0].fileName)
    }

    @Test
    fun `xapk manifest pointing at a missing entry is rejected`() {
        val manifest = """{"package_name":"com.foo","split_apks":[{"file":"base.apk","id":"base"},{"file":"config.x86.apk","id":"config.x86"}]}"""
        try {
            ArchivePlanner.planXapk(entriesWithSplits, manifest)
            fail("expected ArchiveException")
        } catch (e: ArchiveException) {
            assertEquals(ArchiveError.MISSING_SPLIT_ENTRY, e.code)
        }
    }

    @Test
    fun `xapk without split list falls back to zip scan but keeps package info`() {
        val manifest = """{"package_name":"com.foo","version_name":"9.9","version_code":990}"""
        val plan = ArchivePlanner.planXapk(entriesWithSplits, manifest)
        assertEquals(PlanSource.XAPK_ZIP_SCAN, plan.source)
        assertEquals("com.foo", plan.packageName)
        assertEquals("9.9", plan.versionName)
        assertEquals(3, plan.splits.size)
        assertEquals("base.apk", plan.base.sessionName)
    }

    @Test
    fun `broken manifest falls back to zip scan instead of failing`() {
        val plan = ArchivePlanner.planXapk(entriesWithSplits, "{not json")
        assertEquals(PlanSource.XAPK_ZIP_SCAN, plan.source)
        assertEquals(3, plan.splits.size)
    }

    @Test
    fun `xapk with obb only in zip entries still lists it`() {
        val manifest = """{"package_name":"com.foo","split_apks":[{"file":"base.apk","id":"base"}]}"""
        val plan = ArchivePlanner.planXapk(entriesWithSplits, manifest)
        assertEquals(1, plan.splits.size)
        assertEquals(1, plan.obbs.size)
    }

    @Test
    fun `xapk drops unsafe obb names from manifest and zip scan`() {
        val legalMain = "Android/obb/com.foo/main.1.com.foo.obb"
        val legalPatch = "Android/obb/com.foo/patch.120.com.foo.obb"
        val unsafe = listOf(
            "Android/obb/com.foo/main';id;#.obb",
            "Android/obb/com.foo/a..b.obb",
            "Android/obb/com.foo/.hidden.obb",
            "Android/obb/com.foo/ main.2.com.foo.obb",
            "Android/obb/com.foo/\$(id).obb",
        )
        val zipOnlyUnsafe = listOf(
            "Android/obb/com.foo/..\\evil.obb",
            "Android/obb/com.foo/main\\';id;#.obb",
        )
        val entries = listOf("manifest.json", "base.apk", legalMain, legalPatch) + unsafe + zipOnlyUnsafe
        val obbJson = (listOf(legalMain) + unsafe).joinToString(",") { """{"file": "$it"}""" }
        val manifest = """
            {
              "package_name": "com.foo",
              "split_apks": [{"file": "base.apk", "id": "base"}],
              "obb": [$obbJson]
            }
        """.trimIndent()

        val plan = ArchivePlanner.planXapk(entries, manifest)

        assertEquals(listOf(legalMain, legalPatch), plan.obbs.map { it.entryPath })
        assertEquals(listOf("main.1.com.foo.obb", "patch.120.com.foo.obb"), plan.obbs.map { it.fileName })
    }

    @Test
    fun `windows separated obb entry keeps its safe basename`() {
        val entry = "Android\\obb\\com.foo\\main.2.com.foo.obb"
        val manifest = """{"package_name":"com.foo","split_apks":[{"file":"base.apk","id":"base"}]}"""
        val plan = ArchivePlanner.planXapk(listOf("manifest.json", "base.apk", entry), manifest)
        assertEquals(1, plan.obbs.size)
        assertEquals(entry, plan.obbs[0].entryPath)
        assertEquals("main.2.com.foo.obb", plan.obbs[0].fileName)
    }

    @Test
    fun `planner and installer agree on obb file name policy`() {
        val names = listOf(
            "main.1.com.foo.obb",
            "patch.120.com.foo.obb",
            "Main.1.Com.Foo.OBB",
            "com.foo-1_main.obb",
            "a..b.obb",
            ".hidden.obb",
            "..obb",
            "main';id;#.obb",
            "\$(id).obb",
            " main.1.com.foo.obb",
            "main.1.com.foo.obb .obb",
            "main.1.com.foo.obb;id.obb",
            "main.1.com.foo.obb\\';id.obb",
        )
        names.forEach { name ->
            val plan = ArchivePlanner.planZipScan(
                listOf("base.apk", "Android/obb/com.foo/$name"),
                PlanSource.XAPK_ZIP_SCAN,
            )
            val planned = plan.obbs.any { it.fileName == name }
            assertEquals(
                "planner/installer disagree on '$name'",
                SessionInstaller.isSafeObbFileName(name),
                planned,
            )
        }
    }

    @Test
    fun `installer whitelist accepts only safe package names`() {
        assertTrue(SessionInstaller.isSafePackageName("com.foo"))
        assertTrue(SessionInstaller.isSafePackageName("com.foo.bar_1"))
        assertTrue(SessionInstaller.isSafePackageName("Com.Foo2"))
        assertFalse(SessionInstaller.isSafePackageName("foo"))
        assertFalse(SessionInstaller.isSafePackageName("com..foo"))
        assertFalse(SessionInstaller.isSafePackageName("com.foo-1"))
        assertFalse(SessionInstaller.isSafePackageName("com.foo'; id; #"))
        assertFalse(SessionInstaller.isSafePackageName("com.foo "))
        assertFalse(SessionInstaller.isSafePackageName(" com.foo"))
        assertFalse(SessionInstaller.isSafePackageName("com.foo/../bar"))
        assertFalse(SessionInstaller.isSafePackageName(""))
        assertFalse(SessionInstaller.isSafePackageName("1com.foo"))
    }

    @Test
    fun `installer whitelist accepts only safe obb names`() {
        assertTrue(SessionInstaller.isSafeObbFileName("main.1.com.foo.obb"))
        assertTrue(SessionInstaller.isSafeObbFileName("patch.120.com.foo.obb"))
        assertTrue(SessionInstaller.isSafeObbFileName("Main_1-foo.OBB"))
        assertFalse(SessionInstaller.isSafeObbFileName("a..b.obb"))
        assertFalse(SessionInstaller.isSafeObbFileName(".hidden.obb"))
        assertFalse(SessionInstaller.isSafeObbFileName("main';id;#.obb"))
        assertFalse(SessionInstaller.isSafeObbFileName("main.1.com.foo.obb "))
        assertFalse(SessionInstaller.isSafeObbFileName(" main.1.com.foo.obb"))
        assertFalse(SessionInstaller.isSafeObbFileName("dir/main.1.com.foo.obb"))
        assertFalse(SessionInstaller.isSafeObbFileName("main.1.com.foo.obb\\"))
        assertFalse(SessionInstaller.isSafeObbFileName("main.1.com.foo.ob"))
        assertFalse(SessionInstaller.isSafeObbFileName("main.1.com.foo.obb\n"))
    }

    @Test
    fun `shell quote keeps one argument and escapes embedded quotes`() {
        assertEquals("'main.1.com.foo.obb'", SessionInstaller.shellQuote("main.1.com.foo.obb"))
        assertEquals("'a'\\''b'", SessionInstaller.shellQuote("a'b"))
        assertEquals("''\\''; id; #'", SessionInstaller.shellQuote("'; id; #"))
        assertEquals(
            "'/sdcard/Android/obb/com.foo/main.1.com.foo.obb'",
            SessionInstaller.shellQuote("/sdcard/Android/obb/com.foo/main.1.com.foo.obb"),
        )
        assertEquals("'a b'", SessionInstaller.shellQuote("a b"))
        assertEquals("'a\\b'", SessionInstaller.shellQuote("a\\b"))
        assertEquals("''", SessionInstaller.shellQuote(""))
    }

    @Test
    fun `installObbs rejects unsafe package name before shell runs`() {
        val prepared = preparedObb("main.1.com.foo.obb")
        assertEquals("invalid package name", SessionInstaller.installObbs(prepared, "com.foo';id;#"))
        assertEquals("invalid package name", SessionInstaller.installObbs(prepared, "com.foo "))
        assertEquals("invalid package name", SessionInstaller.installObbs(prepared, ""))
    }

    @Test
    fun `installObbs rejects unsafe obb name before shell runs`() {
        assertEquals(
            "main';id;#.obb: invalid obb name",
            SessionInstaller.installObbs(preparedObb("main.1.com.foo.obb", "main';id;#.obb"), "com.foo"),
        )
        assertEquals(
            "a..b.obb: invalid obb name",
            SessionInstaller.installObbs(preparedObb("a..b.obb"), "com.foo"),
        )
        assertEquals(
            "main.1.com.foo.obb : invalid obb name",
            SessionInstaller.installObbs(preparedObb("main.1.com.foo.obb "), "com.foo"),
        )
        assertEquals(
            " main.1.com.foo.obb: invalid obb name",
            SessionInstaller.installObbs(preparedObb(" main.1.com.foo.obb"), "com.foo"),
        )
    }

    @Test
    fun `apks toc paths are used and base is detected`() {
        val toc = buildApksResult(
            variant(
                apkSet("splits/base-master.apk", "splits/base-arm64_v8a.apk"),
            ),
        )
        val entries = listOf("toc.pb", "splits/base-master.apk", "splits/base-arm64_v8a.apk")
        val plan = ArchivePlanner.planApks(entries, toc)
        assertEquals(PlanSource.TOC_PB, plan.source)
        assertEquals(2, plan.splits.size)
        assertEquals("base.apk", plan.splits[0].sessionName)
        assertEquals("splits/base-master.apk", plan.base.entryPath)
        assertEquals("base-arm64_v8a.apk", plan.splits[1].sessionName)
    }

    @Test
    fun `apks toc with unknown protobuf layout falls back to zip scan`() {
        // 完全不是 protobuf 的字节：结构化解析与应用场景回退（ASC II 扫描）都拿不到 .apk 路径
        val toc = byteArrayOf(0x01, 0x02, 0x03, 0x04)
        val entries = listOf("toc.pb", "splits/base-master.apk", "splits/base-arm64_v8a.apk")
        val plan = ArchivePlanner.planApks(entries, toc)
        assertEquals(PlanSource.APKS_ZIP_SCAN, plan.source)
        assertEquals(2, plan.splits.size)
    }

    @Test
    fun `ascii scan finds paths when structured walk fails`() {
        // 模拟字段号变了的 toc.pb：结构解析走不出来，但路径字符串是明文
        val raw = "splits/base-master.apk".toByteArray(Charsets.UTF_8)
        val toc = byteArrayOf(0x0A, raw.size.toByte(), 0x1A.toByte()) + raw + byteArrayOf(0x00)
        val paths = TocPb.parsePaths(toc)
        assertTrue(paths.any { it == "splits/base-master.apk" })
    }

    @Test
    fun `toc pb length beyond remaining bytes is ignored without overflow`() {
        // 字段 2 的 length varint 取 Long.MAX_VALUE：afterLen + len 会溢出成负数，沿用旧判断会越界 copyOfRange。
        val bytes = byteArrayOf(0x12) + varint(Long.MAX_VALUE) + "x.apk".toByteArray(Charsets.UTF_8)
        val out = linkedSetOf<String>()
        TocPb.walk(bytes, 0, out)
        assertTrue(out.isEmpty())
    }

    @Test
    fun `zip scan without base apk falls back to first entry`() {
        val entries = listOf("x.apk", "config.arm64_v8a.apk")
        val plan = ArchivePlanner.planZipScan(entries, PlanSource.XAPK_ZIP_SCAN)
        assertEquals(2, plan.splits.size)
        assertNotNull(plan.base)
        assertEquals("base.apk", plan.base.sessionName)
    }

    @Test
    fun `archive without any apk is rejected`() {
        try {
            ArchivePlanner.planZipScan(listOf("manifest.json", "readme.txt"), PlanSource.XAPK_ZIP_SCAN)
            fail("expected ArchiveException")
        } catch (e: ArchiveException) {
            assertEquals(ArchiveError.NO_APK, e.code)
        }
    }

    @Test
    fun `split session names are unique`() {
        val entries = listOf("base.apk", "splits/base.apk")
        val plan = ArchivePlanner.planApks(entries, buildApksResult(variant(apkSet("base.apk", "splits/base.apk"))))
        assertEquals(2, plan.splits.size)
        assertEquals(plan.splits.size, plan.splits.map { it.sessionName }.toSet().size)
    }

    // ---------------- 构造 protobuf（bundletool 的 BuildApksResult 结构） ----------------

    private fun varint(value: Long): ByteArray {
        var v = value
        val out = ByteArrayOutputStream()
        while (v >= 0x80) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
        return out.toByteArray()
    }

    private fun lenField(field: Int, payload: ByteArray): ByteArray =
        varint((field.toLong() shl 3) or 2L) + varint(payload.size.toLong()) + payload

    private fun concat(parts: Array<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        parts.forEach { out.write(it) }
        return out.toByteArray()
    }

    private fun desc(path: String): ByteArray = lenField(1, path.toByteArray(Charsets.UTF_8))

    private fun apkSet(vararg paths: String): ByteArray =
        concat(paths.map { lenField(2, desc(it)) }.toTypedArray())

    private fun variant(vararg sets: ByteArray): ByteArray =
        concat(sets.map { lenField(2, it) }.toTypedArray())

    private fun buildApksResult(vararg variants: ByteArray): ByteArray =
        concat(variants.map { lenField(2, it) }.toTypedArray())

    private fun preparedObb(vararg names: String): PreparedPackage = PreparedPackage(
        workDir = File("unused"),
        format = PackageFormat.XAPK,
        packageName = "com.foo",
        versionName = "1.2.0",
        versionCode = 120L,
        splits = emptyList(),
        obbs = names.map { PreparedObb(it, File("unused/$it"), "Android/obb/com.foo/$it") },
        planSource = PlanSource.XAPK_MANIFEST,
    )
}
