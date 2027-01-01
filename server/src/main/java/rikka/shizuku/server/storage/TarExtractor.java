package rikka.shizuku.server.storage;

import android.os.StatFs;
import android.system.ErrnoException;
import android.system.Os;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * 把 gzip tar 流解压到目标目录（规格 F4 的 restoreTarDirectory）。
 *
 * 安全约束（规格 §四 硬性要求）比"能解开"更重要，这里逐条落实：
 * - 条目名必须是**相对路径**：拒绝绝对路径、`..` 段、控制字符、反斜杠；
 * - 落盘前 `getCanonicalPath()` 必须仍在目标目录内（fail closed）—— 防的是
 *   目标目录里本来就有符号链接把人引到别处；
 * - 只接受普通文件（'0'）和目录（'5'）：符号链接/硬链接/设备文件直接跳过，
 *   否则一次恢复就能在 /sdcard 里种下指向任意位置的链接；
 * - 条目数上限 + 写入前查剩余空间，避免畸形 tar 把设备写满；
 * - 还原 mtime（目录最后统一补，因为写子文件会改父目录 mtime）；权限 chmod 是 best-effort
 *   （/sdcard 的 FUSE 会拒绝 chmod，忽略即可）。
 *
 * 两种语义：
 * - {@link #extract}：解到目标目录，同名覆盖、其它保留（merge）；
 * - {@link #extractReplacing}：**先解到 staging，成功后再按顶层条目替换**——
 *   先把旧同名条目 rename 到 staging 内的回滚区，再把新条目 rename 过去；全部成功才清掉
 *   备份。这是管理器恢复的默认语义（规格 F4「覆盖」），失败时逆序回滚旧数据。
 */
public final class TarExtractor {

    private static final int BLOCK = 512;
    private static final int MAX_ENTRIES = 200_000;
    private static final long MAX_FILE_BYTES = 8L * 1024L * 1024L * 1024L;
    private static final long MIN_FREE_BYTES = 1024L * 1024L;
    private static final String STAGING_PREFIX = ".shizako-restore-";

    public interface Progress {
        void onEntry(String name, long size);

        boolean isCancelled();
    }

    private TarExtractor() {
    }

    /** 合并式解压：同名覆盖、其它保留。@return 解出的条目数（目录 + 文件）。 */
    public static int extract(File destRoot, InputStream raw, Progress progress) throws IOException {
        return extractInto(destRoot, raw, progress);
    }

    /**
     * 替换式解压（管理器恢复默认用它）：
     * 1. 解到 `destRoot` 下新建的 `.shizako-restore-<ts>-<id>` staging；解压失败只清 staging；
     * 2. 按 staging 的**顶层条目**（如 `<包名>/`）替换：先把目标里同名旧条目 rename 到
     *    staging 内的回滚区，再把新条目 rename 过去；
     * 3. 全部成功后才删 staging（含旧数据备份）；任一步失败则逆序回滚已替换条目，
     *    旧数据保持原样。若回滚本身失败，保留 staging 并在异常里给出路径，绝不静默丢旧数据。
     *
     * 这样既满足「覆盖」语义（旧文件不会残留），又不会在失败时把用户数据删一半。
     *
     * @return 解出的条目数
     */
    public static int extractReplacing(File destRoot, InputStream raw, Progress progress) throws IOException {
        if (!destRoot.exists() && !destRoot.mkdirs()) {
            throw new IOException("cannot create destination: " + destRoot.getAbsolutePath());
        }

        File staging = createStagingDirectory(destRoot);

        int entries;
        try {
            entries = extractInto(staging, raw, progress);
        } catch (IOException e) {
            deleteRecursively(staging);
            throw e;
        } catch (RuntimeException e) {
            deleteRecursively(staging);
            throw e;
        }

        File[] staged = staging.listFiles();
        if (staged == null) {
            deleteRecursively(staging);
            throw new IOException("cannot list staging directory");
        }

        List<Replacement> applied = new ArrayList<>();
        boolean cleanupStaging = false;
        try {
            File backupRoot = createRollbackDirectory(staging);
            for (File item : staged) {
                String name = item.getName();
                if (name.startsWith(STAGING_PREFIX)) {
                    continue; // 防御：嵌套 staging 不参与替换
                }
                File target = new File(destRoot, name);
                // 旧数据要先移走再移入新条目；但绝不能把受保护的用户存储根/Android 容器
                // 当作 target 移走或删除（即使绕过 StorageProxyImpl 的入口守卫直接调用）。
                if (StoragePaths.isDeleteForbidden(target.getCanonicalPath())) {
                    throw new SecurityException("safePath rejected: refusing to replace protected container");
                }
                Replacement replacement = new Replacement(target);
                if (target.exists()) {
                    // 备份名用短序号，避免原文件名接近 255 字节上限时 backup rename 失败。
                    replacement.backup = new File(backupRoot, Integer.toString(applied.size()));
                    if (!target.renameTo(replacement.backup)) {
                        throw new IOException("cannot move existing " + name + " aside");
                    }
                }
                applied.add(replacement);
                if (!item.renameTo(target)) {
                    throw new IOException("cannot move " + name + " into place");
                }
                replacement.placed = true;
            }
            cleanupStaging = true;
        } catch (IOException | RuntimeException e) {
            cleanupStaging = rollback(applied);
            if (!cleanupStaging) {
                throw new IOException(
                        "restore failed and rollback incomplete; old data kept in "
                                + staging.getAbsolutePath(), e);
            }
            throw e;
        } finally {
            if (cleanupStaging) {
                deleteRecursively(staging);
            }
        }
        return entries;
    }

    /**
     * 创建本次恢复独占的 staging 目录。只接受 mkdir() 新建成功的目录，绝不复用
     * 之前崩溃遗留或并发恢复的同名 staging（避免旧内容或旧符号链接混进本次恢复）。
     */
    private static File createStagingDirectory(File destRoot) throws IOException {
        String base = STAGING_PREFIX
                + System.currentTimeMillis() + "-"
                + Integer.toHexString(System.identityHashCode(Thread.currentThread()));
        for (int attempt = 0; attempt < 100; attempt++) {
            File candidate = new File(destRoot, attempt == 0 ? base : base + "-" + attempt);
            if (candidate.mkdir()) {
                return candidate;
            }
            if (!candidate.exists()) {
                throw new IOException("cannot create staging directory in " + destRoot.getAbsolutePath());
            }
        }
        throw new IOException("cannot create unique staging directory in " + destRoot.getAbsolutePath());
    }

    /** 回滚备份放在 staging 内的独立目录，名字以 STAGING_PREFIX 开头，不参与顶层替换。 */
    private static File createRollbackDirectory(File staging) throws IOException {
        for (int attempt = 0; attempt < 100; attempt++) {
            File candidate = new File(staging,
                    STAGING_PREFIX + "old-" + System.nanoTime() + "-" + attempt);
            if (candidate.mkdir()) {
                return candidate;
            }
            if (!candidate.exists()) {
                break;
            }
        }
        throw new IOException("cannot create rollback directory in staging");
    }

    /**
     * 逆序回滚已处理条目：先移掉本次放进去的新条目，再把旧数据备份 rename 回原位。
     * 返回 false 表示有备份未能复位，调用方必须保留 staging 供恢复。
     */
    private static boolean rollback(List<Replacement> applied) {
        boolean complete = true;
        for (int i = applied.size() - 1; i >= 0; i--) {
            Replacement replacement = applied.get(i);
            if (replacement.placed && !deleteRecursively(replacement.target)) {
                complete = false;
                continue;
            }
            if (replacement.backup != null && !replacement.backup.renameTo(replacement.target)) {
                complete = false;
            }
        }
        return complete;
    }

    private static int extractInto(File destRoot, InputStream raw, Progress progress) throws IOException {
        if (!destRoot.exists() && !destRoot.mkdirs()) {
            throw new IOException("cannot create destination: " + destRoot.getAbsolutePath());
        }
        String rootCanonical = destRoot.getCanonicalPath();

        byte[] header = new byte[BLOCK];
        int entries = 0;
        int headerCount = 0;
        List<DirMeta> directories = new ArrayList<>();
        String pendingLongName = null;

        try (InputStream in = new BufferedInputStream(
                new GZIPInputStream(raw, 64 * 1024), 64 * 1024)) {

            while (true) {
                if (progress != null && progress.isCancelled()) {
                    throw new InterruptedIOException("restore cancelled");
                }

                int first = readFully(in, header, 0, BLOCK);
                if (first == 0) {
                    break; // 正常结束（有的实现不写结束块）
                }
                if (first < BLOCK) {
                    throw new IOException("truncated tar header");
                }
                if (isZeroBlock(header)) {
                    // 结束标志：通常后面还有一个零块（到 EOF 也算正常）
                    int second = readFully(in, header, 0, BLOCK);
                    if (second == 0 || isZeroBlock(header)) {
                        break;
                    }
                    continue;
                }

                long storedChecksum = parseOctal(header, 148, 8);
                long computed = checksum(header);
                if (storedChecksum != computed) {
                    throw new IOException("tar header checksum mismatch");
                }
                // 所有条目（含符号链接/设备等被跳过的类型以及扩展头）都要计入上限，
                // 否则大量 512 字节的跳过类型条目可以绕过 MAX_ENTRIES 拖死解析线程。
                if (++headerCount > MAX_ENTRIES) {
                    throw new IOException("too many tar entries");
                }

                long size = parseOctal(header, 124, 12);
                if (size < 0) {
                    throw new IOException("bad tar entry size");
                }
                if (size > MAX_FILE_BYTES) {
                    throw new IOException("tar entry too large");
                }
                long mtime = parseOctal(header, 136, 12);
                int mode = (int) (parseOctal(header, 100, 8) & 07777);
                String name = entryName(header);
                char type = (char) (header[156] & 0xFF);
                int padding = (int) ((BLOCK - (size % BLOCK)) % BLOCK);

                // GNU/pax 扩展头是「下一条目的元数据」而不是文件，必须先于普通条目处理：
                // 'L'（GNU longname）内容就是完整路径；'x'（pax）里只取 path= 记录；
                // 'K'（长链接目标）和 'g'（全局 pax）不需要，跳过内容。
                // 以前这些都被当未知类型跳过，长路径条目只能落在被截断的 100 字节名字上，
                // 恢复后文件缺失或写到错误路径。
                if (type == 'L') {
                    pendingLongName = readLongName(in, size);
                    skipFully(in, padding);
                    continue;
                }
                if (type == 'x') {
                    String paxPath = readPaxPath(in, size);
                    if (paxPath != null) {
                        pendingLongName = paxPath;
                    }
                    skipFully(in, padding);
                    continue;
                }
                if (type == 'K' || type == 'g') {
                    skipFully(in, size + padding);
                    continue;
                }

                String effectiveName = pendingLongName != null ? pendingLongName : name;
                pendingLongName = null;
                String safeName = sanitize(effectiveName);
                File target = resolveInside(rootCanonical, safeName);

                if (type == '5') {
                    mkdirs(target);
                    skipFully(in, size);
                    directories.add(new DirMeta(target, mtime, mode));
                    entries++;
                } else if (type == '0' || type == 0) {
                    ensureFreeSpace(destRoot, size);
                    writeFile(in, target, size);
                    touch(target, mtime);
                    chmodQuietly(target, mode);
                    entries++;
                } else {
                    // '1' 硬链接 / '2' 符号链接 / '3' '4' 设备 / 其它：跳过内容，也不计入条目数
                    skipFully(in, size);
                }

                skipFully(in, padding);

                if (entries > MAX_ENTRIES) {
                    throw new IOException("too many tar entries");
                }
                if (progress != null && (type == '5' || type == '0' || type == 0)) {
                    progress.onEntry(safeName, size);
                }
            }
        }

        // 目录的 mtime 必须最后补：写子文件会把父目录 mtime 改掉；倒序保证子目录先定稿
        for (int i = directories.size() - 1; i >= 0; i--) {
            DirMeta meta = directories.get(i);
            touch(meta.dir, meta.mtime);
            chmodQuietly(meta.dir, meta.mode);
        }
        return entries;
    }

    // ---------------- 条目处理 ----------------

    private static void writeFile(InputStream in, File target, long size) throws IOException {
        File parent = target.getParentFile();
        if (parent != null) {
            mkdirs(parent);
        }
        try (FileOutputStream out = new FileOutputStream(target, false)) {
            byte[] buffer = new byte[64 * 1024];
            long remaining = size;
            while (remaining > 0) {
                int want = (int) Math.min(buffer.length, remaining);
                int n = in.read(buffer, 0, want);
                if (n <= 0) {
                    throw new IOException("truncated tar entry: " + target.getName());
                }
                out.write(buffer, 0, n);
                remaining -= n;
            }
        }
    }

    private static void mkdirs(File dir) throws IOException {
        if (dir.isDirectory()) {
            return;
        }
        if (!dir.mkdirs() && !dir.isDirectory()) {
            throw new IOException("cannot create directory: " + dir.getAbsolutePath());
        }
    }

    private static void ensureFreeSpace(File destRoot, long size) throws IOException {
        try {
            StatFs stat = new StatFs(destRoot.getAbsolutePath());
            long available = stat.getAvailableBytes();
            if (available < size + MIN_FREE_BYTES) {
                throw new IOException("no space left on device");
            }
        } catch (IOException e) {
            throw e;
        } catch (Throwable ignored) {
            // 拿不到 statfs 就不要因为探测失败而拒绝恢复
        }
    }

    /** 条目名 -> 相对路径，违规抛 IOException。 */
    private static String sanitize(String rawName) throws IOException {
        if (rawName == null || rawName.isEmpty()) {
            throw new IOException("empty tar entry name");
        }
        String name = rawName;
        while (name.startsWith("./")) {
            name = name.substring(2);
        }
        if (name.isEmpty() || "/".equals(name)) {
            throw new IOException("invalid tar entry name");
        }
        if (name.startsWith("/")) {
            throw new IOException("absolute path in tar: " + name);
        }
        for (String segment : name.split("/")) {
            if ("..".equals(segment)) {
                throw new IOException("path traversal in tar: " + name);
            }
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 0x20 || c == 0x7F || c == '\\') {
                throw new IOException("illegal character in tar entry name");
            }
        }
        return name;
    }

    private static File resolveInside(String rootCanonical, String name) throws IOException {
        File target = new File(rootCanonical, name);
        String canonical = target.getCanonicalPath();
        if (canonical.equals(rootCanonical) || canonical.startsWith(rootCanonical + File.separator)) {
            return new File(canonical);
        }
        throw new IOException("tar entry escapes destination: " + name);
    }

    private static void touch(File target, long mtimeSeconds) {
        if (mtimeSeconds <= 0) {
            return;
        }
        try {
            target.setLastModified(mtimeSeconds * 1000L);
        } catch (Throwable ignored) {
            // FUSE/只读挂载上可能失败：时间戳只是附加信息
        }
    }

    static boolean deleteRecursively(File target) {
        if (target == null || !target.exists()) {
            return true;
        }
        // 符号链接只删链接本身，不跟随进目标目录
        try {
            android.system.StructStat st = Os.lstat(target.getAbsolutePath());
            if ((st.st_mode & android.system.OsConstants.S_IFMT) == android.system.OsConstants.S_IFLNK) {
                return target.delete();
            }
        } catch (Throwable ignored) {
        }
        if (target.isDirectory()) {
            File[] children = target.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        return target.delete();
    }

    private static final long MAX_EXT_HEADER_BYTES = 64L * 1024L;

    /** GNU longname（'L'）内容：完整路径 + NUL，按 NUL 截断后解码。 */
    private static String readLongName(InputStream in, long size) throws IOException {
        if (size <= 0 || size > MAX_EXT_HEADER_BYTES) {
            throw new IOException("bad tar long name length: " + size);
        }
        byte[] bytes = new byte[(int) size];
        if (readFully(in, bytes, 0, bytes.length) != bytes.length) {
            throw new IOException("truncated tar long name");
        }
        int end = 0;
        while (end < bytes.length && bytes[end] != 0) {
            end++;
        }
        return new String(bytes, 0, end, StandardCharsets.UTF_8);
    }

    /**
     * pax 扩展头（'x'）：记录格式为 "&lt;len&gt; &lt;key&gt;=&lt;value&gt;\n"，只关心 path=。
     * 解析失败或内容过大都返回 null（不影响后面条目的正常解析）。
     */
    private static String readPaxPath(InputStream in, long size) throws IOException {
        if (size <= 0 || size > MAX_EXT_HEADER_BYTES) {
            if (size > 0) {
                skipFully(in, size);
            }
            return null;
        }
        byte[] bytes = new byte[(int) size];
        if (readFully(in, bytes, 0, bytes.length) != bytes.length) {
            throw new IOException("truncated tar pax header");
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        String path = null;
        int i = 0;
        while (i < text.length()) {
            int space = text.indexOf(' ', i);
            if (space < 0) {
                break;
            }
            int len;
            try {
                len = Integer.parseInt(text.substring(i, space));
            } catch (NumberFormatException e) {
                break;
            }
            if (len <= 0 || i + len > text.length()) {
                break;
            }
            String record = text.substring(space + 1, i + len);
            if (record.endsWith("\n")) {
                record = record.substring(0, record.length() - 1);
            }
            int eq = record.indexOf('=');
            if (eq > 0 && "path".equals(record.substring(0, eq))) {
                path = record.substring(eq + 1);
            }
            i += len;
        }
        return path;
    }

    // ---------------- tar 头解析 ----------------

    private static String entryName(byte[] header) {
        String name = readString(header, 0, 100);
        String prefix = readString(header, 345, 155);
        if (prefix.isEmpty() || isOldGnuHeader(header)) {
            return name;
        }
        return prefix + "/" + name;
    }

    /** 老 GNU 格式把 prefix 字段当别的东西用，只有 magic 是 ustar 才认 prefix。 */
    private static boolean isOldGnuHeader(byte[] header) {
        return !"ustar".equals(readString(header, 257, 5));
    }

    private static String readString(byte[] buffer, int offset, int length) {
        int end = offset;
        while (end < offset + length && buffer[end] != 0) {
            end++;
        }
        return new String(buffer, offset, end - offset, StandardCharsets.UTF_8);
    }

    private static long parseOctal(byte[] buffer, int offset, int length) throws IOException {
        long value = 0;
        int i = offset;
        int end = offset + length;
        // 跳过前导空格 / NUL
        while (i < end && (buffer[i] == 0 || buffer[i] == ' ')) {
            i++;
        }
        if (i < end && (buffer[i] & 0x80) != 0) {
            // GNU base-256：不常见，直接拒绝（我们自己写的和 toybox 都不用它）
            throw new IOException("unsupported tar number encoding");
        }
        boolean any = false;
        while (i < end) {
            byte b = buffer[i];
            if (b == 0 || b == ' ') {
                break;
            }
            if (b < '0' || b > '7') {
                throw new IOException("bad tar number field");
            }
            value = (value << 3) + (b - '0');
            any = true;
            i++;
        }
        return any ? value : 0;
    }

    private static long checksum(byte[] header) {
        long sum = 0;
        for (int i = 0; i < BLOCK; i++) {
            sum += (i >= 148 && i < 156) ? ' ' : (header[i] & 0xFF);
        }
        return sum;
    }

    private static boolean isZeroBlock(byte[] block) {
        for (byte b : block) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }

    private static int readFully(InputStream in, byte[] buffer, int offset, int length) throws IOException {
        int total = 0;
        while (total < length) {
            int n = in.read(buffer, offset + total, length - total);
            if (n < 0) {
                break;
            }
            total += n;
        }
        return total;
    }

    private static void skipFully(InputStream in, long length) throws IOException {
        long remaining = length;
        byte[] buffer = new byte[8 * 1024];
        while (remaining > 0) {
            int n = in.read(buffer, 0, (int) Math.min(buffer.length, remaining));
            if (n < 0) {
                throw new IOException("truncated tar stream");
            }
            remaining -= n;
        }
    }

    /** 仅供调试：把文件权限改成 header 里的 mode（失败忽略）。 */
    static void chmodQuietly(File target, int mode) {
        try {
            Os.chmod(target.getAbsolutePath(), mode);
        } catch (ErrnoException | RuntimeException ignored) {
        }
    }

    private static final class DirMeta {
        final File dir;
        final long mtime;
        final int mode;

        DirMeta(File dir, long mtime, int mode) {
            this.dir = dir;
            this.mtime = mtime;
            this.mode = mode;
        }
    }

    /** extractReplacing 中一个顶层条目的替换记录，用于失败时逆序回滚。 */
    private static final class Replacement {
        final File target;
        File backup;
        boolean placed;

        Replacement(File target) {
            this.target = target;
        }
    }
}
