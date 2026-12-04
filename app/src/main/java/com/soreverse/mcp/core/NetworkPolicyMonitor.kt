package com.soreverse.mcp.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.atomic.AtomicReference

/**
 * 系统网络封锁状态跟踪（上游太墟 v1.16.0 `NetworkBlockTracker` 移植）。
 *
 * 为什么要它：MCP 服务、AI 通道、隧道都依赖网络。国产 ROM 在后台/省流量模式下会通过
 * UID 防火墙直接掐掉本应用的数据连接，表现是「服务在跑、端口能连、AI 一律超时」，
 * 而日志里什么都看不到。这里把「系统限制/解除」的翻转点明确写进应用日志。
 *
 * 令牌隔离：注销旧回调后，系统仍可能补投一次迟到事件；带 token 比较可以避免它把
 * 新一次监听的初始状态污染成「已封锁」。
 */
internal class NetworkBlockTracker {
    class WatchToken

    private var activeWatch: WatchToken? = null
    private var blocked = false
    private var blockedSinceMs: Long? = null

    @Synchronized
    fun isBlocked(): Boolean = blocked

    @Synchronized
    fun blockedSince(): Long? = blockedSinceMs

    @Synchronized
    fun startWatch(): WatchToken = WatchToken().also {
        activeWatch = it
        blocked = false
        blockedSinceMs = null
    }

    @Synchronized
    fun onBlockedStatus(
        token: WatchToken,
        nowBlocked: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): String? {
        if (activeWatch !== token || nowBlocked == blocked) return null
        blocked = nowBlocked
        if (nowBlocked) blockedSinceMs = nowMs
        return if (nowBlocked) {
            "[taffy] 系统已限制本应用网络访问（省流量 / 后台链 / 防火墙），MCP、AI 与隧道会暂时不可达"
        } else {
            "[taffy] 系统已解除本应用网络访问限制"
        }
    }

    @Synchronized
    fun stopWatch(token: WatchToken) {
        if (activeWatch !== token) return
        activeWatch = null
        blocked = false
    }

    companion object {
        // ConnectivityManager.RESTRICT_BACKGROUND_STATUS_*
        private const val DATA_SAVER_DISABLED = 1
        private const val DATA_SAVER_WHITELISTED = 2
        private const val DATA_SAVER_ENABLED = 3

        fun formatPolicySnapshot(
            batteryOptimizationExempt: Boolean,
            restrictBackgroundStatus: Int,
            notificationsEnabled: Boolean,
        ): String {
            val dataSaver = when (restrictBackgroundStatus) {
                DATA_SAVER_DISABLED -> "off"
                DATA_SAVER_WHITELISTED -> "on(exempt)"
                DATA_SAVER_ENABLED -> "on"
                else -> "unknown($restrictBackgroundStatus)"
            }
            return "[taffy] 后台网络策略: 电池优化豁免=$batteryOptimizationExempt, " +
                "省流量=$dataSaver, 通知=$notificationsEnabled"
        }
    }
}

/**
 * 把 [NetworkBlockTracker] 接到系统回调上：启动时打一行策略快照，之后只在状态翻转时写日志。
 *
 * 只读取策略、不改策略；注册失败（个别 ROM 缺 ConnectivityManager 能力）就静默降级。
 */
object NetworkPolicyMonitor {

    private val tracker = NetworkBlockTracker()
    private val active = AtomicReference<Pair<NetworkBlockTracker.WatchToken, ConnectivityManager.NetworkCallback>?>(null)

    /** 最近一次观测到的封锁状态（给设置页/自检页展示用）。 */
    @Volatile
    var isNetworkBlocked: Boolean = false
        private set

    fun start(context: Context) {
        if (active.get() != null) return
        val app = context.applicationContext
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        logPolicySnapshot(app, cm)

        val token = tracker.startWatch()
        // `onBlockedStatusChanged(Network, boolean)` 是 API 29 才有的回调。
        // 低版本上系统不会调用它，这里也只在 Q+ 才重写，避免 lint NewApi 与误导。
        val callback: ConnectivityManager.NetworkCallback =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                object : ConnectivityManager.NetworkCallback() {
                    override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                        isNetworkBlocked = blocked
                        val message = tracker.onBlockedStatus(token, blocked) ?: return
                        if (blocked) AppLog.w(message) else AppLog.i(message)
                    }
                }
            } else {
                object : ConnectivityManager.NetworkCallback() {}
            }
        val ok = runCatching {
            cm.registerDefaultNetworkCallback(callback)
            true
        }.getOrDefault(false)
        if (!ok) {
            tracker.stopWatch(token)
            return
        }
        active.set(token to callback)
    }

    fun stop(context: Context) {
        val current = active.getAndSet(null) ?: return
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching { cm?.unregisterNetworkCallback(current.second) }
        tracker.stopWatch(current.first)
        isNetworkBlocked = false
    }

    private fun logPolicySnapshot(app: Context, cm: ConnectivityManager) {
        val power = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryExempt = runCatching {
            power?.isIgnoringBatteryOptimizations(app.packageName) ?: false
        }.getOrDefault(false)
        val restrict = runCatching { cm.restrictBackgroundStatus }.getOrDefault(0)
        val notifications = runCatching {
            NotificationManagerCompat.from(app).areNotificationsEnabled()
        }.getOrDefault(false)
        AppLog.i(NetworkBlockTracker.formatPolicySnapshot(batteryExempt, restrict, notifications))
    }
}
