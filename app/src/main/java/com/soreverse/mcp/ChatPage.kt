package com.soreverse.mcp

import com.soreverse.mcp.core.runCatchingCancellable

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soreverse.mcp.core.AiChatMsg
import com.soreverse.mcp.core.AiChatSession
import com.soreverse.mcp.core.AiChatStore
import com.soreverse.mcp.core.RikkaMessage
import com.soreverse.mcp.core.RikkaPart
import com.soreverse.mcp.core.SettingsStore
import com.soreverse.mcp.core.safeLaunch
import com.soreverse.mcp.core.AiEngineFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

/**
 * AI 对话页的进程内状态。
 *
 * 为什么放在 object 而不是 remember：底部 tab 之间切换会把整棵子树移出组合（只有编辑器被特意
 * 保活），写在页面里的 remember 会连同正在流式输出的回复一起丢掉。放在这里 = 切走再回来
 * 对话还在、生成也还在继续。
 */
internal object ChatMemory {
    val sessionId = mutableStateOf(0L)
    val title = mutableStateOf("")
    val messages = mutableStateOf<List<DeepChatMessage>>(emptyList())
    val sending = mutableStateOf(false)
    val job = AtomicReference<Job?>(null)
    /** 是否已经从磁盘恢复过（每进程只恢复一次，避免覆盖正在进行的对话）。 */
    val restored = mutableStateOf(false)
}

/**
 * 跨页「发一条消息给 AI 对话」的通道。
 *
 * 虚拟屏页把当前画面/节点/截图路径拼成提示词投进来，ChatPage 进入组合后消费并直接发送 ——
 * 不需要用户复制粘贴，也不需要虚拟屏页持有 AI 引擎。
 */
internal object ChatBridge {
    val pending = mutableStateOf<String?>(null)
}

/** 把 Rikka 的富文本部件拼成纯文本（落盘与「复制」都只需要文本）。 */
private fun partsText(parts: List<RikkaPart>): String =
    parts.filterIsInstance<RikkaPart.Text>().joinToString("") { it.text }

/**
 * 用户直接可用的 AI 对话页。
 *
 * 与「AI 深度分析」的区别：深度分析是**针对某个被分析文件**、要开 MCP 服务、带工具的；
 * 这里是普通聊天——只要配好端点/Key/模型就能用，不依赖 MCP 服务，会话自动落盘。
 * 底层复用同一个 [com.soreverse.mcp.core.RikkaAgentEngine]（OpenAI / Anthropic / Gemini
 * 三种 line protocol、多通道故障转移都在里面），只是不带工具、单轮返回。
 */
@Composable
internal fun ChatPage(
    t: UiText,
    settings: SettingsStore,
    onOpenAiSettings: () -> Unit,
) {
    val zh = t.zh
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var messages by ChatMemory.messages
    var sending by ChatMemory.sending
    var input by remember { mutableStateOf("") }
    // 上次发送时因上下文预算被省略的历史条数（只在界面上解释「模型没看到全部对话」）。
    var trimmedHint by remember { mutableStateOf(0) }
    var showHistory by remember { mutableStateOf(false) }
    var sessions by remember { mutableStateOf<List<AiChatSession>>(emptyList()) }
    var confirmClearAll by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    fun toUi(m: AiChatMsg): DeepChatMessage = DeepChatMessage(
        id = m.id,
        role = if (m.role == "user") DeepChatRole.USER else DeepChatRole.ASSISTANT,
        text = m.text,
        error = m.error,
    )

    /** 落盘当前会话（空对话不落）。 */
    fun persist() {
        val sid = ChatMemory.sessionId.value
        val list = messages
        if (sid == 0L || list.isEmpty()) return
        val stored = list.map { m ->
            AiChatMsg(
                id = m.id,
                role = if (m.role == DeepChatRole.USER) "user" else "assistant",
                text = m.text.ifBlank { partsText(m.parts) },
                error = m.error,
            )
        }
        val session = AiChatSession(sid, ChatMemory.title.value.ifBlank { "新对话" }, System.currentTimeMillis(), stored)
        scope.safeLaunch(Dispatchers.IO) { runCatching { AiChatStore.save(context, session) } }
    }

    /** 记住「上次打开的是哪条会话」：进程被杀后重进还能接着看，而不是一片空白。 */
    fun rememberSession(id: Long) {
        runCatching {
            context.getSharedPreferences("ai-chat", android.content.Context.MODE_PRIVATE)
                .edit().putLong("lastSession", id).apply()
        }
    }

    fun newChat() {
        ChatMemory.job.get()?.cancel()
        ChatMemory.job.set(null)
        persist()
        messages = emptyList()
        ChatMemory.sessionId.value = 0L
        ChatMemory.title.value = ""
        input = ""
        trimmedHint = 0
        // 指针也要清掉：否则杀进程重进会把「刚开的新对话」换成上一条旧对话
        runCatching {
            context.getSharedPreferences("ai-chat", android.content.Context.MODE_PRIVATE)
                .edit().putLong("lastSession", 0L).apply()
        }
    }

    fun openSession(id: Long) {
        if (id == ChatMemory.sessionId.value) { showHistory = false; return }
        ChatMemory.job.get()?.cancel()
        ChatMemory.job.set(null)
        persist()
        val s = runCatching { AiChatStore.load(context, id) }.getOrNull() ?: return
        messages = s.messages.map { toUi(it) }
        ChatMemory.sessionId.value = s.id
        ChatMemory.title.value = s.title
        rememberSession(s.id)
        trimmedHint = 0
        showHistory = false
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty() || sending) return
        if (settings.aiEndpoint.isBlank() || settings.aiApiKey.isBlank() || settings.aiModel.isBlank()) {
            messages = messages + DeepChatMessage(
                id = System.currentTimeMillis(),
                role = DeepChatRole.ASSISTANT,
                text = "",
                error = if (zh) "请先在设置 → AI 深度分析里配置端点、API Key 和模型" else "Configure endpoint, API key and model in Settings first",
            )
            return
        }
        input = ""
        val now = System.currentTimeMillis()
        val assistantId = now + 1
        val historySource = messages
        messages = historySource +
            DeepChatMessage(now, DeepChatRole.USER, text) +
            DeepChatMessage(assistantId, DeepChatRole.ASSISTANT, "", streaming = true)
        sending = true
        if (ChatMemory.sessionId.value == 0L) {
            ChatMemory.sessionId.value = now
            rememberSession(now)
        }
        if (ChatMemory.title.value.isBlank()) ChatMemory.title.value = AiChatStore.deriveTitle(text)

        val budgetChars = 24_000
        val picked = ArrayList<DeepChatMessage>()
        var used = 0
        for (m in historySource.asReversed()) {
            if (m.role == DeepChatRole.ASSISTANT && m.text.isBlank() && m.parts.isEmpty()) continue
            val len = m.text.length
            if (picked.isNotEmpty() && used + len > budgetChars) break
            picked.add(m)
            used += len
        }
        picked.reverse()
        // 对齐到轮次开头：丢掉开头连续的 assistant 消息，保证第一条是 user。
        while (picked.isNotEmpty() && picked.first().role != DeepChatRole.USER) picked.removeAt(0)
        trimmedHint = (historySource.size - picked.size).coerceAtLeast(0)

        val seed = buildList {
            add(
                RikkaMessage(
                    "system",
                    listOf(RikkaPart.Text(chatSystemPrompt(settings))),
                ),
            )
            // 上下文预算：按**字符数**从最近往前取（约 24k 字符 ≈ 6~8k token），而不是只看条数。
            // 原来只 takeLast(30)：30 条长消息照样能上万 token；而且可能从 assistant 中间截断，
            // 部分上游（Anthropic）要求首条必须是 user，整轮直接 400。
            picked.forEach { m ->
                if (m.role == DeepChatRole.USER && m.text.isNotBlank()) {
                    add(RikkaMessage("user", listOf(RikkaPart.Text(m.text))))
                } else if (m.role == DeepChatRole.ASSISTANT) {
                    val body = m.text.ifBlank { partsText(m.parts) }
                    if (body.isNotBlank()) add(RikkaMessage("assistant", listOf(RikkaPart.Text(body))))
                }
            }
            add(RikkaMessage("user", listOf(RikkaPart.Text(text))))
        }

        ChatMemory.job.set(
            scope.safeLaunch {
                var lastFlush = 0L
                try {
                    val engine = withContext(Dispatchers.IO) { AiEngineFactory.create(settings) }
                    val finalText = engine.run(
                        systemPrompt = chatSystemPrompt(settings),
                        userPrompt = "",
                        tools = emptyList(),
                        maxSteps = 1,
                        initialMessages = seed,
                        onParts = { parts ->
                            val tick = SystemClock.elapsedRealtime()
                            if (tick - lastFlush >= 60) {
                                lastFlush = tick
                                messages = messages.map {
                                    if (it.id == assistantId) it.copy(parts = parts, streaming = true) else it
                                }
                            }
                        },
                    )
                    messages = messages.map {
                        if (it.id == assistantId) {
                            it.copy(parts = emptyList(), text = finalText, streaming = false)
                        } else it
                    }
                    persist()
                } catch (e: CancellationException) {
                    messages = messages.map {
                        if (it.id == assistantId) it.copy(streaming = false) else it
                    }
                    persist()
                    throw e
                } catch (e: Throwable) {
                    messages = messages.map {
                        if (it.id == assistantId) {
                            it.copy(streaming = false, error = friendlyChatError(e, zh))
                        } else it
                    }
                    persist()
                } finally {
                    sending = false
                    ChatMemory.job.set(null)
                }
            },
        )
    }

    // 其它页面投递过来的提示词（如虚拟屏「问 AI」）：进入对话页后自动发送
    val chatPending by ChatBridge.pending
    LaunchedEffect(chatPending) {
        val text = chatPending ?: return@LaunchedEffect
        // 等首次会话恢复拿定主意（restored 在恢复开始时同步置位；我们发出消息后恢复逻辑不会再覆盖）
        var waited = 0
        while (!ChatMemory.restored.value && waited < 1000) {
            delay(20)
            waited += 20
        }
        // 正在流式输出时等它结束（最多 20s），避免用户消息被丢弃
        while (sending && waited < 21_000) {
            delay(200)
            waited += 200
        }
        ChatBridge.pending.value = null
        if (sending) return@LaunchedEffect
        input = text
        send()
    }

    // 首次进入恢复上次会话：进程内已恢复过就跳过（否则切走再回来会把正在进行的对话覆盖掉）
    LaunchedEffect(Unit) {
        if (ChatMemory.restored.value) return@LaunchedEffect
        ChatMemory.restored.value = true
        if (messages.isNotEmpty()) return@LaunchedEffect
        val saved = runCatching {
            context.getSharedPreferences("ai-chat", android.content.Context.MODE_PRIVATE)
                .getLong("lastSession", 0L)
        }.getOrDefault(0L)
        val sid = ChatMemory.sessionId.value.takeIf { it != 0L } ?: saved
        if (sid != 0L) {
            val s = withContext(Dispatchers.IO) { runCatchingCancellable { AiChatStore.load(context, sid) }.getOrNull() }
            if (s != null && messages.isEmpty()) {
                messages = s.messages.map { toUi(it) }
                ChatMemory.sessionId.value = s.id
                ChatMemory.title.value = s.title
            }
        }
    }

    LaunchedEffect(showHistory) {
        if (showHistory) {
            sessions = withContext(Dispatchers.IO) { runCatchingCancellable { AiChatStore.list(context) }.getOrDefault(emptyList()) }
        }
    }

    // 生成中自动跟到底部（用户主动上滑看历史时不打断：只有当前在底部附近才滚）
    val lastTextLen = messages.lastOrNull()?.let { m ->
        m.text.length + m.parts.sumOf { p -> (p as? RikkaPart.Text)?.text?.length ?: 0 }
    } ?: 0
    LaunchedEffect(messages.size, lastTextLen) {
        if (!sending || messages.isEmpty()) return@LaunchedEffect
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (lastVisible >= messages.lastIndex - 2) {
            runCatching { listState.scrollToItem(messages.lastIndex) }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenHeader(
            title = if (messages.isEmpty()) (if (zh) "AI 对话" else "AI Chat") else ChatMemory.title.value,
            subtitle = if (settings.aiModel.isBlank()) {
                if (zh) "未配置模型 · 点右上角设置" else "No model configured"
            } else {
                settings.aiModel
            },
            trailing = {
                IconButton({ showHistory = true }) {
                    Icon(Icons.Default.History, if (zh) "历史对话" else "History", modifier = Modifier.size(20.dp))
                }
                IconButton({ newChat() }) {
                    Icon(Icons.Default.Add, if (zh) "新对话" else "New chat", modifier = Modifier.size(22.dp))
                }
                IconButton({ onOpenAiSettings() }) {
                    Icon(Icons.Default.Settings, if (zh) "AI 设置" else "AI settings", modifier = Modifier.size(20.dp))
                }
            },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (messages.isEmpty()) {
            EmptyState(
                title = if (zh) "有什么可以帮你的？" else "How can I help?",
                hint = if (zh) "用的是「设置 → AI 深度分析」里配置的端点与模型；这里的对话不依赖 MCP 服务，也不会自动清理。"
                else "Uses the endpoint and model from Settings → AI. Chat here does not require the MCP service.",
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
                chatSuggestions(zh).forEach { s ->
                    // 建议卡片原来只有样子没有点击（点了没反应）：点一下直接发出这句问题。
                    Surface(
                        onClick = { input = s; send() },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            s,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (trimmedHint > 0) {
                    item(key = "trimmed-hint") {
                        Text(
                            if (zh) "已省略较早的 $trimmedHint 条对话（上下文预算）"
                            else "$trimmedHint earlier messages omitted (context budget)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                items(messages, key = { it.id }) { m ->
                    DeepChatMessageItem(m, zh, label = if (zh) "塔菲" else "Taffy")
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        if (zh) "问点什么…" else "Ask anything…",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                maxLines = 5,
                shape = RoundedCornerShape(14.dp),
            )
            IconButton(
                onClick = { if (sending) ChatMemory.job.get()?.cancel() else send() },
                enabled = sending || input.isNotBlank(),
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    if (sending) Icons.Default.Stop else Icons.Default.ArrowUpward,
                    if (sending) (if (zh) "停止" else "Stop") else (if (zh) "发送" else "Send"),
                    tint = if (sending) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    // 会话行的「更多」菜单 / 重命名对话框
    var sessionMenu by remember { mutableStateOf<Long?>(null) }
    var renaming by remember { mutableStateOf<AiChatSession?>(null) }
    var renameText by remember { mutableStateOf("") }

    if (showHistory) {
        AlertDialog(
            onDismissRequest = { showHistory = false },
            title = { Text(if (zh) "历史对话" else "History") },
            text = {
                if (sessions.isEmpty()) {
                    Text(if (zh) "还没有保存的对话" else "No saved chats yet")
                } else {
                    Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                        sessions.forEach { s ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { openSession(s.id) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f).padding(end = 6.dp)) {
                                    Text(
                                        (if (s.pinned) "📌 " else "") + s.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        // 标出当前会话：列表里同名/近似标题不少，点错就换对话了
                                        color = if (s.id == ChatMemory.sessionId.value) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        "${formatChatTime(s.updatedAt)} · ${s.messages.size} 条",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Box {
                                    IconButton({ sessionMenu = s.id }) {
                                        Icon(
                                            Icons.Default.MoreVert,
                                            if (zh) "更多" else "More",
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    DropdownMenu(expanded = sessionMenu == s.id, onDismissRequest = { sessionMenu = null }) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    when {
                                                        s.pinned -> if (zh) "取消置顶" else "Unpin"
                                                        else -> if (zh) "置顶" else "Pin"
                                                    },
                                                )
                                            },
                                            onClick = {
                                                sessionMenu = null
                                                val target = !s.pinned
                                                scope.safeLaunch(Dispatchers.IO) {
                                                    runCatching { AiChatStore.setPinned(context, s.id, target) }
                                                    sessions = runCatching { AiChatStore.list(context) }.getOrDefault(sessions)
                                                }
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (zh) "重命名" else "Rename") },
                                            onClick = {
                                                sessionMenu = null
                                                renameText = s.title
                                                renaming = s
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(if (zh) "删除" else "Delete", color = MaterialTheme.colorScheme.error) },
                                            onClick = {
                                                sessionMenu = null
                                                runCatching { AiChatStore.delete(context, s.id) }
                                                sessions = sessions.filterNot { it.id == s.id }
                                            },
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({ showHistory = false }) { Text(if (zh) "关闭" else "Close") }
            },
            dismissButton = {
                if (sessions.isNotEmpty()) {
                    TextButton({ confirmClearAll = true }) {
                        Text(if (zh) "清空全部" else "Clear all", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
        )
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text(if (zh) "清空全部对话？" else "Clear all chats?") },
            text = { Text(if (zh) "所有历史对话都会被删除，不可恢复。" else "All saved chats will be deleted permanently.") },
            confirmButton = {
                TextButton({
                    runCatching { AiChatStore.clear(context) }
                    sessions = emptyList()
                    confirmClearAll = false
                    showHistory = false
                    newChat()
                }) { Text(if (zh) "清空" else "Clear", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton({ confirmClearAll = false }) { Text(if (zh) "取消" else "Cancel") }
            },
        )
    }

    renaming?.let { s ->
        RenameSessionDialog(
            session = s,
            zh = zh,
            onDismiss = { renaming = null },
            onSave = { clean ->
                runCatching { AiChatStore.rename(context, s.id, clean) }
                sessions = sessions.map { if (it.id == s.id) it.copy(title = clean) else it }
            },
        )
    }
}

/** 重命名对话：只有非空标题才写盘（空白视为取消）。 */
@Composable
private fun RenameSessionDialog(
    session: AiChatSession,
    zh: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember(session.id) { mutableStateOf(session.title) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (zh) "重命名对话" else "Rename chat") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(80) },
                singleLine = true,
                label = { Text(if (zh) "标题" else "Title") },
            )
        },
        confirmButton = {
            TextButton({
                val clean = text.trim()
                if (clean.isNotEmpty()) onSave(clean)
                onDismiss()
            }) { Text(if (zh) "保存" else "Save") }
        },
        dismissButton = { TextButton(onDismiss) { Text(if (zh) "取消" else "Cancel") } },
    )
}

/** 聊天用的 system prompt：用户在设置里写了就用用户的，没写给一段克制的默认值。 */
private fun chatSystemPrompt(settings: SettingsStore): String {
    // 默认 prompt（DEFAULT_AI_SYSTEM_PROMPT）是「深度分析代理，必须调用 MCP 工具」那一套：
    // 普通聊天里没有工具可调，照搬会诱导模型输出 tool_call 文本。只有用户真的改过才用他的。
    val custom = settings.aiSystemPrompt.trim()
    if (custom.isNotEmpty() && custom != SettingsStore.DEFAULT_AI_SYSTEM_PROMPT) return custom
    return "你是塔菲逆核（Android 逆向工程工具箱）内的 AI 助手。回答用中文、直接给结论与可执行步骤；" +
        "涉及逆向工程时优先给出可验证的做法（命令、代码片段、工具名）。不确定的地方明确说不确定。"
}

private fun friendlyChatError(e: Throwable, zh: Boolean): String {
    val msg = e.message.orEmpty()
    val hint = when {
        msg.contains("401") || msg.contains("Unauthorized", true) ->
            if (zh) "API Key 无效或没有权限（401）" else "Invalid API key (401)"
        msg.contains("404") ->
            if (zh) "端点或模型名不存在（404），检查设置里的 endpoint / model" else "Endpoint or model not found (404)"
        msg.contains("429") ->
            if (zh) "触发限流（429），稍后再试或换通道" else "Rate limited (429)"
        msg.contains("timeout", true) || e is java.net.SocketTimeoutException ->
            if (zh) "请求超时：检查网络、代理或端点可用性" else "Request timed out"
        else -> msg.ifBlank { e.javaClass.simpleName }
    }
    return if (zh) "回复失败：$hint" else "Failed: $hint"
}

private fun chatSuggestions(zh: Boolean): List<String> = if (zh) listOf(
    "ARM64 的 B 和 BL 有什么区别？各自会影响哪些寄存器",
    "给我一份 Frida hook Java 方法的模板，包含重载与构造函数",
    "smali 里 invoke-virtual 和 invoke-direct 的区别，怎么判断是虚调用",
    "怎么判断一个 .so 用了 OLLVM 控制流平坦化",
) else listOf(
    "Difference between ARM64 B and BL, and which registers each touches",
    "Frida template to hook a Java method, including overloads and constructors",
    "invoke-virtual vs invoke-direct in smali, and how to tell virtual dispatch",
    "How to detect OLLVM control-flow flattening in a .so",
)

private fun formatChatTime(ms: Long): String =
    runCatching { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ms)) }.getOrDefault("")
