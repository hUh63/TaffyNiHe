package com.soreverse.mcp

import com.soreverse.mcp.core.AppLog
import com.soreverse.mcp.core.CompromisedCaBlocklist
import com.soreverse.mcp.core.CrashReporter
import com.soreverse.mcp.core.IntegrityGuard
import com.soreverse.mcp.core.NetworkPolicyMonitor
import com.soreverse.mcp.core.PermissionManager
import com.soreverse.mcp.core.SettingsStore
import com.soreverse.mcp.core.TempFiles
import com.soreverse.mcp.core.ToolStats
import com.soreverse.mcp.nativecore.RizinNativeEngine
import top.wkbin.taixu.TaiXuApplication

class SoReverseApplication : TaiXuApplication() {
    /**
     * 系统内存紧张时丢掉「可重建」的分析缓存。
     *
     * 分析结果（共享 RzCore、命令缓存、整份 SO 的解析数据）在后台/锁屏时没有任何用处，
     * 却一直占着几十 MB —— 低端机上这就是被 LMK 杀掉的导火索。只在系统明确表示
     * 「进程已进后台且内存不够」（TRIM_MEMORY_BACKGROUND 及以上）时释放；前台操作中途不碰，
     * 否则会把正在用的分析结果丢掉、下一次点击要等它重建。MCP 前台服务在跑时不释放——
     * 它还在对外提供工具能力。
     */
    /** 上次 trim 回收时间：系统在后台会连着投 40/60/80 三档，30 秒内只做一次。 */
    private var lastTrimReclaimAt = 0L

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level < android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) return
        if (runCatching { com.soreverse.mcp.service.McpForegroundService.isRunning() }.getOrDefault(false)) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastTrimReclaimAt < 30_000L) return
        lastTrimReclaimAt = now
        val before = com.soreverse.mcp.core.MemoryPressure.heapUsedFraction()
        runCatching { com.soreverse.mcp.core.MemoryPressure.reclaimAll() }
        AppLog.i("内存紧张(trim=$level)：已释放可重建的分析缓存，堆占用 ${(before * 100).toInt()}%")
    }

    override fun onCreate() {
        // 启动分段计时：卡在哪一段可以直接从日志里读出来（这是「点哪都快」的度量基线）
        val bootAt = android.os.SystemClock.elapsedRealtime()
        // 太墟装配（Koin + Room + PRoot 运行时 + 前台服务 + 工作流调度）与塔菲逆向内核共用同一个
        // Application：先让太墟完成装配，再跑塔菲自己的初始化。
        // 太墟装配异常一律隔离——任一模块初始化失败都不能阻断塔菲的逆向工具链启动。
        runCatching { super.onCreate() }
            .onFailure { android.util.Log.e("SoReverseApplication", "Taixu bootstrap failed", it) }
        if (CrashReporter.isCrashProcess()) return
        val taixuDoneAt = android.os.SystemClock.elapsedRealtime()
        AppLog.init(this)
        // 系统网络封锁（省流量 / 后台链 / UID 防火墙）会让 MCP、AI、隧道「端口通但全超时」且不留痕迹：
        // 启动时打一行策略快照，之后只在封锁状态翻转时写日志。
        runCatching { NetworkPolicyMonitor.start(this) }
        // TLS 拉黑补充表：泄漏公告按天走，内置表只能随发版更新。应用私有目录下放一份
        // tls-blocklist-extra.json（格式见 CompromisedCaBlocklist.loadExtra）就能补，
        // 读失败只是退化成只有内置表，不影响任何连接。
        runCatching {
            val extra = CompromisedCaBlocklist.loadExtra(java.io.File(filesDir, "tls-blocklist-extra.json"))
            if (extra > 0) AppLog.i("TLS 补充黑名单已加载: $extra 个公钥")
        }
        CrashReporter.install(this)
        val settings = SettingsStore(this)
        ToolStats.setPersistEnabled(settings.toolStatsPersist)
        ToolStats.attachContext(this)
        RizinNativeEngine.configureGhidra(this)
        PermissionManager.init(this)
        // 虚拟屏「日志触发」后台线程：进程存活就监听（空闲时 5s 只查一次 watches.json 的 mtime，开销接近 0）。
        // 放在 Application 而不是虚拟屏页：用户不打开页面、重启 App 后监听同样生效。
        runCatching { com.soreverse.mcp.mcp.VirtualDisplayWatch.ensureStarted(this) }
        val integrity = IntegrityGuard.verify(this)
        val verifyDoneAt = android.os.SystemClock.elapsedRealtime()
        // v1.3.55: 深度校验（ZIP 结构 + classes.dex CRC32 + v2/v3 真实验签 + 全量内容摘要）
        // 很重，不能放在启动主线程上；交给后台线程低频执行（首次 10 秒后，之后 2-5 分钟一次）。
        runCatching { IntegrityGuard.scheduleDeepRecheck(this) }
        if (!integrity.trusted) AppLog.e("Integrity check failed: ${integrity.reason}; expected=${integrity.expected}; actual=${integrity.actual.joinToString()}")
        AppLog.i(
            "SOMCP initialized (toolStatsPersist=${settings.toolStatsPersist}; " +
                "boot=${verifyDoneAt - bootAt}ms taixu=${taixuDoneAt - bootAt}ms " +
                "verify=${verifyDoneAt - taixuDoneAt}ms)"
        )
        // cacheDir 清理：各页面「选文件 → 复制到 cache → 交给引擎」的副本名带时间戳/UUID，
        // 每选一次就多一份且从不删除，多 dex 包与 APK 里的 .so 很容易把 cache 堆到 GB 级。
        // 后台线程按前缀清理（每个前缀保留最新 1 份），不阻塞启动。
        runCatching {
            Thread {
                runCatching {
                    val (n, freed) = TempFiles.sweepCache(applicationContext)
                    if (n > 0) AppLog.i("cache 清理: $n 份临时副本, ${freed / 1048576} MB")
                }
            }.apply { isDaemon = true; name = "cache-sweep" }.start()
        }
        // 启动信息写入应用日志：无系统权限时 Logcat 查看器显示应用日志兜底，保证有内容可看
        runCatching {
            val ver = packageManager.getPackageInfo(packageName, 0)
            AppLog.i("版本: ${ver.versionName} (${ver.versionCode})")
        }
        // 权限状态与引擎预热都放后台：
        //  - isRootAvailable() 首次会 fork `su id`，Root 管理器弹授权框时最长等 8 秒超时；
        //  - 引擎构造会 dlopen LIEF / XAnSo / unidbg / Frida 四套 native（几百毫秒~两秒），
        //    提前到用户点「打开文件」之前完成，第一次操作就是即时的。
        runCatching {
            Thread {
                runCatching { Thread.sleep(1_200L) }
                runCatching {
                    AppLog.i(
                        "权限状态: Root=${if (PermissionManager.isRootAvailable()) "可用" else "不可用"} · " +
                            "Shizuku=${if (PermissionManager.isShizukuGranted()) "已授权" else "未授权"} · " +
                            "READ_LOGS=${if (PermissionManager.hasReadLogs(applicationContext)) "已授予" else "未授予"}"
                    )
                    AppLog.i("Logcat 查看器: 无特权时显示应用日志；全系统日志需 Root/Shizuku 或 adb 授权 READ_LOGS")
                }
                // 首屏稳定后再预热，避免和首帧抢 CPU
                runCatching { Thread.sleep(2_800L) }
                val warmAt = android.os.SystemClock.elapsedRealtime()
                runCatching { com.soreverse.mcp.core.EngineProvider.get(applicationContext) }
                    .onSuccess {
                        AppLog.i("引擎预热完成 ${android.os.SystemClock.elapsedRealtime() - warmAt}ms")
                    }
                    .onFailure { AppLog.w("引擎预热失败: ${it.message}") }
            }.apply {
                isDaemon = true
                name = "boot-warmup"
                priority = Thread.MIN_PRIORITY
            }.start()
        }
        // 引擎资源回收点：壳跑在它自己的 Activity（top.wkbin.taixu.MainActivity）里，
        // 塔菲 MainActivity 启动壳之后就已经 finish —— 旧实现把释放写在塔菲 MainActivity.onDestroy，
        // 壳模式下那条路径永远不会执行，SO 副本 / SQLite 句柄 / 模拟器与 Frida 会话会一直被持有到进程被杀。
        runCatching { registerActivityLifecycleCallbacks(EngineReleaseCallbacks()) }
            .onFailure { AppLog.w("注册引擎释放回调失败: ${it.message}") }
    }
}

/**
 * 「最后一条 Activity 结束」时释放引擎持有的进程级资源。
 * 只在真的退出（isFinishing 且非配置变更）时释放；按 Home 键进后台不释放，回来还能接着用。
 */
private class EngineReleaseCallbacks : android.app.Application.ActivityLifecycleCallbacks {
    private var started = 0

    override fun onActivityStarted(activity: android.app.Activity) {
        started++
    }

    override fun onActivityStopped(activity: android.app.Activity) {
        started = (started - 1).coerceAtLeast(0)
        if (started == 0 && activity.isFinishing && !activity.isChangingConfigurations) {
            // MCP 前台服务还在跑时不释放：用户退出界面但希望服务继续对外提供工具能力，
            // 一关引擎后续工具调用就全失败。（旧释放点在塔菲 MainActivity，壳模式下压根走不到，
            // 所以这个场景此前没被暴露出来。）
            if (runCatching { com.soreverse.mcp.service.McpForegroundService.isRunning() }.getOrDefault(false)) return
            runCatching { com.soreverse.mcp.core.EngineProvider.close(activity.applicationContext) }
        }
    }

    override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) = Unit
    override fun onActivityResumed(activity: android.app.Activity) = Unit
    override fun onActivityPaused(activity: android.app.Activity) = Unit
    override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) = Unit
    override fun onActivityDestroyed(activity: android.app.Activity) = Unit
}
