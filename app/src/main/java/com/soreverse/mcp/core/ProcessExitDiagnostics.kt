package com.soreverse.mcp.core

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 进程历史退出摘要记录（仅保留系统退出码、重要级与 PSS/RSS 内存水位，不读取原始异常或描述正文，
 * 参考 dsh-Go DiagnosticsEvidence 的内容无害诊断设计）。
 */
data class ProcessExitRecord(
    val timestampMs: Long,
    val reasonCode: Int,
    val reasonLabel: String,
    val status: Int,
    val importance: Int,
    val importanceLabel: String,
    val pssKb: Long,
    val rssKb: Long,
)

data class ProcessExitSnapshot(
    val supported: Boolean,
    val available: Boolean,
    val records: List<ProcessExitRecord>,
)

object ProcessExitDiagnostics {
    const val MAX_ENTRIES = 8

    // Android ApplicationExitInfo.REASON_* 标准常量值（便于纯 JVM 映射与单测，不绑定高版本 API 符号）
    const val REASON_UNKNOWN = 0
    const val REASON_EXIT_SELF = 1
    const val REASON_SIGNALED = 2
    const val REASON_LOW_MEMORY = 3
    const val REASON_CRASH = 4
    const val REASON_CRASH_NATIVE = 5
    const val REASON_ANR = 6
    const val REASON_INITIALIZATION_FAILURE = 7
    const val REASON_PERMISSION_CHANGE = 8
    const val REASON_EXCESSIVE_RESOURCE_USAGE = 9
    const val REASON_USER_REQUESTED = 10
    const val REASON_USER_STOPPED = 11
    const val REASON_DEPENDENCY_DIED = 12
    const val REASON_OTHER = 13
    const val REASON_FREEZER = 14

    fun isAbnormalExit(reasonCode: Int): Boolean = reasonCode in setOf(
        REASON_SIGNALED,
        REASON_LOW_MEMORY,
        REASON_CRASH,
        REASON_CRASH_NATIVE,
        REASON_ANR,
        REASON_INITIALIZATION_FAILURE,
        REASON_EXCESSIVE_RESOURCE_USAGE,
        REASON_FREEZER,
    )

    fun snapshot(context: Context, maxEntries: Int = MAX_ENTRIES): ProcessExitSnapshot {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return ProcessExitSnapshot(supported = false, available = false, records = emptyList())
        }
        val uid = context.applicationInfo.uid
        val rows = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return@runCatching emptyList()
            am.getHistoricalProcessExitReasons(context.packageName, 0, maxEntries.coerceIn(1, 32))
                .asSequence()
                .filter { it.packageUid == uid }
                .take(maxEntries)
                .map { info ->
                    ProcessExitRecord(
                        timestampMs = info.timestamp,
                        reasonCode = info.reason,
                        reasonLabel = reasonLabel(info.reason),
                        status = info.status,
                        importance = info.importance,
                        importanceLabel = importanceLabel(info.importance),
                        pssKb = info.pss.coerceAtLeast(0L),
                        rssKb = info.rss.coerceAtLeast(0L),
                    )
                }
                .sortedByDescending { it.timestampMs }
                .toList()
        }
        return ProcessExitSnapshot(
            supported = true,
            available = rows.isSuccess,
            records = rows.getOrDefault(emptyList()),
        )
    }

    fun reasonLabel(reasonCode: Int): String = when (reasonCode) {
        REASON_EXIT_SELF -> "进程主动退出"
        REASON_SIGNALED -> "系统信号终止"
        REASON_LOW_MEMORY -> "系统低内存强杀 (LMK)"
        REASON_CRASH -> "JVM 未捕获崩溃"
        REASON_CRASH_NATIVE -> "Native 层崩溃"
        REASON_ANR -> "主线程无响应 (ANR)"
        REASON_INITIALIZATION_FAILURE -> "启动初始化失败"
        REASON_PERMISSION_CHANGE -> "权限变更重启"
        REASON_EXCESSIVE_RESOURCE_USAGE -> "后台资源超限被杀"
        REASON_USER_REQUESTED -> "用户手动结束"
        REASON_USER_STOPPED -> "系统限制后台强停"
        REASON_DEPENDENCY_DIED -> "依赖进程退出"
        REASON_FREEZER -> "系统冻结态终止"
        REASON_OTHER -> "其他系统终止"
        else -> "未知原因 ($reasonCode)"
    }

    fun importanceLabel(importance: Int): String = when (importance) {
        RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "前台"
        RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "前台服务"
        RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "可见窗口"
        RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> "可感知"
        RunningAppProcessInfo.IMPORTANCE_SERVICE -> "后台服务"
        RunningAppProcessInfo.IMPORTANCE_CACHED -> "缓存后台"
        RunningAppProcessInfo.IMPORTANCE_GONE -> "已回收"
        else -> "未知 ($importance)"
    }

    fun formatSummary(snapshot: ProcessExitSnapshot): String {
        if (!snapshot.supported) return "当前系统版本低于 Android 11，不支持进程退出原因历史查询。"
        if (!snapshot.available) return "进程退出原因查询不可用。"
        if (snapshot.records.isEmpty()) return "暂无最近进程退出记录。"
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return buildString {
            appendLine("最近进程退出历史（共 ${snapshot.records.size} 条，仅保留系统退出码与内存水位）：")
            snapshot.records.forEachIndexed { index, r ->
                val pssMb = "%.1f".format(Locale.US, r.pssKb / 1024.0)
                val rssMb = "%.1f".format(Locale.US, r.rssKb / 1024.0)
                appendLine(
                    "${index + 1}. [${formatter.format(Date(r.timestampMs))}] ${r.reasonLabel} " +
                        "(code=${r.reasonCode}, status=${r.status}, importance=${r.importanceLabel}, " +
                        "PSS=${pssMb}MB, RSS=${rssMb}MB)",
                )
            }
        }.trimEnd()
    }
}
