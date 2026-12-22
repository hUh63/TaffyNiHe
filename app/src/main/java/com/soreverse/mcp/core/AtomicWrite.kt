package com.soreverse.mcp.core

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * 原子写文件：先写**同目录**隐藏临时文件，再整体 rename 覆盖目标。
 *
 * 直接 `File.writeText` 会先 `open(TRUNC)` 把目标截断成 0 字节，然后才逐块写入：
 * 用户在编辑器里保存一个大文件、写到一半被系统杀进程 / 存储写满 / 电量掉 0，
 * 得到的就是「0 字节或半截」的文件 —— 原内容连同备份之外的部分一起没了。
 *
 * rename 在同一文件系统内是原子的，所以任何时刻目标文件要么是旧内容、要么是完整新内容。
 * 私有目录里的缓存/产物不必用它（写坏可重建），**用户文件与配置必须用**。
 */
object AtomicWrite {
    fun bytes(target: File, data: ByteArray): Boolean = runCatching {
        val dir = target.parentFile
        if (dir != null && !dir.exists()) dir.mkdirs()
        val tmp = File(dir, "." + target.name + ".tmp" + System.nanoTime())
        try {
            // 必须 sync：只 write 不落盘时，rename 成功但数据还在页缓存里，
            // 断电/内核崩溃后目标文件可能变成 0 字节（rename 的原子性只保证「目录项」）。
            java.io.FileOutputStream(tmp).use { out ->
                out.write(data)
                out.flush()
                runCatching { out.fd.sync() }
            }
            move(tmp, target)
        } finally {
            // 写失败（存储满/权限）或 move 失败时 tmp 会留在目标目录里：每次失败都攒一个
            // 「.<name>.tmp<n>」垃圾文件（备份 1GB 的 SO 时就是 1GB 垃圾）。move 成功时
            // tmp 已被改名，exists() 为 false，不会误删。
            if (tmp.exists()) runCatching { tmp.delete() }
        }
    }.getOrDefault(false)

    fun text(target: File, text: String): Boolean =
        bytes(target, text.toByteArray(Charsets.UTF_8))

    /**
     * 流式复制 [src] → [target]（先写同目录临时文件 + fsync 再原子改名），不整块进内存。
     * 用于「备份」这类大文件（被覆盖的原件要保一份时，不能直接 target.outputStream 截断写）。
     */
    fun copyFrom(target: File, src: File): Boolean = runCatching {
        val dir = target.parentFile
        if (dir != null && !dir.exists()) dir.mkdirs()
        val tmp = File(dir, "." + target.name + ".tmp" + System.nanoTime())
        try {
            src.inputStream().use { input ->
                java.io.FileOutputStream(tmp).use { out ->
                    input.copyTo(out, 64 * 1024)
                    out.flush()
                    runCatching { out.fd.sync() }
                }
            }
            move(tmp, target)
        } finally {
            if (tmp.exists()) runCatching { tmp.delete() }
        }
    }.getOrDefault(false)

    private fun move(tmp: File, target: File): Boolean {
        // 首选「原子替换」
        val atomic = runCatching {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
            true
        }.getOrDefault(false)
        if (atomic) return true
        // 某些文件系统（FUSE / exFAT / 部分 SD 卡）不支持 ATOMIC_MOVE
        val replaced = runCatching {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        }.getOrDefault(false)
        if (replaced) return true
        // 最后兜底：renameTo，再不行就直接覆盖（并删临时文件）
        if (runCatching { tmp.renameTo(target) }.getOrDefault(false)) return true
        val ok = runCatching {
            // 流式复制：兜底路径原来 tmp.readBytes() 整块进内存，遇上 1 GB 的 SO 备份就是 OOM。
            tmp.inputStream().use { input ->
                target.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
            }
            true
        }.getOrDefault(false)
        runCatching { tmp.delete() }
        return ok
    }
}
