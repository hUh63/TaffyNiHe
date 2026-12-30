package com.soreverse.mcp.mcp

import android.content.Context
import com.soreverse.mcp.BuildConfig
import com.soreverse.mcp.core.AppLog
import com.soreverse.mcp.core.ApkMcpBridge
import com.soreverse.mcp.core.CloudflareTunnelManager
import com.soreverse.mcp.core.EngineProvider
import com.soreverse.mcp.core.HeavyGate
import com.soreverse.mcp.core.ToolPerf
import com.soreverse.mcp.core.SettingsStore
import com.soreverse.mcp.core.StoragePermissionHelper
import com.soreverse.mcp.core.WorkspacePolicy
import com.soreverse.mcp.core.bool
import com.soreverse.mcp.core.err
import com.soreverse.mcp.core.obj
import com.soreverse.mcp.core.ok
import com.soreverse.mcp.core.str
import com.soreverse.mcp.core.ToolStats
import com.soreverse.mcp.nativecore.NativeEngine
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.compression.deflate
import io.ktor.server.plugins.compression.excludeContentType
import io.ktor.server.plugins.compression.gzip
import io.ktor.server.request.header
import io.ktor.server.request.receiveChannel
import io.ktor.server.request.receiveText
import io.ktor.server.request.uri
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.options
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.utils.io.readRemaining
import io.ktor.utils.io.writeStringUtf8
import kotlinx.io.readByteArray
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class McpHttpServer(private val context: Context, private val port: Int, private val host: String) : CoroutineScope {

    companion object {
        /**
         * 此服务器声明支持的 MCP 协议版本。
         * 兼容旧客户端：收到 initialize 时按客户端请求的版本响应（如果在支持列表内）；
         * 新客户端可直接调用 server/discover 协商。
         */
        const val PROTOCOL_VERSION = "2026-07-28"

        /** 统一工具模式下的唯一入口工具名。 */
        const val UNIFIED_TOOL = "taffy_unified"

        /**
         * 单条 JSON-RPC 响应的字符上限（未配置 toolResultMaxChars 时的默认值）。
         * 1.5M 字符大致对应一条 stdio 行的安全上限量级，也留出了客户端解析的内存余量。
         */
        const val DEFAULT_RESPONSE_CAP = 1_500_000

        /**
         * 协议元数据响应（tools/list 等）的独立字符上限。
         *
         * `toolResultMaxChars` 是「工具结果」的语义，用户把它调到 400k 是为了别让一条
         * 文件内容撑爆客户端；但 tools/list 是协议元数据，它的体积随工具数量线性增长
         * （当前目录已达数百 KB），套用同一个上限会把整个目录判超限。旧行为是落盘后回一条
         * content 摘要——那不是合法的 tools/list 响应（没有 tools 数组），严格客户端会当成
         * 「工具目录为空 / 探测失败」。元数据因此单列一个额度，且超限时也只裁剪、不换形状。
         */
        const val META_RESPONSE_CAP = 4_000_000

        /** JSON-RPC batch 数组的最大条目数：单条可阻塞 600s 且串行执行，必须有条数硬上限。 */
        const val MAX_BATCH_ENTRIES = 64

        /** 走元数据额度的 JSON-RPC 方法：它们的响应是协议结构，不能被工具结果闸门改写。 */
        private val META_METHODS = setOf(
            "initialize",
            "server/discover",
            "tools/list",
            "resources/list",
            "prompts/list",
            "ping",
        )
    }
    /**
     * 作用域 Job 可重建：stop() 会 cancel 它，若同一实例再次 start()，旧的 Job 已是
     * Cancelled 状态，协程一启动就立刻取消（表现为"重启服务后所有后台任务都不执行"）。
     * 因此每次 start() 都确保它处在一个活的实例上。
     */
    private var scopeJob = SupervisorJob()
    override val coroutineContext: CoroutineContext
        get() = scopeJob + Dispatchers.Default
    private val startedAt = System.currentTimeMillis()
    /** 工具 worker 线程名：callToolWithPolicy 据它判断「是否已在 worker 内」（重入直接同步执行，见该函数）。 */
    private val TOOL_WORKER_NAME = "mcp-tool-worker"
    private var engine: EmbeddedServer<*, *>? = null
    // heavy 许可统一由进程级 HeavyGate 管理（脚本内调用也走它），这里不再持有本地闸门

    /**
     * 工具执行线程池：配合调用级超时使用；daemon 线程不阻止进程退出。
     * 有界（8~48 线程 + 256 队列）：异常/恶意客户端灌爆请求时不再无限建线程。
     */
    private var toolExecutor = newToolExecutor()

    /**
     * shutdownNow() 是不可逆的：线程池一旦被停，之后所有 submit 都抛
     * RejectedExecutionException（上层把它报成"tool executor saturated"，极具误导）。
     * stop() 之后同一实例再 start() 是很正常的使用路径，所以线程池必须可重建。
     */
    private fun newToolExecutor() = java.util.concurrent.ThreadPoolExecutor(
        8, 48, 60L, TimeUnit.SECONDS,
        java.util.concurrent.LinkedBlockingQueue<Runnable>(256),
        { r -> Thread(r).apply { isDaemon = true; name = TOOL_WORKER_NAME } },
        java.util.concurrent.ThreadPoolExecutor.AbortPolicy()
    ).apply { allowCoreThreadTimeOut(true) }

    // v2.1.0: Session management for Streamable HTTP transport
    private val sessions = ConcurrentHashMap<String, Long>() // sessionId -> createdAt
    // 无上限的会话表 = 一个不带 session id 的循环请求就能把内存打满（默认无鉴权时谁都能发）。
    private val MAX_SESSIONS = 512
    private val SESSION_TIMEOUT_MS = 30 * 60 * 1000L // 30 minutes
    // POST 计数：过期会话全表扫描（removeIf）原来每个 POST 都跑一次，512 条 × 每请求一次纯属浪费；
    // 现在每 64 个 POST 才扫一次（TTL 30 分钟，晚几十个请求清掉完全无感）。
    private val sessionPostCounter = java.util.concurrent.atomic.AtomicInteger()

    /**
     * 登记/续期一条会话。
     *
     * 满表时**一次淘汰一批**（超出的量 + 32 条缓冲），而不是超 1 条就 sortedBy 全表只删 1 条 ——
     * 后者在会话表长期贴着上限时，每个 POST 都要排序 512 条再删一条，等于每请求都白做一次 O(n log n)。
     */
    private fun touchSession(sessionId: String, now: Long) {
        sessions[sessionId] = now
        if (sessions.size > MAX_SESSIONS) {
            val drop = (sessions.size - MAX_SESSIONS + 32).coerceAtLeast(1)
            sessions.entries.sortedBy { it.value }.take(drop).forEach { sessions.remove(it.key) }
        }
        if ((sessionPostCounter.incrementAndGet() and 63) == 0) {
            sessions.entries.removeIf { now - it.value > SESSION_TIMEOUT_MS }
        }
    }

    /**
     * Per-tool sliding-window rate limiter. A 60s deque of call timestamps
     * per tool name; entries older than 60s are evicted lazily on each probe.
     * When `SettingsStore.toolCallRateLimitPerMin > 0`, callTool rejects new
     * calls for that tool once the in-window count reaches the limit. The
     * limiter is independent of the heavy concurrency gate so that even
     * lightweight tools (taffy_meta_info help/tools/describe) can be throttled.
     */

    /**
     * Reconfigure the heavy-tool concurrency gate. Lower permits ⇒ stricter
     * serialization (default 1 — one big analysis/patch at a time, same
     * conservative behavior as before). Bumping permits lets a host pipeline
     * parallel read/inspect calls while one heavy edit runs. Caller must
     * reconfigure to current settings on every start.
     */
    fun reconfigureHeavyPermits(permits: Int) {
        HeavyGate.setPermits(permits)
    }

    /**
     * 幂等地把 heavy 闸切到 [heavyPermits] 个许可。有任务在跑时绝不替换闸实例——
     * 否则在跑任务的 finally 会把许可 release 到旧实例上，新实例许可凭空翻倍，
     * heavy 工具就会并发执行、互相踩引擎状态。等名额归零时再切。
     */
    // SettingsStore 的构造要跑两次 prefs 迁移检查；服务端是长生命周期对象，复用一份即可
    // （属性读写仍然走 SharedPreferences，语义不变）
    private val settingsRef: SettingsStore by lazy { SettingsStore(context) }

    val apkBridge: ApkMcpBridge get() = bridgeHolder ?: ApkMcpBridge(settingsRef).also { bridgeHolder = it }
    private var bridgeHolder: ApkMcpBridge? = null
    val tunnel: CloudflareTunnelManager get() = tunnelHolder ?: CloudflareTunnelManager(context, settingsRef).also { tunnelHolder = it }
    private var tunnelHolder: CloudflareTunnelManager? = null

    fun ensureBridgeProbed() {
        val s = settingsRef
        if (!s.apkMcpAutoProbe) return
        val configs = s.apkMcpConfigs
        if (configs.isNotEmpty()) {
            val st = apkBridge.state()
            if (!st.online) Thread { apkBridge.probe() }.start()
        } else {
            Thread { apkBridge.autoDiscover(ApkMcpBridge.DEFAULT_PORT) }.start()
        }
    }

    fun start() {
        if (engine != null) return
        // stop() 曾经回收过这两个资源；同一实例重启时必须重新造一份，否则
        // 线程池已 shutdown（所有工具调用被拒）、作用域 Job 已取消（后台任务秒退）。
        if (toolExecutor.isShutdown) toolExecutor = newToolExecutor()
        if (!scopeJob.isActive) scopeJob = SupervisorJob()
        NativeEngine.select(settingsRef.nativeBackend)
        engine = embeddedServer(CIO, host = host, port = port) {
            // 响应压缩：tools/list（160+ 工具 schema）单次 150~250KB，gzip 后通常 <20KB，
            // 对走局域网/远程的客户端是直接的带宽与首字节耗时收益。
            // SSE 必须排除：压缩会缓冲小片段，客户端会看到「连上了但一直没消息」。
            install(Compression) {
                gzip { priority = 1.0 }
                deflate { priority = 0.5 }
                excludeContentType(ContentType.Text.EventStream)
            }
            routing {
                // v2.1.0: CORS preflight OPTIONS handler
                options("/mcp") {
                    call.response.headers.apply {
                        // 回显具体来源而不是 *：POST 本来就校验 Origin，预检保持一致。
                        append("Access-Control-Allow-Origin", call.request.header("Origin") ?: "null")
                        append("Vary", "Origin")
                        append("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS")
                        append("Access-Control-Allow-Headers", "Content-Type, Authorization, Mcp-Session-Id, Accept")
                        append("Access-Control-Max-Age", "86400")
                    }
                    call.respondText("", status = HttpStatusCode.NoContent)
                }

                // 安全修复: 所有端点均需认证，防止服务器信息泄露。
                get("/") {
                    if (call.rejectUntrustedOrigin()) return@get
                    if (!call.authorized()) {
                        call.respondText(authError().toString(), ContentType.Application.Json, status = HttpStatusCode.Unauthorized)
                        return@get
                    }
                    call.respondText(serverDiscoveryText, ContentType.Application.Json)
                }
                get("/.well-known/mcp") {
                    if (call.rejectUntrustedOrigin()) return@get
                    if (!call.authorized()) {
                        call.respondText(authError().toString(), ContentType.Application.Json, status = HttpStatusCode.Unauthorized)
                        return@get
                    }
                    call.respondText(serverDiscoveryText, ContentType.Application.Json)
                }
                get("/health") {
                    if (call.rejectUntrustedOrigin()) return@get
                    // /health 端点仅返回最小化健康状态，不暴露服务器信息
                    call.respondText(JSONObject().put("ok", true).toString(), ContentType.Application.Json)
                }
                // GET /mcp - SSE if Accept: text/event-stream, otherwise return status page for browser testing
                get("/mcp") {
                    if (call.rejectUntrustedOrigin()) return@get
                    if (!call.authorized()) {
                        call.respondText(authError().toString(), ContentType.Application.Json, status = HttpStatusCode.Unauthorized)
                        return@get
                    }
                    val accept = call.request.header("Accept").orEmpty()
                    if (accept.contains("text/event-stream")) {
                        // SSE long connection with heartbeat
                        handleSseConnection(call)
                    } else {
                        // Browser test: return a simple HTML status page
                        val html = browserStatusHtml()
                        call.respondText(html, ContentType.Text.Html)
                    }
                }
                get("/sse") {
                    if (call.rejectUntrustedOrigin()) return@get
                    if (!call.authorized()) {
                        call.respondText(authError().toString(), ContentType.Application.Json, status = HttpStatusCode.Unauthorized)
                        return@get
                    }
                    // v2.1.0: SSE long connection with heartbeat
                    handleSseConnection(call)
                }
                // v2.1.0: POST /mcp with session management
                post("/mcp") {
                    handleJsonRpcPost(call)
                }
                post("/rpc") {
                    handleJsonRpcPost(call)
                }
                post("/messages") {
                    handleJsonRpcPost(call)
                }
                // v2.1.0: DELETE /mcp for session termination
                delete("/mcp") {
                    if (call.rejectUntrustedOrigin()) return@delete
                    if (!call.authorized()) {
                        call.respondText(authError().toString(), ContentType.Application.Json, status = HttpStatusCode.Unauthorized)
                        return@delete
                    }
                    val sessionId = call.request.header("Mcp-Session-Id")
                    if (sessionId != null) {
                        sessions.remove(sessionId)
                        AppLog.i("MCP session terminated: $sessionId")
                    }
                    call.respondText("", status = HttpStatusCode.NoContent)
                }
            }
        }.start(wait = false)
        // ktor 的 start(wait=false) 只把 bind 交到后台协程：端口被占用时异常落在那个协程里，
        // 这里不会收到——前台服务于是照常显示「运行中」，而端口根本没人在听（客户端永远连不上，
        // 用户只能看到「连接被拒绝」）。启动后显式探测一次，把「静默失败」变成可读异常，
        // 由 McpForegroundService 的 onFailure 走 stopSelf，服务状态与真实监听保持一致。
        val probeHost = when (host.trim()) {
            "0.0.0.0", "::", "[::]", "" -> "127.0.0.1"
            else -> host.trim()
        }
        if (!awaitListening(probeHost, port, 2_000)) {
            val occupied = probeListening(probeHost, port)
            runCatching { engine?.stop(gracePeriodMillis = 200, timeoutMillis = 800) }
            engine = null
            // 端口没起来 = 这个实例不会被任何人使用（调用方只会拿到异常并丢弃它），
            // 线程池与作用域必须就地回收：曾经每次启动失败都留一套 8 线程的池子，
            // 反复"改端口 → 启动 → 发现被占用 → 再改"就能把进程线程数堆到上百。
            releaseResources()
            throw IllegalStateException(
                if (occupied) {
                    "端口 $port 已被其他进程占用（绑定地址 $host），MCP 服务未启动；换一个端口或关掉占用方后重试"
                } else {
                    "MCP 服务未能在 $host:$port 上开始监听（2s 内未就绪），请看日志确认绑定地址是否合法"
                }
            )
        }
        val settings = settingsRef
        reconfigureHeavyPermits(settings.maxConcurrentTools)
        ToolStats.setPersistEnabled(settings.toolStatsPersist)
        AppLog.i("Ktor MCP server listening on $host:$port/mcp (permits=${settings.maxConcurrentTools})")
        ensureBridgeProbed()
        apkBridge.startHealthMonitor()
    }

    /** 端口上是否有人 accept（用于启动校验）。 */
    private fun probeListening(h: String, p: Int, timeoutMs: Int = 250): Boolean = try {
        java.net.Socket().use {
            it.connect(java.net.InetSocketAddress(h, p), timeoutMs)
            true
        }
    } catch (_: Throwable) {
        false
    }

    /** 在 [budgetMs] 内轮询等待端口开始监听；ktor 的 bind 是异步的，只能轮询。 */
    private fun awaitListening(h: String, p: Int, budgetMs: Int): Boolean {
        val deadline = System.currentTimeMillis() + budgetMs
        while (System.currentTimeMillis() < deadline) {
            if (probeListening(h, p)) return true
            try {
                Thread.sleep(50)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return probeListening(h, p)
            }
        }
        return probeListening(h, p)
    }

    fun stop() {
        // 不要访问 apkBridge 懒 getter：它会为了"停止"而 new 出一个从未启动过的桥实例
        bridgeHolder?.stopHealthMonitor()
        engine?.stop(gracePeriodMillis = 400, timeoutMillis = 1_500)
        engine = null
        // 工具线程池与协程作用域一起回收：旧实现每次改端口/绑定地址都留一套旧线程池，
        // 旧作用域里 detached 的重任务还会和新实例抢同一个引擎与文件。
        releaseResources()
        AppLog.i("Ktor MCP server stopped")
    }

    /**
     * 回收工具线程池与协程作用域。幂等，可在 stop() 与启动失败路径重复调用。
     * 线程池用 shutdownNow 立刻中断在跑的工具（它们大多不响应中断，但至少能排空队列）。
     */
    private fun releaseResources() {
        runCatching { toolExecutor.shutdownNow() }
        runCatching { toolExecutor.awaitTermination(200, TimeUnit.MILLISECONDS) }
        runCatching { scopeJob.cancel() }
    }

    private suspend fun handleSseConnection(call: ApplicationCall) {
        // v2.1.0: SSE long connection with 15s heartbeat
        val sessionId = UUID.randomUUID().toString()
        touchSession(sessionId, System.currentTimeMillis())
        AppLog.i("SSE connection established: session=$sessionId")

        call.response.headers.apply {
            append("Cache-Control", "no-cache")
            append("Connection", "keep-alive")
            append("Mcp-Session-Id", sessionId)
        }

        try {
            call.respondBytesWriter(contentType = ContentType.Text.EventStream) {
                // Send initial SSE hello with session ID
                val endpoint = JSONObject().put("uri", "/mcp").put("method", "POST")
                writeStringUtf8("event: endpoint\ndata: $endpoint\n\n: Taffy ready (session=$sessionId)\n\n")
                flush()

                // Keep connection alive with heartbeats until timeout
                val startTime = System.currentTimeMillis()
                while (System.currentTimeMillis() - startTime < SESSION_TIMEOUT_MS) {
                    delay(15_000) // 15s heartbeat
                    val sessionAge = System.currentTimeMillis() - (sessions[sessionId] ?: 0)
                    if (sessionAge > SESSION_TIMEOUT_MS) {
                        sessions.remove(sessionId)
                        AppLog.i("SSE session expired: $sessionId")
                        break
                    }
                    try {
                        writeStringUtf8(": heartbeat\n\n")
                        flush()
                    } catch (e: Exception) {
                        AppLog.w("SSE heartbeat write failed: ${e.message}")
                        break
                    }
                }
            }
        } finally {
            // 客户端直接断开时 respondBytesWriter 会抛（写失败/协程取消），而清理原先写在
            // 它后面 —— 一抛异常这条会话就留在表里直到 30 分钟超时，把 sessions（上限 512）
            // 的槽位白占着。放到 finally 里保证任何退出路径都回收。
            sessions.remove(sessionId)
            AppLog.i("SSE client disconnected: session=$sessionId")
        }
    }

    private class RequestTooLargeException : Exception()

    /**
     * 一次读入最多 maxBytes+1 字节：多出来的那 1 字节即证明请求体超限。
     * 相比 receiveText() 整体读入，chunked 编码绕不过这个硬上限，内存有界。
     */
    private suspend fun readBodyLimited(call: ApplicationCall, maxBytes: Int): String {
        val channel = call.receiveChannel()
        val bytes = channel.readRemaining(maxBytes.toLong() + 1).readByteArray()
        if (bytes.size > maxBytes) throw RequestTooLargeException()
        return bytes.toString(Charsets.UTF_8)
    }

    private suspend fun handleJsonRpcPost(call: ApplicationCall) {
        if (call.rejectUntrustedOrigin()) return
        // 先读取请求体，以便在鉴权失败时也能返回带正确 id 的错误响应
        val settings = settingsRef
        val maxBytes = settings.maxRequestKb * 1024
        val contentLength = call.request.header("Content-Length")?.toLongOrNull()
        if (contentLength != null && contentLength > maxBytes) {
            call.respondText(requestTooLarge(maxBytes).toString(), ContentType.Application.Json, status = HttpStatusCode.PayloadTooLarge)
            return
        }
        // 流式读取并硬性截断：Content-Length 可被 chunked 编码绕过，必须边读边计数，
        // 超限立即停止读取并回 413，避免把超大请求体整体读进内存（OOM 风险）。
        val body = try {
            readBodyLimited(call, maxBytes)
        } catch (e: RequestTooLargeException) {
            call.respondText(requestTooLarge(maxBytes).toString(), ContentType.Application.Json, status = HttpStatusCode.PayloadTooLarge)
            return
        }
        if (!call.authorized()) {
            // 解析请求 id，返回带正确 id 的错误响应，避免客户端无法匹配
            val reqId = try { JSONObject(body).opt("id") } catch (_: Throwable) { JSONObject.NULL }
            val errResp = JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", reqId ?: JSONObject.NULL)
                .put("error", JSONObject().put("code", -32001).put("message", "Unauthorized: missing or invalid Taffy token"))
            call.response.headers.append("WWW-Authenticate", "Bearer")
            call.respondText(errResp.toString(), ContentType.Application.Json, status = HttpStatusCode.Unauthorized)
            return
        }

        // 会话只对「initialize 请求」或「已登记会话的后续请求」登记/续期：
        // 旧实现每个 POST 都把请求头里的任意字符串登记成会话 —— 512 条伪造 key 就能灌满会话表，
        // touchSession 的按创建时间淘汰会把真实的 SSE 会话挤掉；无会话头的匿名请求同样会白建一条。
        // 响应头只对有效会话回写（MCP 协议只要求 initialize 响应带 Mcp-Session-Id）。
        val existingSessionId = call.request.header("Mcp-Session-Id")
        val knownSession = existingSessionId != null && sessions.containsKey(existingSessionId)
        val bodyMethod = runCatching { JSONObject(body).optString("method") }.getOrDefault("")
        val sessionId: String? = when {
            knownSession -> existingSessionId
            bodyMethod == "initialize" -> existingSessionId ?: UUID.randomUUID().toString()
            else -> null
        }
        if (sessionId != null) {
            touchSession(sessionId, System.currentTimeMillis())
            call.response.headers.append("Mcp-Session-Id", sessionId)
        }

        val methods = linkedSetOf<String>()
        val response = dispatchBody(body, methods)
        // Notifications produce no response body: reply 202 Accepted with an
        // empty body per the MCP streamable-HTTP spec. Sending a JSON-RPC
        // response (or an id=null result) for a notification breaks strict
        // clients such as rmcp.
        if (response === NoResponse) {
            call.respondText("", ContentType.Application.Json, status = HttpStatusCode.Accepted)
            return
        }
        val accept = call.request.header("Accept").orEmpty()
        // 传输层兜底: 工具级落盘（wrapToolResult）默认关闭，某些工具仍可能直接把几 MB 塞进
        // 单条响应。这里的检查覆盖所有通道，保证「一条响应」永远不超过上限——超了就把整条
        // 响应落盘，只回一条结构合法的 JSON-RPC 摘要，客户端不会因为解析超大行而崩。
        val capped = capResponseSize(response, methods)
        if (accept.contains("text/event-stream")) {
            call.respondText("event: message\ndata: $capped\n\n", ContentType.Text.EventStream)
        } else {
            call.respondText(capped, ContentType.Application.Json)
        }
    }

    /**
     * 单条响应的尺寸闸门。
     *
     * 阈值优先取用户配置的 toolResultMaxChars（≥ 400k），否则用 1.5M 字符的默认值——
     * 这个量级对应「一条 stdio 行」在多数客户端上的安全上限，也是本 App 传输层能保证
     * 客户端不 OOM 的余量。
     */
    private fun capResponseSize(response: Any, methods: Set<String> = emptySet()): String {
        val text = response.toString()
        // 请求方法全部属于元数据类别时走独立额度：tools/list 的响应形状由协议规定，
        // 不能被「工具结果」的阈值改写（见 META_RESPONSE_CAP 的说明）。
        val metaOnly = methods.isNotEmpty() && methods.all { it in META_METHODS }
        val configured = settingsRef.toolResultMaxChars
        val cap = if (metaOnly) {
            META_RESPONSE_CAP
        } else {
            if (configured > 0) maxOf(configured, 400_000) else DEFAULT_RESPONSE_CAP
        }
        if (text.length <= cap) return text

        // 元数据超限：绝不能用 content 摘要替换（客户端会当成空目录），改为按协议形状裁剪。
        if (metaOnly) return shrinkMetaResponse(response, cap)

        val savedPath = runCatching { spillToolResult(text) }.getOrNull()
        val note = "Response of " + text.length + " chars exceeded the " + cap +
            "-char transport cap; the full payload was written to disk. " +
            (if (savedPath != null) "Read it with taffy_file(action=\"read\", path=\"" + savedPath + "\")."
             else "Spill failed; narrow the query with limit/offset/filter.")

        // batch（JSON-RPC 数组）响应：旧实现 JSONObject(text) 必抛 → 落到 text.take(cap)，
        // 在任意字符处截断 JSON 数组 —— 客户端直接解析失败、落盘提示也丢了。
        // 这里逐项替换成落盘摘要，保持数组形状且每一项都是合法 JSON-RPC 响应。
        val arr = if (text.trimStart().startsWith("[")) runCatching { JSONArray(text) }.getOrNull() else null
        if (arr != null) {
            val out = JSONArray()
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                out.put(spilledEnvelope(e.opt("id"), note, savedPath, text.length, cap))
            }
            return out.toString()
        }
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return safeTake(text, cap)
        return spilledEnvelope(obj.opt("id"), note, savedPath, text.length, cap).toString()
    }

    /** 超限响应的落盘摘要信封（单条与 batch 共用）。 */
    private fun spilledEnvelope(id: Any?, note: String, savedPath: String?, originalLength: Int, cap: Int): JSONObject =
        JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", id ?: JSONObject.NULL)
            .put(
                "result",
                JSONObject().put(
                    "content",
                    JSONArray().put(
                        JSONObject().put("type", "text").put("text", note)
                    )
                )
            )
            .put(
                "x-taffy-spilled",
                JSONObject()
                    .put("savedTo", savedPath ?: JSONObject.NULL)
                    .put("originalLength", originalLength)
                    .put("cap", cap)
            )

    /** 截断到 [n] 个字符，但若切点落在代理对中间就少切一个（否则末字符是孤立高位代理，UTF-8 写出变乱码）。 */
    // 与 core.safeTake 同一实现（提到 core 供 ArgSummary/Agent 等热路径共用）
    private fun safeTake(s: String, n: Int): String = com.soreverse.mcp.core.safeTake(s, n)

    // 同样全静态：GET / 与 /.well-known/mcp 每次都 toString 一遍没必要
    private val serverDiscoveryText: String by lazy { serverDiscovery().toString() }

    private fun serverDiscovery(): JSONObject = JSONObject()
        .put("ok", true)
        .put("name", "Taffy")
        .put("protocol", "MCP JSON-RPC 2.0")
        .put("endpoint", "/mcp")
        .put("sseEndpoint", "/sse")
        .put("messagesEndpoint", "/messages")
        .put("methods", JSONArray(listOf("initialize", "server/discover", "notifications/initialized", "ping", "tools/list", "tools/call", "resources/list", "prompts/list")))
        .put("hint", "POST JSON-RPC to /mcp. GET /mcp with Accept: text/event-stream returns an SSE compatibility hello.")

    /** 状态页 HTML 转义：桥接工具名/描述来自外部 App，防止状态页存储型 XSS。 */
    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&#39;")

    private fun browserStatusHtml(): String {
        val uptime = (System.currentTimeMillis() - startedAt) / 1000
        // 全部桥接的合并工具（统一加前缀后的暴露名），而非只取第一个在线桥接
        val merged = apkBridge.mergedTools()
        val onlineCount = apkBridge.snapshotJson().optInt("onlineCount", 0)
        val bridgeStatus = if (onlineCount > 0) "Online ($onlineCount bridges, ${merged.size} tools)" else "Offline"
        val tunnelUrl = tunnel.status().publicUrl?.takeIf { it.isNotBlank() } ?: "Not configured"

        // Build tool catalog grouped by category
        val cats = ToolCatalogPresentation.categoryDescriptions(false)
        val grouped = LinkedHashMap<String, MutableList<Pair<String, String>>>()
        cats.forEach { (cat, _) -> grouped[cat] = mutableListOf() }
        ToolCatalog.ALL.forEach { e -> grouped[e.meta.category]?.add(e.meta.name to e.meta.en) }
        if (merged.isNotEmpty()) {
            grouped["apk-bridge"] = merged.map { escapeHtml(it.name) to escapeHtml(it.description ?: it.name) }.toMutableList()
        }

        val totalTools = ToolCatalog.ALL.size + merged.size
        val toolCards = StringBuilder()
        grouped.forEach { (cat, tools) ->
            if (tools.isEmpty()) return@forEach
            val catLabel = cats.firstOrNull { it.first == cat }?.second ?: cat
            toolCards.append("<div class='cat-group'>")
            toolCards.append("<div class='cat-header'><span class='cat-name'>$catLabel</span><span class='cat-count'>${tools.size}</span></div>")
            toolCards.append("<div class='cat-tools'>")
            tools.forEach { (name, desc) ->
                val shortDesc = desc.take(60)
                toolCards.append("<div class='tool-item'><code>$name</code><span class='tool-desc'>$shortDesc</span></div>")
            }
            toolCards.append("</div></div>")
        }

        // Build tool call history from ToolStats
        val stats = ToolStats.snapshot()
        val totalCalls = stats.optLong("totalCalls", 0)
        val totalOk = stats.optLong("totalOk", 0)
        val totalFailed = stats.optLong("totalFailed", 0)
        val distinctTools = stats.optInt("distinctTools", 0)
        val toolsArr = stats.optJSONArray("tools")
        val historyRows = StringBuilder()
        if (toolsArr != null && toolsArr.length() > 0) {
            val entries = (0 until toolsArr.length()).mapNotNull { i ->
                val obj = toolsArr.optJSONObject(i) ?: return@mapNotNull null
                Triple(obj.optString("tool"), obj.optLong("calls"), obj.optLong("failed"))
            }.sortedByDescending { it.second }
            entries.take(20).forEach { (name, calls, failed) ->
                val status = if (failed > 0) "has-fail" else "all-ok"
                val safeName = escapeHtml(name)
                val failInfo = if (failed > 0) " <span class='fail-badge'>$failed fail</span>" else ""
                historyRows.append("<div class='row $status'><span class='label'><code>$safeName</code></span><span class='value'>$calls calls$failInfo</span></div>")
            }
        } else {
            historyRows.append("<p class='hint'>No tool calls recorded yet.</p>")
        }

        return """<!DOCTYPE html>
<html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Taffy MCP Status</title>
<style>
body{font-family:system-ui,-apple-system,sans-serif;max-width:680px;margin:40px auto;padding:0 20px;background:#f5f5f5;color:#333}
.card{background:#fff;border-radius:12px;padding:24px;box-shadow:0 1px 3px rgba(0,0,0,.1);margin-bottom:16px}
h1{font-size:24px;margin:0 0 8px;color:#FF375F}
h2{font-size:18px;margin:0 0 12px;color:#333}
.status{display:inline-block;padding:4px 12px;border-radius:20px;font-size:13px;font-weight:600}
.ok{background:#e8f5e9;color:#2e7d32}
.off{background:#fbe9e7;color:#c62828}
.row{display:flex;justify-content:space-between;padding:8px 0;border-bottom:1px solid #eee;align-items:center}
.row:last-child{border:none}
.label{color:#666;font-size:14px}
.value{font-weight:500;font-size:14px}
code{background:#f0f0f0;padding:2px 6px;border-radius:4px;font-size:13px}
.hint{font-size:13px;color:#999;margin-top:16px}
.stat-grid{display:grid;grid-template-columns:repeat(4,1fr);gap:12px;margin-bottom:16px}
.stat-box{text-align:center;padding:12px;border-radius:8px;background:#f8f8f8}
.stat-num{font-size:24px;font-weight:700;color:#FF375F}
.stat-label{font-size:12px;color:#999;margin-top:4px}
.cat-group{margin-bottom:16px}
.cat-header{display:flex;justify-content:space-between;align-items:center;margin-bottom:8px;padding-bottom:4px;border-bottom:2px solid #f0f0f0}
.cat-name{font-weight:600;font-size:14px;color:#333}
.cat-count{background:#FF375F;color:#fff;border-radius:12px;padding:2px 10px;font-size:12px;font-weight:600}
.cat-tools{display:flex;flex-direction:column;gap:4px}
.tool-item{display:flex;gap:8px;align-items:baseline;padding:4px 0}
.tool-item code{min-width:120px;max-width:200px;font-size:12px;word-wrap:break-word;overflow-wrap:break-word}
.tool-desc{font-size:12px;color:#888;flex:1;word-wrap:break-word;overflow-wrap:break-word;word-break:break-word;min-width:0}
.fail-badge{background:#fbe9e7;color:#c62828;padding:1px 6px;border-radius:4px;font-size:11px}
.row.has-fail{background:#fff5f5}
</style></head><body>
<div class="card">
<h1>Taffy MCP Server</h1>
<span class="status ok">Running</span>
<div class="row"><span class="label">Endpoint</span><span class="value"><code>$host:$port/mcp</code></span></div>
<div class="row"><span class="label">Uptime</span><span class="value">${uptime}s</span></div>
<div class="row"><span class="label">APK Bridge</span><span class="value">$bridgeStatus</span></div>
<div class="row"><span class="label">Tunnel</span><span class="value">$tunnelUrl</span></div>
</div>
<div class="card">
<div class="row"><span class="label">POST /mcp</span><span class="value">JSON-RPC 2.0</span></div>
<div class="row"><span class="label">GET /mcp (SSE)</span><span class="value">Accept: text/event-stream</span></div>
<div class="row"><span class="label">GET /sse</span><span class="value">SSE connection</span></div>
<div class="row"><span class="label">GET /health</span><span class="value">Health check</span></div>
</div>
<div class="card">
<h2>Tool Catalog ($totalTools tools)</h2>
$toolCards
</div>
<div class="card">
<h2>Tool Call History</h2>
<div class="stat-grid">
<div class="stat-box"><div class="stat-num">$totalCalls</div><div class="stat-label">Total Calls</div></div>
<div class="stat-box"><div class="stat-num" style="color:#2e7d32">$totalOk</div><div class="stat-label">Success</div></div>
<div class="stat-box"><div class="stat-num" style="color:#c62828">$totalFailed</div><div class="stat-label">Failed</div></div>
<div class="stat-box"><div class="stat-num" style="color:#5E5CE6">$distinctTools</div><div class="stat-label">Tools Used</div></div>
</div>
$historyRows
</div>
<p class="hint">This page confirms the server is running. Use an MCP client to interact with the tools. Stats update on page refresh.</p>
</body></html>"""
    }

    private fun dispatchBody(body: String, methods: MutableSet<String>): Any {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return jsonRpcError(JSONObject.NULL, -32700, "Parse error")
        if (trimmed.startsWith("[")) {
            val arr = try {
                JSONArray(trimmed)
            } catch (_: JSONException) {
                return jsonRpcError(JSONObject.NULL, -32700, "Parse error")
            }
            val out = JSONArray()
            if (arr.length() == 0) return jsonRpcError(JSONObject.NULL, -32600, "Invalid Request")
            if (arr.length() > MAX_BATCH_ENTRIES) {
                return jsonRpcError(JSONObject.NULL, -32600, "Invalid Request: batch too large (max $MAX_BATCH_ENTRIES entries)")
            }
            for (i in 0 until arr.length()) {
                val req = arr.optJSONObject(i)
                val res = if (req == null) jsonRpcError(JSONObject.NULL, -32600, "Invalid Request") else dispatch(req, methods)
                // Skip notifications (NoResponse) — a batch of only notifications
                // yields an empty array, which the caller turns into 202 No body.
                if (res !== NoResponse) out.put(res)
            }
            return if (out.length() == 0) NoResponse else out
        }
        val req = try {
            JSONObject(trimmed)
        } catch (_: JSONException) {
            return jsonRpcError(JSONObject.NULL, -32700, "Parse error")
        }
        return dispatch(req, methods)
    }

    private fun dispatch(req: JSONObject, methods: MutableSet<String>? = null): JSONObject {
        val id = req.opt("id")
        val method = req.optString("method")
        if (!req.has("jsonrpc") || req.optString("jsonrpc") != "2.0" || method.isBlank()) {
            return jsonRpcError(id ?: JSONObject.NULL, -32600, "Invalid Request")
        }
        // JSON-RPC notifications (no "id") MUST NOT receive a response. This
        // covers notifications/initialized and any other notifications/* the
        // client sends after the handshake. Returning a response object here
        // (previously an id=null result) makes strict clients such as rmcp
        // reject the stream with an "initialized notification" protocol error.
        // We signal "no response" with NoResponse and let the caller answer 202.
        methods?.add(method)
        val isNotification = !req.has("id")
        if (isNotification) return NoResponse
        val params = req.optJSONObject("params") ?: JSONObject()
        // 客户端通过 initialize 消息携带 client 协议版本（params.protocolVersion 优先）；
        // 没传则根据请求 URI/Accept-Language 等上下文判断，兼容旧客户端
        val clientProtocol = params.optString("protocolVersion", "")
        val negotiatedVersion = negotiateProtocolVersion(clientProtocol)
        val result = when (method) {
            // 兼容旧协议 initialize（2025-06-18 客户端仍会发送此方法）。声明支持的协议版本为 2026-07-28。
            "initialize" -> JSONObject()
                .put("protocolVersion", negotiatedVersion)
                .put("capabilities", JSONObject()
                    .put("tools", JSONObject().put("listChanged", false))
                    .put("resources", JSONObject().put("subscribe", false).put("listChanged", false))
                    .put("prompts", JSONObject().put("listChanged", false))
                    .put("extensions", JSONObject()))
                .put("serverInfo", JSONObject()
                    .put("name", "TaffyNiHe")
                    .put("version", BuildConfig.VERSION_NAME)
                    .put("description", "塔菲逆核 MCP bridge — SO reverse engineering + APK MCP bridging"))
                .put("instructions", "taffy_so_open + analyze_* + edit_* + taffy_build_so are built-in SO reverse engineering tools. Bridged APK tools (mt_*/np_*/<prefix>_* per config) are for APK-layer tasks only.")
                .put("_meta", JSONObject()
                    .put("builtInToolsAlwaysAdvertised", advertisesFullCatalog())
                    .put("fullToolCount", ToolCatalog.ALL.size)
                    .put("toolUsageGuide", toolUsageGuideJson)
                    .put("hint", "tools/list advertises the complete built-in catalog. IMPORTANT: Always route SO tasks to built-in tools (taffy_so_open + analyze_* + edit_*), NOT bridged APK tools.")
                    .put("io.modelcontextprotocol/serverInfo", JSONObject().put("name", "TaffyNiHe").put("version", BuildConfig.VERSION_NAME)))
                .put("resultType", "complete")
            // MCP 2026-07-28 新方法：服务器通告支持的协议版本、capabilities、身份。
            "server/discover" -> JSONObject()
                .put("supportedProtocolVersions", JSONArray()
                    .put("2026-07-28").put("2025-11-25").put("2025-06-18").put("2025-03-26").put("2024-11-05"))
                .put("capabilities", JSONObject()
                    .put("tools", JSONObject().put("listChanged", false))
                    .put("resources", JSONObject().put("subscribe", false).put("listChanged", false))
                    .put("prompts", JSONObject().put("listChanged", false))
                    .put("extensions", JSONObject()))
                .put("serverInfo", JSONObject()
                    .put("name", "TaffyNiHe")
                    .put("version", BuildConfig.VERSION_NAME)
                    .put("description", "塔菲逆核 MCP bridge — SO reverse engineering + APK MCP bridging"))
                .put("resultType", "complete")
            // 保留 ping 兼容（2026-07-28 移除，但旧客户端仍可能发）
            "ping" -> JSONObject().put("ok", true).put("resultType", "complete")
            "resources/list" -> JSONObject().put("resources", JSONArray()).put("resultType", "complete").put("ttlMs", 60000).put("cacheScope", "public")
            "prompts/list" -> JSONObject().put("prompts", JSONArray()).put("resultType", "complete").put("ttlMs", 60000).put("cacheScope", "public")
            "tools/list" -> {
                val advertised = advertisedTools()
                JSONObject()
                .put("tools", advertised)
                .put("resultType", "complete")
                .put("ttlMs", 30000)
                .put("cacheScope", "public")
                .put("_meta", JSONObject()
                    .put("builtInToolsAlwaysAdvertised", advertisesFullCatalog())
                    .put("returnedCount", advertised.length())
                    .put("totalCatalogCount", ToolCatalog.ALL.size)
                    .put("leanTools", settingsRef.leanTools)
                    // lean 模式折叠掉的工具数必须说出来，否则客户端会以为能力缺失；
                    // taffy_tool_find 是这些工具的检索入口（永远出现在列表里）
                    .apply {
                        if (settingsRef.leanTools) {
                            put("hiddenByLean", ToolCatalog.ALL.count { it.meta.generic })
                        }
                        // 分类收窄同样要说清楚：否则客户端会以为那些工具不存在
                        val cats = settingsRef.toolAdvertiseCategories
                        val names = settingsRef.toolAdvertiseNames
                        val nameSet = ToolAdvertise.nameSet(names)
                        if (nameSet.isNotEmpty()) {
                            // 名字白名单优先于分类：这里必须报白名单口径，否则数字对不上
                            put("advertiseNames", JSONArray(nameSet.toList()))
                            put("hiddenByName", ToolCatalog.ALL.count {
                                it.meta.name !in nameSet && it.meta.cls != ToolClass.META
                            })
                        } else if (cats.isNotBlank()) {
                            val set = ToolAdvertise.catSet(cats)
                            put("advertiseCategories", JSONArray(set.toList()))
                            put("hiddenByCategory", ToolCatalog.ALL.count {
                                it.meta.category !in set && it.meta.cls != ToolClass.META
                            })
                        }
                    }
                    .put("toolUsageGuide", toolUsageGuideJson)
                    .put("hint", "IMPORTANT: taffy_so_open + analyze_* + edit_* + taffy_build_so are the built-in SO reverse engineering tools. Bridged APK tools are for APK-layer tasks only. Always route SO tasks to built-in tools. Unknown tool? Call taffy_tool_find with a keyword."))
            }
            "tools/call" -> callTool(params)
            else -> return jsonRpcError(id ?: JSONObject.NULL, -32601, "Method not found")
        }
        return JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result)
    }

    /**
     * 协议版本协商：返回此服务器支持的最高版本。
     * 服务器声明支持 2026-07-28，向下兼容所有已声明的旧协议客户端。
     */
    private fun negotiateProtocolVersion(clientRequested: String): String {
        if (clientRequested.isBlank()) return PROTOCOL_VERSION
        val supported = setOf(PROTOCOL_VERSION, "2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05")
        // 客户端请求的是我们支持的版本 → 接受；否则回退到最新支持版本（让客户端决定是否降级）
        return if (clientRequested in supported) clientRequested else PROTOCOL_VERSION
    }

    private fun jsonRpcError(id: Any?, code: Int, message: String): JSONObject = JSONObject()
        .put("jsonrpc", "2.0")
        .put("id", id ?: JSONObject.NULL)
        .put("error", JSONObject().put("code", code).put("message", message))

    // Sentinel meaning "this request was a notification; emit no JSON-RPC
    // response". Compared by identity (===). Never serialized to a client.
    private val NoResponse: JSONObject = JSONObject().put("__noResponse", true)

    // 内容全静态，但每个 tools/list 请求都重建一遍（十几条长文案的 JSON 拼装）；
    // 缓存成一个对象共享使用（只读，不会被下游修改）
    private val toolUsageGuideJson: JSONObject by lazy { toolUsageGuide() }

    private fun toolUsageGuide(): JSONObject = JSONObject()
        .put("so_analysis", "For SO/native library reverse engineering, use built-in tools: taffy_so_open -> analyze_* / edit_* -> taffy_build_so. Do NOT use bridged APK tools for SO tasks.")
        .put("apk_tasks", "Bridged APK tools (mt_apk_* or np_*) are only for APK-level operations such as APK opening, signing, smali, and AXML editing.")
        .put("deep_analysis", "For an AI-driven deep analysis of a SO: call taffy_analyze_guide (path or workspaceId) to receive a forensics guide tailored to the target, then follow its steps by calling taffy_analyze_functions/taffy_analyze_cfg/taffy_analyze_xrefs/taffy_search_strings/taffy_read_disasm/taffy_analyze_crypto/taffy_emulate_call as instructed and synthesize the report yourself. Set includeEvidence=true on taffy_analyze_guide to also get a full local evidence snapshot (ELF sections, functions, strings, crypto) without extra tool calls. taffy_analyze_guide itself performs NO AI inference — you are the reasoner.")
        .put("file_tools", "taffy_file is the general file & text gateway (action=list|read|write|search|replace|diff|dir_diff|rename|copy|delete|batch_rename) for reading/writing/editing/comparing/batch-renaming files on the device; useful to view or prepare analysis artifacts.")
        .put("archive_tools", "taffy_archive_list/taffy_archive_extract/taffy_archive_create/taffy_archive_add/taffy_archive_delete/taffy_archive_rename operate on ZIP/TAR/TAR.GZ archives: list, extract, create, or modify ZIP entries.")
        .put("arsc", "taffy_arsc_analyze parses Android binary resource tables (.arsc / resources.arsc, or extract from an APK) to enumerate packages/types/entries.")
        .put("workflow", "taffy_so_open (action=list) -> taffy_session_open -> analyze_*/edit_* -> taffy_build_so. Use bridged APK tools only for the outer APK layer.")
        .put("common_mistake", "Do not call bridged APK tools for SO analysis; use taffy_so_open.")

    private fun callTool(params: JSONObject): JSONObject {
        val name = params.str("name")
        val args = params.obj("arguments")
        return wrapToolResult(callToolWithPolicy(name, args))
    }

    private fun callToolWithPolicy(name: String, args: JSONObject): JSONObject {
        val settings = settingsRef
        // 禁用 / 破坏性拦截 / 限频 / 自身 artifact 守卫：与 taffy_script 脚本引擎共用同一套（见 ToolPolicy）
        ToolPolicy.precheck(context, name, args, "server")?.let { return it }
        val heavy = name in ToolCatalog.heavyNames
        val timeoutSec = settings.toolCallTimeoutSec.coerceIn(30, 7200)
        // 租约比调用超时多一点：超时后任务可能仍在后台跑完，租约留给它；
        // 真的永久阻塞（native 不返回）才由 HeavyGate 的看门狗回收。
        val heavyHandle = if (heavy) HeavyGate.tryAcquire((timeoutSec + 120L) * 1000L) else 0L
        if (heavy && heavyHandle == 0L) {
            val busy = err("SERVER_BUSY", "Another analysis task is running. Retry the same call shortly.")
            busy.getJSONObject("error").put("retrySameArguments", true).put("retryAfterMillis", 750)
            busy.put("nextActions", JSONArray(listOf("Retry the exact same tool call after a short delay.")))
            return busy
        }
        // 重入：工具 worker 自己又会调 callToolWithPolicy（taffy_unified / taffy_meta_info batch）。
        // 向同一个池 submit 再 future.get() 会自己锁死自己：LinkedBlockingQueue 未满时线程池只保持
        // corePoolSize(8) 个线程，8 个并发嵌套调用就能让所有 core 线程阻塞在自己的嵌套任务上，
        // 队列里的嵌套任务永远没线程执行 → 整个服务卡到超时（默认 600s）。
        // 已在工具 worker 线程上时直接同步执行，许可/统计语义与异步分支一致。
        if (Thread.currentThread().name.startsWith(TOOL_WORKER_NAME)) {
            val startedAt = System.currentTimeMillis()
            var failed = true
            return try {
                val r = callToolPayload(name, args)
                failed = r.has("error")
                r
            } finally {
                ToolPerf.record(name, System.currentTimeMillis() - startedAt, failed)
                if (heavy) HeavyGate.release(heavyHandle)
            }
        }
        // 服务级调用超时：卡死的工具不再永久占用工作线程（超时后底层线程被
        // interrupt 标记，IO 收尾可能仍在后台进行，结果丢弃）。
        //
        // 关键修复：heavy 许可由任务自身在“真正结束”后释放，而不是调用方 try/finally。
        // future.cancel(true) 打断不了 native 调用；若调用方一超时就释放许可，
        // 另一个 heavy 工具会立刻进来并发操作同一引擎/文件，造成状态竞争。
        val worker = java.util.concurrent.Callable {
            val startedAt = System.currentTimeMillis()
            var failed = true
            try {
                val r = callToolPayload(name, args)
                failed = r.has("error")
                r
            } finally {
                // 只统计真正执行的时间（不含排队、限流、超时等待）
                ToolPerf.record(name, System.currentTimeMillis() - startedAt, failed)
                if (heavy) HeavyGate.release(heavyHandle)
            }
        }
        val future = try {
            toolExecutor.submit(worker)
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            if (heavy) HeavyGate.release(heavyHandle)
            AppLog.w("Tool $name rejected: tool executor saturated")
            return err("SERVER_BUSY", "Server is saturated; tool '$name' was rejected. Retry shortly.")
        }
        return try {
            future.get(timeoutSec.toLong(), TimeUnit.SECONDS)
        } catch (e: java.util.concurrent.TimeoutException) {
            future.cancel(true)
            AppLog.w("Tool $name timed out after ${timeoutSec}s; detached (heavy gate held until it really finishes)")
            err("TOOL_TIMEOUT", "Tool '$name' exceeded ${timeoutSec}s and was detached. It may still be running in the background; check stats/logs for its outcome.", "tool", name, "timeoutSec" to timeoutSec)
        } catch (e: java.util.concurrent.ExecutionException) {
            val cause = e.cause ?: e
            AppLog.e("Tool $name threw an unexpected error", cause)
            err("TOOL_ERROR", "Tool '$name' failed unexpectedly: ${cause.message}", "tool", name)
        } catch (e: InterruptedException) {
            // 服务端线程被中断（stop()/进程收尾）时原来直接把 InterruptedException 抛给 Ktor，
            // 客户端拿到的是连接中断而不是结构化错误；并且中断标志被吞掉。
            Thread.currentThread().interrupt()
            future.cancel(true)
            err("TOOL_INTERRUPTED", "Tool '$name' was interrupted; the server may be shutting down.", "tool", name)
        }
    }

    private fun isToolDisabled(settings: SettingsStore, name: String): Boolean =
        name in parseDisabledTools(settings)

    /** 解析一次 disabledTools；空串返回空集合（与服务端判定口径完全一致）。 */
    private fun parseDisabledTools(settings: SettingsStore): Set<String> {
        val raw = settings.disabledTools
        if (raw.isBlank()) return emptySet()
        return raw.split(',').map(String::trim).filter(String::isNotBlank).toSet()
    }

    private fun toolsCount(): JSONObject {
        val settings = settingsRef
        val total = ToolCatalog.ALL.size
        val advertised = advertisedTools()
        val advertisedCount = advertised.length()
        val perCategory = JSONObject()
        ToolCatalog.categoryDescriptions(false).forEach { (cat, _) ->
            perCategory.put(cat, JSONObject()
                .put("total", ToolCatalog.ALL.count { it.meta.category == cat })
                .put("advertised", advertisedCountOf(advertised, cat)))
        }
        val apkPrefixes = apkBridge.allPrefixes().toSet()
        val apkBridged = (0 until advertised.length()).count {
            val name = advertised.getJSONObject(it).optString("name")
            apkPrefixes.any { name.startsWith(it) }
        }
        return ok(JSONObject()
            .put("totalCatalogCount", total)
            .put("advertisedCount", advertisedCount)
            .put("builtInToolsAlwaysAdvertised", advertisesFullCatalog())
            .put("apkBridgeAutoCompaction", true)
            .put("apkBridgedAdvertised", apkBridged)
            .put("perCategory", perCategory)
            .put("hint", "Use taffy_meta_info (action=tools/describe) to fetch schemas for tools not in the advertised list."))
    }

    private fun advertisedCountOf(arr: JSONArray, category: String): Int {
        var count = 0
        val apkPrefixes = apkBridge.allPrefixes()
        for (i in 0 until arr.length()) {
            val name = arr.getJSONObject(i).optString("name")
            if (ToolCatalog.categoryOf(name) == category || (category == "apk-bridge" && apkPrefixes.any { name.startsWith(it) })) count++
        }
        return count
    }

    private fun batchTool(args: JSONObject): JSONObject {
        return BatchExecutor(
            executeTool = ::callToolWithPolicy,
            ensureSnapshot = ::ensureBatchSnapshot,
            rollbackSnapshots = ::rollbackBatchSnapshots,
        releaseSnapshots = ::releaseBatchSnapshots,
        ).execute(args)
    }

    private fun ensureBatchSnapshot(args: JSONObject, snapshots: MutableMap<String, String>): JSONObject? {
        val workspaceId = args.optString("workspaceId")
        val editSessionId = args.optString("editSessionId")
        if (workspaceId.isBlank() || editSessionId.isBlank()) return null
        val key = "$workspaceId::$editSessionId"
        if (snapshots.containsKey(key)) return null
        val result = EngineProvider.get(context).editSnapshot(workspaceId, editSessionId, "batch-transaction-${System.currentTimeMillis()}")
        if (!result.optBoolean("ok", false)) return result
        snapshots[key] = result.getString("snapshotId")
        return null
    }

    private fun rollbackBatchSnapshots(snapshots: Map<String, String>): JSONArray {
        val out = JSONArray()
        val engine = EngineProvider.get(context)
        for ((key, snapshotId) in snapshots.entries.toList().asReversed()) {
            val parts = key.split("::", limit = 2)
            val workspaceId = parts.getOrNull(0).orEmpty()
            val editSessionId = parts.getOrNull(1).orEmpty()
            val result = engine.editRollbackById(workspaceId, editSessionId, snapshotId)
            out.put(JSONObject().put("workspaceId", workspaceId).put("editSessionId", editSessionId).put("result", result))
        }
        return out
    }

    private fun releaseBatchSnapshots(snapshots: Map<String, String>) {
        val engine = EngineProvider.get(context)
        snapshots.forEach { (key, snapshotId) ->
            val parts = key.split("::", limit = 2)
            if (parts.size == 2) engine.editDropSnapshotById(parts[0], parts[1], snapshotId)
        }
    }

    private fun callToolPayload(name: String, args: JSONObject): JSONObject {
        // 设置里禁用过的工具：连调用也拒绝（客户端可能缓存着旧的 tools/list 列表，
        // 只从列表里隐藏是不够的）。taffy_unified 的目标工具在递归调用时同样会被拦。
        if (isToolDisabled(settingsRef, name)) {
            return err(
                "TOOL_DISABLED",
                "tool '$name' is disabled in Settings → 编辑校验与审计 → 禁用工具",
            )
        }
        // 统一工具模式分发：taffy_unified 按 tool 参数路由到目标工具（内置或桥接）
        if (name == UNIFIED_TOOL) return handleUnifiedCall(args)
        val native = EngineProvider.get(context)
        val settings = settingsRef
        // 统一工作区路径预检：未开隧道时路径限制在设置页服务配置的工作目录，
        // 开隧道后放行 /sdcard 与 /storage/emulated/0。越界直接返回 PATH_OUTSIDE_WORKSPACE。
        val baseDir = WorkspacePolicy.workDirPath(context)
        WorkspacePolicy.validateArgs(context, args, baseDir)?.let { return it }
        ToolStats.setEnabled(settings.collectToolStats)
        ToolStats.setPersistEnabled(settings.toolStatsPersist)
        val started = System.nanoTime()
        val ctx = HookedContext(
            context = context,
            settings = settings,
            engine = native,
            binaryEngine = runCatching { EngineProvider.getBinaryEngine(context) }.getOrNull(),
            healthHook = { health() },
            // 带 recent：客户端排查「我调了但失败了」时，聚合统计之外还能看到最近 20 条
            statsHook = { ToolStats.snapshot(includeRecent = true) },
            resetStatsHook = { ToolStats.reset() },
            toolsCountHook = { toolsCount() },
            helpHook = { help() },
            listToolsHook = { cat, q -> listTools(cat, q) },
            describeToolsHook = { names -> describeTools(names) },
            workflowsHook = { workflows() },
            suggestHook = { args -> suggestions(args) },
            errorsHook = { errorCatalog() },
            reportHook = { args -> EngineProvider.get(context).analysisReport(args.str("workspaceId"), args.str("editSessionId"), args.bool("writeToFile", true)) },
            capabilitiesHook = { ok(EngineProvider.get(context).capabilityRegistry()) },
            batchHook = { batchArgs -> batchTool(batchArgs) },
            continueHook = { cursor -> native.continuePage(cursor) },
            sysStatusHook = { probe -> sysStatus(probe) },
            tunnelStatusHook = { ok(tunnel.snapshotJson()) },
            tunnelStatsHook = { reset -> if (reset) tunnel.resetTunnelStats(); ok(tunnel.tunnelStats()) },
            tunnelStartHook = { mode, port, token, publicUrl ->
                val resolvedMode = if (mode == "named") CloudflareTunnelManager.Mode.NAMED else CloudflareTunnelManager.Mode.QUICK
                val targetPort = if (port > 0) port else settings.tunnelTargetPort
                val tok = if (token.isNotBlank()) token else settings.tunnelNamedToken
                if (resolvedMode == CloudflareTunnelManager.Mode.NAMED && !publicUrl.isNullOrBlank()) {
                    settings.tunnelNamedPublicUrl = publicUrl
                }
                val ts = tunnel.start(targetPort, resolvedMode, tok)
                ok(tunnel.snapshotJson().put("message", ts.message).put("publicUrl", ts.publicUrl ?: JSONObject.NULL))
            },
            tunnelStopHook = { tunnel.stop(); ok(JSONObject().put("stopped", true)) },
            apkStatusHook = { probe -> if (probe) apkBridge.probe(); ok(apkBridge.snapshotJson()) },
            apkProbeHook = { val st = apkBridge.probe(); ok(apkBridge.snapshotJson().put("tools", JSONArray().apply { st.tools.forEach { put(it.name) } })) },
            apkPingHook = { apkBridge.ping(); ok(apkBridge.snapshotJson()) },
        )
        val handler = ToolCatalog.byName[name]
        val payload = if (handler != null) {
            handler.handle(ctx, args)
        } else if (apkBridge.isBridgedTool(name)) {
            apkBridge.callTool(name, args)
        } else {
            // 打错名字是最常见的失败：给候选名 + 检索入口，一次失败即可自愈
            ToolNameSuggestion.notFound(name)
        }
        val elapsedMicros = (System.nanoTime() - started) / 1000
        val isOk = payload.optBoolean("ok", true) && !payload.has("error")
        val errMsg = payload.optJSONObject("error")?.optString("message").orEmpty()
        ToolStats.record(
            name,
            isOk,
            elapsedMicros,
            errMsg,
            args.keys().asSequence().joinToString(","),
            com.soreverse.mcp.core.ArgSummary.of(args),
        )
        AppLog.i("Tool call $name -> ok=$isOk (${elapsedMicros / 1000.0}ms)")
        return payload
    }

    /** 统一工具模式：把 taffy_unified 的调用按 tool 参数分发到目标工具（内置或桥接）。 */
    private fun handleUnifiedCall(args: JSONObject): JSONObject {
        val tool = args.optString("tool").trim()
        if (tool.isBlank()) {
            return err("MISSING_TOOL", "taffy_unified requires 'tool' (the actual tool name, e.g. taffy_so_open or MCP2_read_file).")
        }
        if (tool == UNIFIED_TOOL) {
            return err("INVALID_TOOL", "taffy_unified cannot call itself; pass a real tool name in 'tool'.")
        }
        val toolArgs = args.optJSONObject("arguments") ?: JSONObject()
        return callToolWithPolicy(tool, toolArgs)
    }

    private fun wrapToolResult(payload: JSONObject): JSONObject {
        val settings = settingsRef
        // `JSONObject.toString()` 不转义 `/`，只有极少数字符串里出现字面 `\/`；
        // 先判再说：几 MB 的日志/反汇编结果没必要为一次无命中 replace 再复制一遍。
        val rawText = payload.toString()
        val payloadText = if (rawText.contains("\\/")) rawText.replace("\\/", "/") else rawText
        val cap = settings.toolResultMaxChars
        val rendered = if (cap > 0 && payloadText.length > cap) {
            // 大工具输出「落盘 + 预览 + 路径」（借鉴太墟的做法）：
            // 旧实现直接返回 RESULT_TRUNCATED 错误，调用方除了前 cap 个字符什么都拿不到；
            // 现在把完整结果写到 filesDir/tool-results/ 并回传 savedTo，
            // 客户端可用 taffy_file(action=read, path=...) 按需读取全文。
            val savedPath = runCatching { spillToolResult(payloadText) }.getOrNull()
            JSONObject()
                .put("ok", true)
                .put("truncated", true)
                .put("reason", "tool result exceeds " + cap + " chars; full payload spilled to disk")
                .put("originalLength", payloadText.length)
                .put("shownLength", cap)
                .put("savedTo", savedPath ?: JSONObject.NULL)
                .put(
                    "readHint",
                    if (savedPath != null) "完整结果已落盘：用 taffy_file（action=read）传入 path=" + savedPath + " 读取；也可缩小查询范围（limit/offset/filter）"
                    else "落盘失败，仅返回预览",
                )
                .put("preview", safeTake(payloadText, cap))
                .toString()
        } else payloadText
        return JSONObject()
            .put("isError", (!payload.optBoolean("ok", true)) || payload.has("error"))
            .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", rendered)))
    }

    /**
     * 把超限的元数据响应裁剪到 [cap] 字符以内，同时保持协议形状。
     *
     * 对 `tools/list` 只减工具条数（保留 tools 数组与 _meta），并写明 truncated/returnedCount/
     * totalCatalogCount，客户端仍能拿到一个可用（但被说明过）的目录；其余元数据方法退化为
     * 一个结构合法的空结果，而不是丢一个 content 文案过去。
     */
    private fun shrinkMetaResponse(response: Any, cap: Int): String {
        val arr = response as? JSONArray
        if (arr != null) {
            // batch：逐个裁剪，保持数组形状
            val out = JSONArray()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                out.put(shrinkOneMeta(item, cap / maxOf(arr.length(), 1)))
            }
            val text = out.toString()
            return if (text.length <= cap) text else JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", JSONObject.NULL)
                .put("error", JSONObject().put("code", -32603)
                    .put("message", "metadata response too large after shrink ($cap chars)"))
                .toString()
        }
        val obj = response as? JSONObject ?: return response.toString().take(cap)
        return shrinkOneMeta(obj, cap).toString()
    }

    private fun shrinkOneMeta(obj: JSONObject, cap: Int): JSONObject {
        val result = obj.optJSONObject("result")
            ?: return JSONObject().put("jsonrpc", "2.0").put("id", obj.opt("id") ?: JSONObject.NULL)
                .put("error", JSONObject().put("code", -32603).put("message", "metadata response missing result"))
        val tools = result.optJSONArray("tools")
        if (tools == null) {
            // 非 tools/list 的元数据（initialize / server.discover ...）：保留骨架，剥掉大字段
            val slim = JSONObject()
            for (key in result.keys()) {
                val value = result.opt(key)
                val rendered = value?.toString().orEmpty()
                if (rendered.length > 20_000) continue
                slim.put(key, value)
            }
            return JSONObject().put("jsonrpc", "2.0").put("id", obj.opt("id") ?: JSONObject.NULL).put("result", slim)
        }
        // tools/list：按条数二分裁剪，直到落到额度内
        val total = tools.length()
        var keep = total
        fun build(n: Int): JSONObject {
            val kept = JSONArray()
            for (i in 0 until n) tools.optJSONObject(i)?.let { kept.put(it) }
            // 逐 key 浅拷贝 _meta：不用 JSONObject(String) 构造，避免 org.json 实现差异
            val meta = JSONObject()
            result.optJSONObject("_meta")?.let { src ->
                for (key in src.keys()) meta.put(key, src.opt(key))
            }
            meta.put("truncated", n < total)
            meta.put("returnedCount", n)
            meta.put("totalCatalogCount", total)
            if (n < total) {
                meta.put(
                    "hint",
                    "响应超出元数据额度，tools/list 只返回前 " + n + " / " + total +
                        " 个工具。用 taffy_meta_info action=tools 或 action=describe 按名取单个工具的 schema。"
                )
            }
            val slim = JSONObject()
            for (key in result.keys()) {
                if (key == "tools" || key == "_meta") continue
                slim.put(key, result.opt(key))
            }
            slim.put("tools", kept)
            slim.put("_meta", meta)
            return JSONObject().put("jsonrpc", "2.0").put("id", obj.opt("id") ?: JSONObject.NULL).put("result", slim)
        }
        var out = build(keep)
        while (out.toString().length > cap && keep > 8) {
            keep = maxOf(8, keep / 2)
            out = build(keep)
        }
        return out
    }

    /** 把超大的工具结果落盘，返回绝对路径（保留最近 20 份，避免无限增长）。 */
    private fun spillToolResult(text: String): String {
        val dir = java.io.File(context.filesDir, "tool-results").apply { mkdirs() }
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(20)?.forEach { it.delete() }
        // 文件名只用毫秒时间戳会撞：MCP 允许并发调用非 heavy 工具，同一毫秒落盘两个大结果时
        // 后写的会把前一个直接覆盖（客户端拿到的 savedTo 指向别人的内容）。加 nanoTime 区分，
        // 并且用原子写 —— 客户端可能在我们写完之前就按路径去读。
        val f = java.io.File(dir, "result-" + System.currentTimeMillis() + "-" + System.nanoTime() + ".json")
        if (!com.soreverse.mcp.core.AtomicWrite.text(f, text)) f.writeText(text)
        return f.absolutePath
    }

    private fun io.ktor.server.application.ApplicationCall.authorized(): Boolean {
        val settings = settingsRef
        if (!settings.authEnabled) return true
        val token = settings.accessToken
        // fail-closed：开了鉴权却没有可用 token 属于异常态，此时放行等于完全无保护。
        if (token.isBlank()) return false
        // 优先检查 Authorization: Bearer <token> 头部（最安全）
        val auth = request.header("Authorization").orEmpty()
        val bearer = auth.removePrefix("Bearer").trim()
        if (constantTimeEquals(bearer, token)) return true
        // 兼容回退: 部分 MCP 客户端（如 Kotlin SDK）通过 URL 查询参数传递 token。
        // 应用自身生成的 MCP URL 也包含 ?token=xxx，若不接受会导致客户端无法鉴权。
        // 对于本地/局域网场景，URL token 泄露风险可接受；公网暴露场景建议仅用 Bearer。
        val queryToken = request.queryParameters["token"].orEmpty()
        if (queryToken.isNotBlank() && constantTimeEquals(queryToken, token)) return true
        return false
    }

    private fun constantTimeEquals(candidate: String, secret: String): Boolean = tokenConstantTimeEquals(candidate, secret)

    // ── DNS-rebinding / 浏览器跨源闸门（上游 SOMCP 1.0.22 / PR #130-#131 借鉴）──────
    // MCP 端点是局域网明文 HTTP，「只听局域网」在恶意页面把这个主机名 rebind 到本机后
    // 即告失效。请求必须携带 IP 字面量 / localhost / 本服务当前隧道主机名的 Host；
    // 浏览器必带的 Origin/Referer 必须与 Host 一致（桌面 MCP 客户端不发 Origin）。
    private fun ApplicationCall.hostTrusted(): Boolean {
        val hostname = hostHeaderName(request.header("Host").orEmpty()) ?: return false
        if (hostname != "localhost" && !isIpLiteralHostname(hostname) && hostname !in tunnelPublicHosts()) return false
        request.header("Origin")?.let { if (uriHostOrNull(it) != hostname) return false }
        request.header("Referer")?.let { if (uriHostOrNull(it) != hostname) return false }
        return true
    }

    /** 返回 true 表示已拒绝并写好响应，调用方应立即 return。 */
    private suspend fun ApplicationCall.rejectUntrustedOrigin(): Boolean {
        if (hostTrusted()) return false
        AppLog.w("Rejected request with untrusted Host/Origin: ${request.header("Host")}")
        respondText(
            JSONObject().put(
                "error",
                JSONObject().put("code", "FORBIDDEN_ORIGIN").put(
                    "message",
                    "Forbidden: Host/Origin is not localhost, a direct IP, or this server's tunnel hostname (DNS rebinding protection)."
                )
            ).toString(),
            ContentType.Application.Json,
            status = HttpStatusCode.Forbidden
        )
        return true
    }

    private fun hostHeaderName(hostHeader: String): String? {
        val h = hostHeader.trim().lowercase()
        if (h.isEmpty()) return null
        if (h.startsWith('[')) {
            val end = h.indexOf(']')
            if (end < 0) return null
            return h.substring(1, end).ifEmpty { null }
        }
        return h.substringBefore(':').ifEmpty { null }
    }

    private fun isIpLiteralHostname(name: String): Boolean {
        if (name.contains(':')) return true // 已去括号的 IPv6 字面量
        val parts = name.split('.')
        if (parts.size != 4) return false
        return parts.all { it.length <= 3 && it.toIntOrNull()?.let { n -> n in 0..255 } == true }
    }

    private fun uriHostOrNull(raw: String): String? = runCatching { java.net.URI(raw).host?.lowercase() }.getOrNull()

    private fun tunnelPublicHosts(): Set<String> {
        val out = mutableSetOf<String>()
        tunnel.status().publicUrl?.let { uriHostOrNull(it)?.let(out::add) }
        uriHostOrNull(settingsRef.tunnelNamedPublicUrl)?.let(out::add)
        return out
    }

    /** tools/list 是否真的在广告完整内置目录（既无 lean 过滤也无策略禁用）。 */
    private fun advertisesFullCatalog(): Boolean {
        val settings = settingsRef
        // 四个收窄开关任一开启，广告的就不是「全量目录」，不能对外声称 full catalog
        // 虚拟屏总开关关闭时 taffy_vdisplay 被 ToolAdvertise.effectiveDisabled 额外隐藏（不写进
        // disabledTools），tools/list 少一个 → 不能再声称「完整目录」，否则 _meta.fullToolCount 对不上。
        return !settings.leanTools &&
            settings.disabledTools.isBlank() &&
            settings.toolAdvertiseCategories.isBlank() &&
            settings.toolAdvertiseNames.isBlank() &&
            settings.virtualDisplayEnabled
    }

    private fun authError(): JSONObject =
        JSONObject().put("jsonrpc", "2.0").put("id", JSONObject.NULL).put("error", JSONObject().put("code", -32001).put("message", "Unauthorized: missing or invalid Taffy token"))

    private fun requestTooLarge(maxBytes: Int): JSONObject =
        JSONObject().put("jsonrpc", "2.0").put("id", JSONObject.NULL).put("error", JSONObject().put("code", -32602).put("message", "Request body is larger than configured Taffy limit").put("data", JSONObject().put("maxBytes", maxBytes)))

    /**
     * Full tools/list payload built from `ToolCatalog.ALL`. Each entry's
     * input schema is built lazily via `ToolCatalog.toolDescriptor` from the
     * inline `SchemaBuilder` DSL in the catalog, eliminating the historical
     * duplication between this server's `tools()` literal and the catalog
     * metadata. APK-merged tools are appended when the bridge is configured.
     */
    // tools/list 每次都要为 160+ 工具重建整套 schema JSONObject。配置不变时结果完全一致，
    // 缓存整份数组：key 覆盖所有会影响输出的开关，以及桥接工具清单（增/删会改 hashCode）。
    // key + value 合成一个 @Volatile 元组原子发布：原来两个字段分开写，读端可能拿「新 key + 旧 value」
    // 命中，把上一份配置的工具目录返回给刚改过设置的新请求。
    @Volatile private var toolsCache: Pair<String, JSONArray>? = null

    private fun tools(): JSONArray {
        val settings = settingsRef
        val includeCategory = settings.includeCategoryInSchema
        val lean = settings.leanTools
        val mergedHash = apkBridge.mergedSignature()
        val advCats = settings.toolAdvertiseCategories
        // 禁用的工具有变化时缓存必须失效，否则客户端继续看到旧列表
        val advNames = settings.toolAdvertiseNames
        val key = "$includeCategory|$lean|${settings.apkMcpMergeTools}|${settings.apkMcpAutoProbe}|$mergedHash|${settings.disabledTools}|${settings.virtualDisplayEnabled}|$advCats|$advNames"
        toolsCache?.takeIf { it.first == key }?.second?.let { return it }
        val out = JSONArray()
        // 禁用集合只算一次：原来每个工具都 split 一遍 disabledTools（143 次字符串切分/分配），
        // 缓存未命中的首个 tools/list 请求会把这段白开销乘上工具总数。
        val disabled = ToolAdvertise.effectiveDisabled(parseDisabledTools(settings), settings.virtualDisplayEnabled)
        val advCatSet = ToolAdvertise.catSet(advCats)
        val advNameSet = ToolAdvertise.nameSet(settings.toolAdvertiseNames)
        ToolCatalog.ALL.forEach { handler ->
            // 收窄/lean/禁用只有一个判定处（ToolAdvertise）：设置页的「客户端可见 N」、
            // 工具检索的 advertised 标注、统一模式的清单都调它，避免四处规则漂移。
            if (!ToolAdvertise.isAdvertised(handler, advCatSet, advNameSet, lean, disabled)) return@forEach
            out.put(ToolCatalog.toolDescriptor(handler, includeCategory, leanDesc = lean))
        }
        // 收窄到「不含 apk」的分类、或精确点名白名单时，桥接的 APK 工具不该继续出现
        val bridgeAllowed = ToolAdvertise.bridgeAllowed(advCatSet, advNameSet)
        if (settings.apkMcpMergeTools && bridgeAllowed) {
            val merged = apkBridge.mergedTools()
            // If no cached tools, try probing
            val toolsToShow = if (merged.isNotEmpty()) merged
                else if (settings.apkMcpAutoProbe) apkBridge.probe().let { apkBridge.mergedTools() }
                else emptyList()
            toolsToShow.forEach { td ->
                if (td.name in disabled) return@forEach
                val schema = td.inputSchema ?: JSONObject().put("type", "object").put("properties", JSONObject())
                val obj = JSONObject()
                    .put("name", td.name)
                    .put("description", "[APK ONLY — NOT for SO/native files] ${td.description ?: td.title ?: "APK MCP tool"} Use taffy_so_open + analyze_* + edit_* for SO file tasks.")
                    .put("inputSchema", schema)
                if (includeCategory) obj.put("category", "apk-bridge")
                if (td.outputSchema != null) obj.put("outputSchema", td.outputSchema)
                out.put(obj)
            }
        }
        toolsCache = key to out
        return out
    }

    private fun health(): JSONObject = ok(JSONObject()
        .put("status", "ok")
        .put("server", "niehe")
        .put("runtime", runtimeInfo())
        .put("toolCount", advertisedTools().length())
        .put("totalCatalogCount", ToolCatalog.ALL.size)
        .put("builtInToolsAlwaysAdvertised", advertisesFullCatalog())
        .put("collectToolStats", settingsRef.collectToolStats)
        .put("uptimeMillis", System.currentTimeMillis() - startedAt)
        .put("nativeBackends", nativeBackendStatus())
        // heavy 闸门状态：poisoned=true 表示有 native 任务租约超期被回收（可能仍在后台跑），
        // 此时重工具仍可用但建议重启引擎，避免与僵尸任务并发操作同一引擎/文件。
        .put("heavy", HeavyGate.stats())
        // 最慢的三个工具直接摆在这里：/health 是排障第一站，不该还要再调一次工具
        .put("slowestTools", ToolPerf.snapshot(3))
        .put("hint", "Call taffy_meta_info (action=stats) for per-tool call counts and latency. Call taffy_system_control (action=status) to check SO+APK combo, tunnel state, and native backend status."))

    private fun nativeBackendStatus(): JSONObject {
        val rizin = NativeEngine.active()
        val nativeEngine = com.soreverse.mcp.core.EngineProvider.get(context)
        val lief = nativeEngine.lief
        val settings = settingsRef
        return JSONObject()
            .put("rizin", JSONObject().put("available", rizin.available()).put("loadStatus", rizin.loadStatus()))
            .put("lief", JSONObject().put("available", lief.available()).put("loadStatus", lief.loadStatus()))
            .put("emulation", nativeEngine.emulationStatus().put("enabled", settings.emulationEnabled))
    }

    private fun sysStatus(probe: Boolean): JSONObject {
        if (probe) apkBridge.probe()
        val s = settingsRef
        val snapshot = apkBridge.snapshotJson()
        val onlineBridges = snapshot.optJSONArray("bridges")
        val onlineBridgeCount = snapshot.optInt("onlineCount")
        val onlinePrefixes = apkBridge.allPrefixes()
        val integrationOnline = onlinePrefixes.isNotEmpty()
        val integrationHint = when {
            onlineBridgeCount == 0 -> "APK MCP is offline. Install MT Manager or NP Manager, enable the APK MCP feature, keep it running in background, then set its /mcp URL in settings and call taffy_system_control (action=apk_probe)."
            onlineBridgeCount == 1 -> {
                val prefix = apkBridge.bridgedPrefix()
                val label = ApkMcpBridge.prefixLabel(prefix)
                if (prefix == ApkMcpBridge.MT_PREFIX)
                    "MT Manager APK MCP is online. Use MT Manager's mt_apk_* capabilities for APK open / smali+axml edit / signed APK build, and use this app as the SO assistant for taffy_so_open/analyze_*/edit_* on embedded lib/*/*.so. Workflow: mt_apk_open -> mt_apk_list (lib/<abi>) -> taffy_so_open -> analyze_*/edit_* -> taffy_build_so."
                else
                    "$label APK MCP is online. Use ${prefix}* capabilities for APK open / smali+axml edit / signed APK build, and use this app as the SO assistant for taffy_so_open/analyze_*/edit_* on embedded lib/*/*.so. Workflow: ${prefix}open -> ${prefix}list (lib/<abi>) -> taffy_so_open -> analyze_*/edit_* -> taffy_build_so."
            }
            else -> {
                val labels = onlinePrefixes.joinToString(" + ") { ApkMcpBridge.prefixLabel(it) }
                val workflowLines = onlinePrefixes.map { p ->
                    val label = ApkMcpBridge.prefixLabel(p)
                    "  $label (${p}*): ${p}open -> ${p}list (lib/<abi>) -> taffy_so_open -> analyze_*/edit_* -> taffy_build_so"
                }.joinToString("\n")
                "$onlineBridgeCount APK MCP bridges online ($labels). Each bridge exposes its own tool prefix and routes independently. Use the right tool prefix for each APK. Workflows:\n$workflowLines"
            }
        }
        return ok(JSONObject()
            .put("soMcp", JSONObject().put("running", engine != null).put("host", host).put("port", port))
            .put("runtime", runtimeInfo())
            .put("nativeBackends", nativeBackendStatus())
            .put("apkMcp", snapshot)
            .put("tunnel", tunnel.snapshotJson())
            .put("workspace", JSONObject()
                .put("tunnelActive", WorkspacePolicy.isTunnelActive(context))
                .put("workDirPath", WorkspacePolicy.workDirPath(context))
                .put("allowedRoots", JSONArray(WorkspacePolicy.allowedRoots(context)))
                .put("fullStorageAccessGranted", StoragePermissionHelper.hasAllFilesAccess(context)))
            .put("integration", JSONObject()
                .put("online", integrationOnline)
                .put("onlineCount", onlineBridgeCount)
                .put("prefixes", JSONArray(onlinePrefixes))
                .put("labels", JSONArray(onlinePrefixes.map { ApkMcpBridge.prefixLabel(it) }))
                .put("apkMcpUrl", s.apkMcpUrl)
                .put("hint", integrationHint))
            .put("cloudflaredAvailable", tunnel.binary()?.exists() == true)
        )
    }

    private fun runtimeInfo(): JSONObject {
        val pkg = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        val appInfo = context.applicationInfo
        val nativeDir = appInfo.nativeLibraryDir.orEmpty()
        val rz = File(nativeDir, "librz_native.so")
        val cxx = File(nativeDir, "libc++_shared.so")
        return JSONObject()
            .put("packageName", context.packageName)
            .put("versionName", pkg?.versionName ?: "")
            .put("versionCode", if (android.os.Build.VERSION.SDK_INT >= 28) pkg?.longVersionCode ?: 0L else @Suppress("DEPRECATION") (pkg?.versionCode?.toLong() ?: 0L))
            .put("supportedAbis", JSONArray(android.os.Build.SUPPORTED_ABIS.toList()))
            .put("nativeLibraryDir", nativeDir)
            .put("librzNative", nativeFileInfo(rz))
            .put("libcxxShared", nativeFileInfo(cxx))
    }

    private fun nativeFileInfo(file: File): JSONObject = JSONObject()
        .put("exists", file.exists())
        .put("path", file.absolutePath)
        .put("sizeBytes", if (file.exists()) file.length() else 0L)
        .put("lastModified", if (file.exists()) file.lastModified() else 0L)
        .put("sha256_16", if (file.exists()) sha256Prefix(file, 16) else "")

    private fun sha256Prefix(file: File, chars: Int): String = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                md.update(buffer, 0, read)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }.take(chars.coerceIn(1, 64))
    }.getOrDefault("")

    private fun help(): JSONObject {
        val settings = settingsRef
        val catMap = JSONObject()
        ToolCatalog.categoryDescriptions(false).forEach { (cat, desc) ->
            val toolsInCat = ToolCatalog.ALL.filter { it.meta.category == cat }
            val names = JSONArray()
            toolsInCat.forEach { e ->
                val entry = JSONObject()
                    .put("name", e.meta.name)
                    .put("cls", e.meta.cls.name.lowercase())
                    .put("advertised", true)
                if (e.meta.heavy) entry.put("heavy", true)
                names.put(entry)
            }
            catMap.put(cat, JSONObject().put("description", desc).put("tools", names))
        }
        if (settings.apkMcpMergeTools && apkBridge.state().online) {
            val apkNames = JSONArray()
            apkBridge.mergedTools().forEach {
                apkNames.put(JSONObject().put("name", it.name).put("cls", "apk").put("advertised", true))
            }
            catMap.put("apk-bridge", JSONObject()
                .put("description", "Bridged APK MCP tools (${bridgeLabel()}) — ONLY for APK-layer tasks, NOT for SO/native files")
                .put("tools", apkNames))
        }
        return JSONObject()
            .put("usage", "Use taffy_so_open (action=list to discover), then read/analyze tools with the returned workspaceId. Pass pagination.nextCursor to taffy_meta_info (action=continue) when hasMore=true.")
            .put("toolRouting", JSONObject()
                .put("rule", "IMPORTANT: Route SO/native library tasks to built-in tools. ONLY route APK-layer tasks to bridged tools.")
                .put("use_so_open_for", JSONArray(listOf("Open SO files", "List available SO files", "Download SO from URL", "Any .so/ELF file task")))
                .put("use_bridged_tools_only_for", JSONArray(listOf("Open APK packages", "List lib/ directories inside APK", "Smali/AXML editing", "Signed APK build")))
                .put("never_do", JSONArray(listOf("Use bridged APK tools to open SO files", "Use bridged tools to list SO files", "Use bridged APK tools for anything related to .so/.elf files")))
                .put("workflow", "taffy_so_open (action=list) -> analyze_*/edit_* -> taffy_build_so [for SO tasks]\nsystem_control (action=apk_probe) -> ${apkBridge.bridgedPrefix()}open -> ${apkBridge.bridgedPrefix()}list -> ... -> ${apkBridge.bridgedPrefix()}build [for APK tasks]"))
            .put("auth", "If token auth is enabled, send Authorization: Bearer <token> header. URL query parameter ?token=xxx is also accepted for client compatibility.")
            .put("exposure", JSONObject()
                .put("builtInToolsAlwaysAdvertised", advertisesFullCatalog())
                .put("advertisedCount", advertisedTools().length())
                .put("totalCatalogCount", ToolCatalog.ALL.size)
                .put("discoveryHint", "tools/list advertises the complete built-in catalog; taffy_meta_info action=describe/tools remains available for focused schemas and search."))
            .put("categories", catMap)
            .put("workflows", JSONArray()
                .put(JSONObject().put("name", "standard patch").put("steps", listOf("taffy_so_open (action=list first)", "taffy_session_open", "taffy_edit_asm (dryRun=true first)", "taffy_session_history (action=check)", "taffy_build_so")))
                .put(JSONObject().put("name", "safe patch with rollback").put("steps", listOf("taffy_so_open", "taffy_session_history (action=snapshot)", "taffy_edit_asm", "taffy_session_history (action=check)", "taffy_session_history (action=undo) on failure", "taffy_session_history (action=rollback) on disaster", "taffy_build_so")))
                .put(JSONObject().put("name", "triage").put("steps", listOf("taffy_so_open", "taffy_analyze_elf (view=stats)", "taffy_analyze_functions")))
                .put(JSONObject().put("name", "deep analysis").put("steps", listOf("taffy_so_open", "taffy_analyze_functions", "taffy_analyze_cfg", "taffy_analyze_xrefs", "taffy_analyze_crypto")))
                .put(JSONObject().put("name", "audit recovery").put("steps", listOf("taffy_session_audit (action=persist)", "<process restart>", "taffy_session_audit (action=list)", "taffy_session_audit (action=load)")))
                .put(JSONObject().put("name", "APK+SO bridge (needs APK MCP bridge online)").put("steps", listOf(
                    "taffy_system_control (action=apk_probe)",
                    "${apkBridge.bridgedPrefix()}open",
                    "${apkBridge.bridgedPrefix()}list view=lib/<abi>",
                    "taffy_so_open (path from apk list)",
                    "taffy_analyze_functions",
                    "taffy_edit_asm (dryRun first)",
                    "taffy_session_history (action=check)",
                    "taffy_build_so",
                    "${apkBridge.bridgedPrefix()}edit_open",
                    "${apkBridge.bridgedPrefix()}build",
                )))
                .put(JSONObject().put("name", "emulation verify").put("steps", listOf("taffy_so_open", "taffy_session_open", "taffy_edit_asm", "taffy_emulate_call (symbolName=JNI_OnLoad)", "taffy_emulate_dump (addr=0x...)")))
                .put(JSONObject().put("name", "section rebuild (xAnSo)").put("steps", listOf("taffy_so_open", "taffy_edit_fix_sections", "taffy_analyze_elf")))
                .put(JSONObject().put("name", "public expose").put("steps", listOf("taffy_system_control (action=tunnel_start, mode=quick)", "read publicUrl from result", "client connects to publicUrl/mcp"))))
            .put("tips", JSONArray()
                .put("edits[] items schema is fully exposed via taffy_meta_info (action=describe) - no need to guess field names.")
                .put("dryRun=true on taffy_edit_asm/taffy_edit_hex previews oldHex/newHex without writing.")
                .put("taffy_session_history (action=check) detects claimed-but-unapplied patches - always run it before taffy_build_so.")
                .put("taffy_analyze_esil does instruction-level emulation tracing via Rizin ESIL VM - lighter than taffy_emulate_call for quick semantic checks.")
                .put("taffy_edit_fix_sections rebuilds stripped section headers (xAnSo) - essential for NDK SOs that IDA/Ghidra cannot parse."))
    }

    private fun workflows(): JSONObject = ok(JSONObject()
        .put("templates", JSONArray()
            .put(workflow("triage", "Open and summarize a SO", "taffy_so_open", "taffy_analyze_elf stats", "taffy_analyze_elf sections/dynsyms", "taffy_search_strings", "taffy_analyze_crypto", "taffy_meta_info suggest"))
            .put(workflow("packed_or_stripped", "When functions are missing", "taffy_so_open", "taffy_analyze_elf sections", "taffy_read_disasm addr=<.text.virtualAddr>", "taffy_search_strings prefix=<keyword>", "taffy_edit_fix_sections if sections are missing"))
            .put(workflow("safe_patch", "Atomic patch workflow", "taffy_so_open", "taffy_session_open", "taffy_session_history snapshot", "taffy_edit_hex/taffy_edit_asm dryRun=true", "edit_* dryRun=false", "taffy_session_history check", "taffy_session_audit persist", "taffy_build_so writeReport=true"))
            .put(workflow("emulation_verify", "Validate JNI/export behavior", "taffy_so_open", "taffy_analyze_elf dynsyms", "taffy_emulate_call symbolName=JNI_OnLoad", "taffy_emulate_call trace=true for small exported functions", "taffy_emulate_dump addr=0x..."))
            .put(workflow("full_report", "Persist complete analysis", "taffy_so_open", "taffy_meta_info report writeToFile=true", "read reportPath from result"))
            .put(workflow("deep_analysis_guide", "AI-driven deep analysis (you reason, no relay)", "taffy_analyze_guide path=<path> (or workspaceId)", "follow guide: taffy_analyze_functions / taffy_analyze_cfg / taffy_analyze_xrefs / taffy_search_strings / taffy_read_disasm / taffy_analyze_crypto", "taffy_emulate_call for JNI/export verification", "taffy_analysis_report for engine-side summary", "synthesize final report yourself"))
            .put(workflow("deep_analysis_evidence", "Grab full local evidence at once (no relay)", "taffy_analyze_guide workspaceId=<id> includeEvidence=true", "use returned evidence to synthesize report", "optionally enrich with the guide steps")))
        .put("batchPattern", JSONObject()
            .put("tool", "taffy_meta_info")
            .put("arguments", JSONObject().put("action", "batch").put("stopOnError", true).put("steps", JSONArray()
                .put(JSONObject().put("tool", "taffy_so_open").put("arguments", JSONObject().put("path", "<path>")).put("resultKey", "open"))
                .put(JSONObject().put("tool", "taffy_analyze_elf").put("arguments", JSONObject().put("workspaceId", "\${open.workspaceId}").put("view", "stats")).put("resultKey", "stats"))
                .put(JSONObject().put("tool", "taffy_meta_info").put("arguments", JSONObject().put("action", "suggest").put("workspaceId", "\${open.workspaceId}")))))))

    private fun workflow(name: String, description: String, vararg steps: String): JSONObject = JSONObject()
        .put("name", name)
        .put("description", description)
        .put("steps", JSONArray(steps.toList()))

    private fun suggestions(args: JSONObject): JSONObject {
        val workspaceId = args.str("workspaceId")
        val native = EngineProvider.get(context)
        val base = JSONArray()
            .put("Use taffy_meta_info(action=describe, tools=[...]) before calling unfamiliar tools")
            .put("Use dryRun=true before taffy_edit_hex/taffy_edit_asm, then taffy_session_history(action=check)")
            .put("Use taffy_meta_info(action=report, writeToFile=true) before final handoff")
        if (workspaceId.isBlank()) return ok(JSONObject().put("nextActions", base).put("workflow", "triage"))
        val stats = native.readStats(workspaceId, args.str("editSessionId"))
        val next = JSONArray()
        for (i in 0 until base.length()) next.put(base.get(i))
        val counts = stats.optJSONObject("counts") ?: JSONObject()
        if (counts.optInt("functions", 0) == 0) next.put("No functions were detected: use taffy_analyze_elf(view=list, subView=sections) then taffy_read_disasm(addr=<.text.virtualAddr>)")
        if (counts.optInt("sections", 0) == 0) next.put("No section headers were detected: try taffy_edit_fix_sections before section-based patching")
        next.put("For JNI behavior validation, inspect dynsyms then call taffy_emulate_call(symbolName=JNI_OnLoad or Java_*)")
        return ok(JSONObject().put("workspaceId", workspaceId).put("stats", stats).put("nextActions", next))
    }

    private fun errorCatalog(): JSONObject = ok(JSONObject()
        .put("codes", JSONArray(listOf(
            "INVALID_ARGUMENT", "UNKNOWN_ACTION", "UNKNOWN_TOOL", "BAD_REQUEST", "TOO_MANY_STEPS", "INVALID_CURSOR",
            "SO_NOT_FOUND", "WORKSPACE_NOT_FOUND", "EDIT_SESSION_NOT_FOUND", "SECTION_NOT_FOUND", "FUNCTION_NOT_FOUND",
            "INVALID_LOCATOR", "OFFSET_OUT_OF_RANGE", "INVALID_HEX", "PATCH_TOO_LARGE", "ASM_SYNTAX_ERROR", "SIZE_MISMATCH",
            "UNSUPPORTED_OPERATION", "ELF_PARSE_FAILED", "ELF_CORRUPTED", "DUMP_ERROR", "EMULATION_DISABLED", "EMULATION_ERROR", "EMULATOR_UNAVAILABLE", "NATIVE_UNAVAILABLE",
            "RIZIN_UNAVAILABLE", "RIZIN_CFG_FAILED", "RIZIN_SEARCH_FAILED", "RIZIN_COMMAND_FAILED", "LIEF_UNAVAILABLE", "PATCH_FAILED",
            "SYMBOL_NOT_FOUND", "MEMORY_MAP_ERROR", "MEMORY_WRITE_ERROR", "MEMORY_PROTECT_ERROR", "MEMORY_UNMAP_ERROR", "SERVER_BUSY", "RATE_LIMITED", "TOOL_DISABLED"
        )))
        .put("contract", JSONObject()
            .put("success", "All tool payloads include ok=true unless they are raw JSON-RPC transport errors")
            .put("failure", "Tool failures include ok=false and error.code/error.message plus argument/badValue when applicable")
            .put("recovery", "Call taffy_meta_info(action=suggest, workspaceId=...) after an error for next actions")))

    private fun listTools(category: String, query: String): JSONObject {
        val q = query.trim().lowercase()
        val hasQuery = q.isNotEmpty()
        val settings = settingsRef
        val grouped = JSONObject()
        var matched = 0
        ToolCatalog.ALL.forEach { e ->
            if (category.isNotBlank() && e.meta.category != category) return@forEach
            val desc = e.meta.en
            if (hasQuery) {
                val hay = (e.meta.name + "\n" + desc + "\n" + e.meta.category).lowercase()
                if (!hay.contains(q)) return@forEach
            }
            if (!grouped.has(e.meta.category)) grouped.put(e.meta.category, JSONArray())
            grouped.getJSONArray(e.meta.category).put(JSONObject().put("name", e.meta.name).put("description", desc))
            matched++
        }
        if (settings.apkMcpMergeTools && (category.isBlank() || category == "apk-bridge") && apkBridge.state().online) {
            val qLower = q
            apkBridge.mergedTools()
                .filter { !hasQuery || (it.name + "\n" + (it.description ?: "")).lowercase().contains(qLower) }
                .forEach { td ->
                    if (!grouped.has("apk-bridge")) grouped.put("apk-bridge", JSONArray())
                    grouped.getJSONArray("apk-bridge").put(JSONObject().put("name", td.name).put("description", "[APK ONLY] ${td.description ?: (td.title ?: "APK MCP tool")} — NOT for SO files; use taffy_so_open for SO tasks."))
                    matched++
                }
        }
        val res = JSONObject()
            .put("categories", grouped)
            .put("totalCount", ToolCatalog.ALL.size)
            .put("filtered", category.isNotBlank() || hasQuery)
            .put("matchedCount", matched)
        if (hasQuery) res.put("query", query).put("hint", "Use taffy_meta_info (action=describe) to fetch full schema for any matched tool.")
        return ok(res)
    }

    private fun describeTools(names: List<String>): JSONObject {
        val includeCategory = settingsRef.includeCategoryInSchema
        val found = JSONArray()
        val missing = JSONArray()
        names.forEach { n ->
            val handler = ToolCatalog.byName[n]
            if (handler != null) found.put(ToolCatalog.toolDescriptor(handler, includeCategory)) else missing.put(n)
        }
        val res = JSONObject()
            .put("tools", found)
            .put("descriptions", found)
            .put("foundCount", found.length())
        if (missing.length() > 0) res.put("missing", missing).put("missingCount", missing.length())
        return ok(res)
    }

    /**
     * Advertise the full catalog: built-in tools (leanTools 控制精简) plus ALL merged
     * bridge tools. No truncation — supports any number of bridges and 200+ tools
     * (modern MCP clients like Trae handle them fine).
     */
    private fun advertisedTools(): JSONArray {
        // 统一工具模式：只暴露 taffy_unified 一个工具（描述内嵌全部可用工具清单），
        // 用于客户端工具数量受限（如只支持少量工具）时绕过限制。默认关闭。
        if (settingsRef.unifiedToolMode) {
            // 统一模式下如果连 taffy_unified 本身都被禁用，那就不该广告任何工具
            if (isToolDisabled(settingsRef, UNIFIED_TOOL)) return JSONArray()
            return JSONArray().put(unifiedToolDescriptor())
        }
        // 全量返回：内置工具（leanTools 控制精简）+ 全部桥接合并工具。
        // 支持任意数量的桥接与工具（200+ 工具客户端可完整识别，如 Trae）。
        return tools()
    }

    // 键 + 值一起原子发布（两字段分开写会撕裂：读到「旧 value + 新 key」→ 刚禁用/收窄的工具仍在清单里）
    @Volatile private var unifiedCache: Pair<String, JSONObject>? = null

    /** 统一工具描述：tool 参数填目标工具名（内置 taffy_* 或桥接 MCP{n}_*），arguments 为目标工具参数。 */

    private fun unifiedToolDescriptor(): JSONObject {
        val settings = settingsRef
        val disabled = ToolAdvertise.effectiveDisabled(parseDisabledTools(settings), settings.virtualDisplayEnabled)
        val advCats = settings.toolAdvertiseCategories
        val advNames = settings.toolAdvertiseNames
        val advCatSet = ToolAdvertise.catSet(advCats)
        val advNameSet = ToolAdvertise.nameSet(advNames)
        // 统一模式的描述里内嵌整份工具清单，字符串很大：配置不变时没必要每个请求都重建。
        // 缓存键用桥接指纹（不复制 ToolDef），命中时连 mergedTools() 都不用跑。
        val key = "${settings.disabledTools}|${settings.virtualDisplayEnabled}|$advCats|$advNames|${settings.leanTools}|${apkBridge.mergedSignature()}"
        unifiedCache?.takeIf { it.first == key }?.second?.let { return it }
        val mergedNames = apkBridge.mergedTools().map { it.name }
        val allNames = mutableListOf<String>()
        // 描述里的清单与 tools/list 用同一套收窄规则（禁用/lean/分类），否则
        // 客户端会照着清单去调、然后被拒，或者被一份超长清单白白吃掉上下文。
        ToolCatalog.ALL.forEach { h ->
            if (!ToolAdvertise.isAdvertised(h, advCatSet, advNameSet, settings.leanTools, disabled)) return@forEach
            allNames.add(h.meta.name)
        }
        // 与 tools() 同一条桥接门控：收窄/白名单模式下清单里不该出现调不通的桥接工具
        if (ToolAdvertise.bridgeAllowed(advCatSet, advNameSet)) {
            allNames.addAll(mergedNames.filterNot { it in disabled })
        }
        val desc = "统一工具模式：所有工具均通过本工具调用（客户端仅需注册一个工具）。" +
            "tool 参数填目标工具名（内置 taffy_* 或桥接 MCP{n}_* 前缀工具），arguments 填目标工具的参数对象。可用工具清单：\n" +
            allNames.joinToString("\n")
        val descriptor = JSONObject()
            .put("name", UNIFIED_TOOL)
            .put("description", desc)
            .put("inputSchema", JSONObject()
                .put("type", "object")
                .put("properties", JSONObject()
                    .put("tool", JSONObject().put("type", "string").put("description", "目标工具名，如 taffy_so_open 或 MCP2_read_file"))
                    .put("arguments", JSONObject().put("type", "object").put("description", "目标工具的参数对象")))
                .put("required", JSONArray(listOf("tool"))))
        unifiedCache = key to descriptor
        return descriptor
    }

    /** Returns a human-readable label for all online APK MCP bridges. */
    private fun bridgeLabel(): String {
        val prefixes = apkBridge.allPrefixes()
        if (prefixes.isEmpty()) return "MT/NP Manager"
        return prefixes.joinToString(" + ") {
            ApkMcpBridge.prefixLabel(it)
        }
    }
}

// Constant-time token comparison, extracted as a pure function so it is unit
// testable. Uses MessageDigest.isEqual which does not short-circuit on the
// first differing byte, preventing timing side-channels on the access token.
internal fun tokenConstantTimeEquals(candidate: String, secret: String): Boolean {
    if (candidate.isEmpty() || secret.isEmpty()) return false
    return java.security.MessageDigest.isEqual(candidate.toByteArray(Charsets.UTF_8), secret.toByteArray(Charsets.UTF_8))
}
