package com.soreverse.mcp

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.soreverse.mcp.core.FileSniff
import com.soreverse.mcp.core.readChildText
import com.soreverse.mcp.core.EditorAiHelper
import com.soreverse.mcp.core.LspClient
import com.soreverse.mcp.core.PermissionManager
import com.soreverse.mcp.core.PythonRuntime
import com.soreverse.mcp.core.RootShell
import com.soreverse.mcp.core.SettingsStore
import com.soreverse.mcp.core.WorkspacePolicy
import com.soreverse.mcp.termview.TerminalScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import com.soreverse.mcp.core.safeLaunch
import com.soreverse.mcp.core.runCatchingCancellable

/**
 * 查找面板全文扫描上限：composition 里的命中统计每 250ms 快照变一次就跑一遍全文正则，
 * 400k 字符以上不做（跳转/替换按钮仍走实时文本，不受此限）。
 */
private const val FIND_SCAN_MAX = 400_000

/** Shell 内置命令表（补全用，覆盖常用 unix/Android/塔菲语境命令）。 */
private val SHELL_CMDS: List<Pair<String, String>> = listOf(
    "ls" to "列目录", "cd" to "切换目录", "pwd" to "当前目录", "cat" to "查看文件", "head" to "前几行",
    "tail" to "后几行", "grep" to "文本搜索", "find" to "查找文件", "echo" to "输出", "export" to "环境变量",
    "env" to "环境变量", "ps" to "进程列表", "top" to "进程监控", "kill" to "结束进程", "chmod" to "修改权限",
    "chown" to "修改属主", "cp" to "复制", "mv" to "移动/改名", "rm" to "删除", "mkdir" to "创建目录",
    "rmdir" to "删除目录", "touch" to "创建文件", "tar" to "打包解包", "unzip" to "解压 zip", "gzip" to "压缩",
    "curl" to "HTTP 客户端", "wget" to "下载", "ping" to "连通测试", "netstat" to "网络状态", "ifconfig" to "网卡配置",
    "ip" to "网络配置", "ss" to "套接字统计", "df" to "磁盘空间", "du" to "目录大小", "free" to "内存",
    "uname" to "系统信息", "id" to "用户身份", "whoami" to "当前用户", "sed" to "流编辑", "awk" to "文本处理",
    "sort" to "排序", "uniq" to "去重", "wc" to "计数", "xargs" to "参数传递", "tee" to "分流输出",
    "sleep" to "等待", "date" to "时间", "ln" to "链接", "stat" to "文件信息", "md5sum" to "MD5",
    "sha256sum" to "SHA256", "base64" to "Base64 编解码", "strings" to "提取字符串", "xxd" to "十六进制",
    "od" to "八进制转储", "file" to "文件类型", "dd" to "块拷贝", "sync" to "刷盘", "mount" to "挂载",
    "umount" to "卸载", "sh" to "shell", "python" to "Python", "python3" to "Python 3", "pip" to "PyPI 包管理",
    "git" to "版本管理", "taffy" to "塔菲 MCP CLI", "proot" to "用户态 root", "apk" to "Alpine 包管理",
    "apt" to "Debian 包管理", "am" to "Android 组件", "pm" to "Android 包管理", "dumpsys" to "系统服务",
    "logcat" to "系统日志", "settings" to "系统设置", "getprop" to "系统属性", "setprop" to "设置属性",
    "svc" to "服务控制", "input" to "注入输入", "su" to "切换 root", "which" to "命令路径",
)

/** Python 本地即时补全词表（关键字 + 内置 + 常用模块成员，零延迟先显示）。 */
private val PYTHON_WORDS = listOf(
    "def", "class", "import", "from", "as", "return", "if", "elif", "else", "for", "while",
    "break", "continue", "pass", "try", "except", "finally", "raise", "with", "lambda", "yield",
    "global", "nonlocal", "assert", "del", "in", "is", "not", "and", "or", "None", "True", "False",
    "print", "len", "range", "enumerate", "zip", "map", "filter", "sorted", "reversed", "sum",
    "min", "max", "abs", "round", "int", "float", "str", "bytes", "bool", "list", "dict", "set",
    "tuple", "open", "input", "isinstance", "getattr", "setattr", "hasattr", "type", "repr",
    "format", "join", "split", "strip", "replace", "startswith", "endswith", "encode", "decode",
    "append", "extend", "insert", "pop", "remove", "keys", "values", "items", "get", "update",
    "os", "sys", "json", "re", "time", "struct", "hashlib", "base64", "socket", "subprocess",
    "threading", "pathlib", "ctypes", "traceback", "argparse", "logging",
)


/** 大纲条目（符号导航：类型 + 名称 + 行号）。 */
private data class OutlineItem(val kind: String, val name: String, val line: Int)

/** 保存前的「外部修改」冲突现场（保存时二次校验不通过就弹出三选一对话框）。 */
private data class SaveConflict(val path: String, val known: FileStamp?, val current: FileStamp?)

/**
 * 从「旧文本 → 新文本」判断用户刚输入的那一个字符。
 *
 * 只在「恰好插入 1 个字符」时返回；多字符（输入法整段提交、粘贴、删除）一律返回 null，
 * 让自动缩进 / 自动配对直接跳过——否则粘贴一段代码会被逐字符改写。
 */
/** 纯十进制串（跳转框里 >=4 位数字按字节偏移解释）。 */
private val DIGITS_ONLY = Regex("^\\d+$")

/** JSON 文档里已有的键（补全候选），只在 code 变化时扫一遍。 */
private val JSON_DOC_KEY_RE = Regex("\"([A-Za-z0-9_\\-.]+)\"\\s*:")

/**
 * 从 [caret] 往左取「尾部标识符」，不复制整篇文本。
 *
 * 旧实现是 `liveText().substring(0, caret)` + 正则 `xxx$`：每次补全都复制一份前缀
 * （几十 KB～几 MB，2 MB 文件就是 2 MB 分配），再让正则从末尾回溯。补全在打字停顿后
 * 反复触发，大文件上是明确的卡顿来源。这里逐字符向左扫，只分配「词本身」。
 */
private fun tailWord(text: String, caret: Int, extra: String = ""): String {
    val end = caret.coerceIn(0, text.length)
    var i = end
    while (i > 0) {
        val c = text[i - 1]
        val ok = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_' || extra.indexOf(c) >= 0
        if (!ok) break
        i--
    }
    return text.substring(i, end)
}
/** 语言显示名。 */
private fun langLabel(m: CodeHighlighter.Lang, zh: Boolean): String = when (m) {
    CodeHighlighter.Lang.PYTHON -> "Python"
    CodeHighlighter.Lang.SHELL -> "Shell"
    CodeHighlighter.Lang.JSON -> "JSON"
    CodeHighlighter.Lang.SMALI -> "Smali"
    CodeHighlighter.Lang.C -> "C/C++"
    CodeHighlighter.Lang.JAVA -> "Java/Kt"
    CodeHighlighter.Lang.XML -> "XML"
    CodeHighlighter.Lang.MD -> "Markdown"
    CodeHighlighter.Lang.ASM -> if (zh) "汇编" else "Assembly"
    CodeHighlighter.Lang.EXT -> {
        val pack = CodeHighlighter.activePack
        if (pack != null) "✦ ${pack.name}" else if (zh) "扩展" else "Ext"
    }
    CodeHighlighter.Lang.TEXT -> if (zh) "文本" else "Text"
}

/** 塔菲的语言枚举 → CM 语言包名（assets/editor/cm.js 的 LANG 表）。 */

    private val outlineRuleCache = java.util.concurrent.ConcurrentHashMap<CodeHighlighter.Lang, List<Pair<String, Regex>>>()

    /** 正则按语言只编译一次：原来每 250ms 的节流快照都要重新编译 3~8 条正则。 */
    private fun outlineRules(m: CodeHighlighter.Lang): List<Pair<String, Regex>> =
        outlineRuleCache.getOrPut(m) {
            when (m) {
                    CodeHighlighter.Lang.PYTHON -> listOf(
                        "def" to Regex("^\\s*def\\s+(\\w+)"),
                        "class" to Regex("^\\s*class\\s+(\\w+)"),
                    )
                    CodeHighlighter.Lang.SHELL -> listOf(
                        "func" to Regex("^\\s*(?:function\\s+)?(\\w+)\\s*\\(\\)\\s*\\{"),
                    )
                    CodeHighlighter.Lang.C, CodeHighlighter.Lang.JAVA -> listOf(
                        "class" to Regex("^\\s*(?:public|private|protected|internal|open|abstract|final|static|data|sealed|enum|interface|object)\\s+(?:class|interface|object|enum\\s+class)\\s+(\\w+)"),
                        "func" to Regex("^\\s{0,8}(?!if|for|while|switch|catch|return|else|do|case|new)\\w[\\w:<>,\\[\\]\\s\\*&]*\\s+(\\w+)\\s*\\([^;]*\\)\\s*\\{"),
                        "struct" to Regex("^\\s*struct\\s+(\\w+)"),
                    )
                    CodeHighlighter.Lang.SMALI -> listOf(
                        "method" to Regex("^\\s*\\.method[^\\n]*?\\s([\\w$<>]+)\\("),
                        "class" to Regex("^\\s*\\.class[^\\n]*?L([\\w/$]+);"),
                    )
                    CodeHighlighter.Lang.JSON -> listOf(
                        "key" to Regex("^\\s{0,4}\"([^\"]{1,60})\"\\s*:"),
                    )
                    CodeHighlighter.Lang.XML -> listOf(
                        // 元素名（排除闭合标签 </x>）
                        "tag" to Regex("^\\s*<([a-zA-Z][\\w.:-]*)[\\s>/]"),
                        "id" to Regex("android:id=\"@\\+id/([\\w.]+)\""),
                    )
                    // 汇编：标签就是跳转目标；.globl/.type 给出的符号名也一并列出
                    CodeHighlighter.Lang.ASM -> listOf(
                        "label" to Regex("^\\s*([A-Za-z_.$][\\w.$]*):\\s*(?:[#;].*)?$"),
                        "global" to Regex("^\\s*\\.(?:globl|global|type|func)\\s+([\\w.$]+)"),
                    )
                    CodeHighlighter.Lang.MD -> listOf(
                        "h" to Regex("^(#{1,3})\\s+(.+)$"),
                    )
                    else -> listOf(
                        "sym" to Regex("^\\s*(?:def|function|func|fn|fun|class|struct|interface|object|const|let|var)\\s+(\\w+)"),
                    )
                }
        }

/** 从源码提取符号大纲（跨语言启发式正则）。 */
private fun outlineOf(src: String, m: CodeHighlighter.Lang): List<OutlineItem> {
    val rules = outlineRules(m)
    val out = ArrayList<OutlineItem>()
    // 用 for + break，不用 forEachIndexed：那里的 `return@forEachIndexed` 只是 continue，
    // 600 项上限并没有真的停下遍历 —— 2 MB 文件照样跑完全部十万行，而且每 250ms 一次。
    for ((idx, raw) in src.lineSequence().withIndex()) {
        val line = raw.trimEnd()
        if (line.isBlank()) continue
        for ((kind, re) in rules) {
            val mt = re.find(line) ?: continue
            val name = (mt.groupValues.getOrNull(2) ?: mt.groupValues.getOrNull(1)).orEmpty().trim()
            if (name.isNotBlank() && name.length <= 60) out.add(OutlineItem(kind, name, idx + 1))
            break
        }
        if (out.size >= 600) break
    }
    return out
}

/** 小工具条按钮（文字标签，模仿 Xed-Editor 的 TextIcon 命令按钮）。 */
@Composable
private fun MiniAction(
    label: String,
    enabled: Boolean = true,
    accent: Boolean = false,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    // 对齐 Xed-Editor / Material 3 的命令条：整块 pill（全圆角）+ 无衬线中等字重，
    // 选中态用 primaryContainer。旧实现是 28dp 的小灰方块 + 等宽字，一眼看上去像
    // 一排「调试按钮」，是整个编辑器壳显得廉价的主要原因之一。
    val cs = MaterialTheme.colorScheme
    val bgc = when {
        !enabled -> cs.surfaceContainerHigh.copy(alpha = 0.38f)
        accent -> cs.primaryContainer
        else -> cs.surfaceContainerHighest
    }
    val fgc = when {
        !enabled -> cs.onSurfaceVariant.copy(alpha = 0.38f)
        accent -> cs.onPrimaryContainer
        else -> cs.onSurfaceVariant
    }
    Row(
        Modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(bgc)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fgc,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            label,
            fontSize = AppText.body,
            fontWeight = FontWeight.Medium,
            color = fgc,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 顶栏命令按钮 —— 与 Xed-Editor 的 ToolbarAction 完全一致：
 * 48dp 的 IconButton、无背景色块、图标或文字标签（preferText）、开关态用 primary 着色。
 * 旧实现是带圆角背景的 pill，一整排彩色块是「壳看起来廉价」的主因。
 */
@Composable
private fun XedActionButton(
    label: String,
    enabled: Boolean = true,
    accent: Boolean = false,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val tint = when {
        !enabled -> cs.onSurfaceVariant.copy(alpha = 0.38f)
        accent -> cs.primary
        else -> cs.onSurfaceVariant
    }
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
        if (icon != null) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        } else {
            Text(
                label,
                fontSize = AppText.label,
                fontWeight = FontWeight.Medium,
                color = tint,
                maxLines = 1,
            )
        }
    }
}

/** 键盘上方的符号/命令键帽（Xed-Editor 的 ExtraKeys）：32×32dp、8dp 圆角、surfaceContainerHigh、长按连发。 */
@Composable
private fun KeyCap(
    label: String,
    enabled: Boolean = true,
    accent: Boolean = false,
    repeatOnHold: Boolean = false,
    onKey: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val base = if (accent) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceContainerHigh
    Box(
        Modifier
            .size(width = 32.dp, height = 32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) base else base.copy(alpha = 0.35f))
            .holdable(
                enabled = enabled,
                repeatOnHold = repeatOnHold,
                onClick = {
                    runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                    onKey()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = AppText.bodyStrong,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                accent -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
        )
    }
}

/** 面板分页。 */
private enum class EditorPanel { CONSOLE, FILES, OUTLINE }

/**
 * 设置 → 编辑器：Xed-Editor 式图形化代码编辑器。
 *
 * 本轮把交互层接到新的基础设施上（对齐 Xed-Editor 的三层设计）：
 *  - 命令系统：[EditorCommands] 注册表驱动工具条 + 命令面板；工具条顺序持久化、可自定义（增删/排序/重置）
 *  - 文本动作可扩展：[EditorTextActions]（内置 + 运行时注册）驱动编辑区顶部的内联动作条
 *  - 行级改动标记：[EditorDiffMarks] 用最近一次备份当基线，gutter 显示 新增/修改/删除 色条
 *  - 键帽：[Modifier.holdable] 统一实现长按连发与触感
 *  - 终端：控制台改用 :terminal-view 的 TerminalScreen（终端内核已下沉到 :terminal-emulator）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsEditorPage(t: UiText, editorTheme: String = "auto") {
    val editorContext = LocalContext.current.applicationContext
    // 编辑区配色默认跟**实际生效的 colorScheme** 走（而不是 themeMode + 系统值各判一遍）；
    // 设置 → 外观 里可以把编辑器单独钉成深色或浅色（有人喜欢浅色 App + 深色代码区）。
    val editorDark = when (editorTheme) {
        "dark" -> true
        "light" -> false
        else -> MaterialTheme.colorScheme.background.luminance() < 0.5f
    }
    CodeHighlighter.useDarkPalette = editorDark
    val edBg = if (editorDark) TerminalColors.bg else MaterialTheme.colorScheme.surfaceContainerLowest
    val edFg = if (editorDark) TerminalColors.fg else MaterialTheme.colorScheme.onSurface
    val edDim = if (editorDark) TerminalColors.dim else MaterialTheme.colorScheme.onSurfaceVariant
    val edCursor = if (editorDark) AppPalette.teal else MaterialTheme.colorScheme.primary
    val edBorder = if (editorDark) {
        TerminalColors.fg.copy(alpha = 0.10f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val context = editorContext
    val scope = rememberCoroutineScope()
    val zh = t.zh
    val marker = "__TAFFY_END__"

    var mode by remember { mutableStateOf(CodeHighlighter.Lang.PYTHON) }
    var packVersion by remember { mutableStateOf(0) }
    var showPackManager by remember { mutableStateOf(false) }
    LaunchedEffect(packVersion) {
        runCatching { com.soreverse.mcp.core.EditorSyntaxPacks.init(context) }
        val packs = com.soreverse.mcp.core.EditorSyntaxPacks.packs
        // 只在「还没选 / 选中的包已被删」时回落到第一个：
        // 无条件重置会让每次安装或删除一个包都把当前语法切走。
        val cur = CodeHighlighter.activePack
        if (cur == null || packs.none { it.id == cur.id }) {
            CodeHighlighter.activePack = packs.firstOrNull()
        }
    }
    var code by remember { mutableStateOf("") }
    var tf by remember { mutableStateOf(TextFieldValue("")) }
    var savedCode by remember { mutableStateOf("") }
    var completions by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var completionVia by remember { mutableStateOf("") }
    var showCompletions by remember { mutableStateOf(false) }
    var completing by remember { mutableStateOf(false) }
    var lastInputAt by remember { mutableStateOf(0L) }
    var output by remember { mutableStateOf("") }
    var sessionProc by remember { mutableStateOf<Process?>(null) }
    var sessionActive by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var replInput by remember { mutableStateOf("") }
    var currentFile by remember { mutableStateOf<String?>(null) }
    var currentFilePath by remember { mutableStateOf<String?>(null) }
    var recentFiles by remember { mutableStateOf<List<String>>(emptyList()) }
    // ── 会话恢复：checkpoint 历史 / 外部修改冲突 / 上次会话 ──
    // 打开文件时记下的 (mtime, size, sha256)，按路径区分；保存前再比一次
    // 写点在 IO 线程（保存后刷新指纹），读点在主线程 → 用并发 map，避免普通 HashMap 的竞态
    val fileStamps = remember { java.util.concurrent.ConcurrentHashMap<String, FileStamp>() }
    var checkpoints by remember { mutableStateOf<List<CheckpointMeta>>(emptyList()) }
    var showHistoryMenu by remember { mutableStateOf(false) }
    var pendingConflict by remember { mutableStateOf<SaveConflict?>(null) }
    var pendingRestore by remember { mutableStateOf<List<EditorTab>?>(null) }
    var sessionEntries by remember { mutableStateOf<List<SessionEntry>>(emptyList()) }
    var tabs by remember {
        mutableStateOf(listOf(EditorTabs.blank(zh)))
    }
    var activeTab by remember { mutableIntStateOf(0) }
    val consoleScroll = rememberScrollState()
    // 查找/替换
    var showFind by remember { mutableStateOf(false) }
    var findQuery by rememberSaveable { mutableStateOf("") }
    var replaceQuery by rememberSaveable { mutableStateOf("") }
    var findRegex by remember { mutableStateOf(false) }
    var findCaseSensitive by remember { mutableStateOf(true) }
    var replaceExpanded by remember { mutableStateOf(false) }
    var showFindOptions by remember { mutableStateOf(false) }
    // 大文件窗口化
    var viewerMode by remember { mutableStateOf(false) }
    // 用户手动拨过「窗口化（大文件只读）」就以手动为准：
    // 旧实现 `LaunchedEffect(code) { viewerMode = code.length > 2_000_000 }` 会在下一次按键时
    // 把手动打开的开关立刻拨回去（看起来就是「这个开关点了没反应」）。
    var viewerManual by remember { mutableStateOf(false) }
    // 编辑区
    // 渲染层 = sora-editor（Xed-Editor 同款）。SoraEditorAdapter 给它套了一层
    // 「全文读写 / 选区 / 撤销 / 诊断 / 差异标记」的门面，业务代码不直接碰 CodeEditor。
    val cm = remember { SoraEditorAdapter() }
    fun liveText(): String = cm.currentText()
    val editorLineCount = remember(code) { code.count { c -> c == '\n' } + 1 }
    var showJump by remember { mutableStateOf(false) }
    var jumpText by rememberSaveable { mutableStateOf("") }
    var showLineNumbers by remember { mutableStateOf(true) }
    var readOnly by remember { mutableStateOf(false) }
    var showExtraKeys by remember { mutableStateOf(true) }
    // 「打字手感」开关与字号：与工具条顺序共用 taffy_editor_prefs，重启后保留。
    // 字号 0 表示跟随主题默认（AppText.bodyStrong），非 0 则是用户显式选的字号。
    val edPrefs = remember { context.getSharedPreferences("taffy_editor_prefs", Context.MODE_PRIVATE) }
    var autoPair by remember { mutableStateOf(edPrefs.getBoolean("editor_auto_pair", true)) }
    var autoIndent by remember { mutableStateOf(edPrefs.getBoolean("editor_auto_indent", true)) }
    var editorFontSize by remember { mutableStateOf(edPrefs.getInt("editor_font_size", 0)) }
    // 自动换行默认关：软换行会让一条长语句占多个可视行，而行号 gutter 只能按逻辑行画，
    // 折行后两者必然错位（长 smali 字符串一行就能差出十几行）。关掉即不折行 + 横向滚动。
    var softWrap by remember { mutableStateOf(edPrefs.getBoolean("editor_soft_wrap", false)) }
    fun persistBool(key: String, v: Boolean) = runCatching { edPrefs.edit().putBoolean(key, v).apply() }
    fun persistInt(key: String, v: Int) = runCatching { edPrefs.edit().putInt(key, v).apply() }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showLangMenu by remember { mutableStateOf(false) }
    // 面板 / 命令面板
    var panel by remember { mutableStateOf<EditorPanel?>(null) }
    var showCommandPalette by remember { mutableStateOf(false) }
    var cmdQuery by rememberSaveable { mutableStateOf("") }
    var toolbarVersion by remember { mutableIntStateOf(0) }   // 工具条顺序变更后重读
    var wsPanelExpanded by remember { mutableStateOf(true) }
    var wsTreeExpanded by remember { mutableStateOf(setOf("")) }
    // 工作区树的刷新代次：原来的「↻」是 `wsTreeExpanded = wsTreeExpanded`（自己赋值给自己），
    // 不触发重组，列表永远不刷新。
    var wsTreeTick by remember { mutableIntStateOf(0) }
    // 双向：旧实现只置 true，打开过一次大文件后所有文件都变只读（且没有常规退出入口）
    // 2 MB 以上切只读：CM 能渲染，但业务层的全文派生计算（大纲/差异/诊断）会明显变慢。
    // 原来 200 KB 就切只读 + 自绘 LazyColumn，等于把「能编辑的文件」限制成了纯文本查看器。
    // 只在「是否超过 2 MB」翻转时才自动判定：挂 code 会让每次按键都重跑一次 effect
    val overEditLimit = code.length > 2_000_000
    LaunchedEffect(overEditLimit) { if (!viewerManual) viewerMode = overEditLimit }

    // ── 撤销/重做 ──
    // 只有一套历史：CM 的 history 扩展按事务记录 delta（不是整篇快照）。
    // 键盘撤销、工具条按钮、程序化编辑（缩进/注释/格式化）共用同一份栈，
    // 相邻快速输入由库按时间窗合并成一步。
    var undoable by remember { mutableStateOf(false) }
    var redoable by remember { mutableStateOf(false) }

    fun refreshUndoState() {
        undoable = cm.canUndo.value
        redoable = cm.canRedo.value
    }

    fun doUndo() {
        if (!cm.canUndo.value) return
        cm.undo()
        refreshUndoState()
    }

    fun doRedo() {
        if (!cm.canRedo.value) return
        cm.redo()
        refreshUndoState()
    }

    // CM 每次事务都会上报 undo/redo 深度，按钮可用状态由此自动跟随（不必逐处手调 refresh）
    LaunchedEffect(cm.canUndo.value, cm.canRedo.value) {
        if (undoable != cm.canUndo.value) undoable = cm.canUndo.value
        if (redoable != cm.canRedo.value) redoable = cm.canRedo.value
    }

    // ── 文本读写原语（须定义在其它局部函数之前：Kotlin 局部函数不支持前向引用）──
    fun setCode(text: String) {
        code = text
        tf = TextFieldValue(text, selection = TextRange(text.length))
        // 打开/切换/新建文件走整篇替换：库会重建 Content，历史一并清空
        // （否则在新文件里按撤销，会退回上一个文件的内容）。
        cm.setText(text, text.length)
        refreshUndoState()
    }

    fun setCodeAt(text: String, caret: Int) {
        code = text
        val at = caret.coerceIn(0, text.length)
        tf = TextFieldValue(text, selection = TextRange(at))
        // 程序化编辑（缩进/注释/格式化/AI 插入/替换）走差量替换：
        // 撤销栈里记的是「这次操作」本身，而不是一次整篇重写。
        cm.applyText(text, at)
        refreshUndoState()
    }

    val loadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.safeLaunch {
            // 系统选择器可以选到任意文件：一次 readBytes() 把 1 GB 的 SO 读进内存就是 OOM，
            // 几十 MB 的文本塞进 BasicTextField 则是整个界面卡死。先看大小再决定。
            val limit = 8L * 1024 * 1024
            val size = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                }.getOrDefault(-1L)
            }
            if (size > limit) {
                android.widget.Toast.makeText(
                    context,
                    "文件 ${size / 1024 / 1024} MiB，编辑器上限 8 MiB —— 大文件请用「分析」页或终端处理",
                    android.widget.Toast.LENGTH_LONG,
                ).show()
                return@safeLaunch
            }
            // 体积闸门只挡「太大」，挡不住「不太大但根本不是文本」：一个 3 MiB 的 .so 被
            // decodeToString 之后是几百万个替换字符，BasicTextField 直接卡死，保存还会写坏原文件。
            val kind = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    context.contentResolver.openInputStream(uri)?.use { ins ->
                        val sample = ByteArray(FileSniff.SAMPLE_BYTES)
                        val n = ins.read(sample)
                        if (n <= 0) FileSniff.Kind.TEXT else FileSniff.sniff(sample, n)
                    }
                }.getOrNull() ?: FileSniff.Kind.TEXT
            }
            if (kind != FileSniff.Kind.TEXT) {
                android.widget.Toast.makeText(
                    context,
                    "${kind.labelZh}，不能当文本编辑 —— ${FileSniff.hint(kind, true)}",
                    android.widget.Toast.LENGTH_LONG,
                ).show()
                return@safeLaunch
            }
            val text = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    // 8 MiB 闸门用的是 openAssetFileDescriptor().length，SAF/云盘 provider 常返回 -1
                    // （未知长度）→ 闸门静默失效 → readBytes 整份进内存。改成按上限流式读。
                    context.contentResolver.openInputStream(uri)?.use { ins ->
                        com.soreverse.mcp.core.StreamLimits.readText(ins, limit)
                    }
                }.getOrNull()
            }
            if (text != null) {
                val dispName = runCatching {
                    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (i >= 0 && c.moveToFirst()) c.getString(i) else null
                    }
                }.getOrNull() ?: (uri.lastPathSegment ?: "picked.txt").substringAfterLast('/')
                val detected = CodeHighlighter.Lang.fromExt(dispName.substringAfterLast('.', ""))
                // 先快照当前标签（局部函数 snapshotCurrent 定义在后面，这里内联）
                tabs = tabs.toMutableList().also { it[activeTab] = it[activeTab].copy(code = cm.currentText(), mode = mode) }
                // SAF 选的文件没有文件系统路径：开一个新标签，保存时落到私有目录
                tabs = tabs + EditorTab(dispName, null, text, detected, false, text)
                activeTab = tabs.size - 1
                code = text
                tf = TextFieldValue(text)
                cm.setText(text, 0)
                savedCode = text
                currentFile = dispName
                currentFilePath = null
                mode = detected
                refreshUndoState()
            }
        }
    }

    /**
     * 控制台输出统一入口。
     *
     * 旧实现 `(output + s).takeLast(20000)`：先拼出 output+s（shell 输出可能几 MiB），
     * 再拷一遍尾部——每条输出两次大拷贝。这里先截断 s 再拼，只保留一次 ≤2 万字符的分配。
     * 顺便过一遍脱敏：`cat` 到 key / 私钥文件时别把原文留在界面上。
     */
    fun appendOut(s: String) {
        if (s.isEmpty()) return
        val piece = if (s.length > 20000) s.substring(s.length - 20000) else s
        val safe = if (com.soreverse.mcp.core.StreamingRedaction.looksSensitive(piece)) {
            com.soreverse.mcp.core.SecretRedactor.redactCredentials(piece)
        } else {
            piece
        }
        val keep = 20000 - safe.length
        output =
            if (output.length > keep) output.substring(output.length - keep) + safe
            else output + safe
    }

    // WebView 里的异常与自检结果回传到控制台：JS 出错如果只在 logcat 里，用户永远看不到
    LaunchedEffect(Unit) {
        cm.onLog = { msg -> appendOut("\n[编辑器] " + msg.take(400) + "\n") }
    }

    fun refreshRecent() {
        recentFiles = runCatching {
            val dir = File(context.filesDir, "editor_files")
            dir.listFiles { f -> f.isFile && (f.name.endsWith(".py") || f.name.endsWith(".sh") || f.name.endsWith(".json") || f.name.endsWith(".txt")) }
                ?.sortedByDescending { it.lastModified() }?.map { it.name }?.take(8).orEmpty()
        }.getOrDefault(emptyList())
    }
    LaunchedEffect(Unit) { refreshRecent() }

    fun snapshotIfChanged(path: String) {
        runCatching {
            val f = File(path)
            if (!f.isFile) return
            val bakDir = File(context.filesDir, "editor_files/backup").apply { mkdirs() }
            val base = EditorTabs.safeFileBase(f.name)
            val bak = File(bakDir, "$base.${System.currentTimeMillis()}.bak")
            // 编辑器只打开 ≤8 MiB 的文本：备份上限跟着收到 16 MiB
            // （原来是 256 MiB，保留 5 份 = 最多 1.3 GB 私有目录）
            if (f.length() > 16L * 1024 * 1024) return
            f.inputStream().use { ins -> bak.outputStream().use { outs -> ins.copyTo(outs) } }
            bakDir.listFiles { it -> it.name.startsWith("$base.") }
                ?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
        }
    }

    // ══════════════════════ 会话恢复（checkpoint / 冲突 / 上次会话）══════════════════════
    // 说明：这一批局部函数必须定义在第一个使用者（saveFile / UI）之前 —— Kotlin 局部函数不支持前向引用。
    // 快照目录与 autosave.json、editor_files/backup 三者并存：backup 是「最近一次」单档（EditorDiffMarks 的
    // diff 基线），checkpoint 是「多历史点」栈，autosave 是「未保存正文」。

    /** 快照键：有文件路径用路径，草稿用标签 uid（旧实现所有草稿共用一个键，快照互相污染）。 */
    fun sessionKey(): String =
        tabs.getOrNull(activeTab)?.key ?: currentFilePath ?: "untitled/draft"

    /** 重新读快照列表（IO 线程）。 */
    fun reloadCheckpoints(key: String = sessionKey()) {
        scope.safeLaunch {
            checkpoints = withContext(Dispatchers.IO) { EditorCheckpointStore.list(context, key) }
        }
    }

    /** 压入一份 checkpoint（IO 线程，失败静默）。 */
    fun pushCheckpoint(label: String) {
        val text = liveText()
        if (text.isBlank()) return
        val key = sessionKey()
        scope.safeLaunch {
            withContext(Dispatchers.IO) { EditorCheckpointStore.push(context, key, text, label) }
            checkpoints = withContext(Dispatchers.IO) { EditorCheckpointStore.list(context, key) }
        }
    }

    /** rewind：恢复到某个历史点。恢复前先把当前内容压一份「回退前」，保证可再前进回来。 */
    fun restoreCheckpoint(meta: CheckpointMeta) {
        val key = sessionKey()
        scope.safeLaunch {
            val text = withContext(Dispatchers.IO) { EditorCheckpointStore.read(context, key, meta.id) }
            if (text == null) {
                appendOut("\n[快照读取失败: #${meta.id}]\n")
                return@safeLaunch
            }
            if (text == liveText()) {
                appendOut("\n[快照 #${meta.id} 与当前内容一致，无需回退]\n")
                return@safeLaunch
            }
            runCatchingCancellable { withContext(Dispatchers.IO) { EditorCheckpointStore.push(context, key, liveText(), if (zh) "回退前" else "before-rewind") } }
            setCode(text)
            checkpoints = withContext(Dispatchers.IO) { EditorCheckpointStore.list(context, key) }
            appendOut("\n[已回退到快照 #${meta.id} · ${meta.label} · ${meta.lines} 行]\n")
        }
    }


    // ── 查找（支持正则/大小写）──
    // 面板计数用：基于 250ms 节流快照 code（不是 liveText() 的整篇拷贝），且大文本不做扫描。
    // 只用于显示计数/按钮可用态；真正的跳转/替换仍走 currentMatches()（实时文本），
    // 避免「刚打完字立刻点替换」拿 250ms 前的旧偏移改错位置。
    fun matchesInSnapshot(text: String): List<Int> {
        if (findQuery.isEmpty() || text.length > FIND_SCAN_MAX) return emptyList()
        return if (findRegex) {
            runCatching { Regex(findQuery).findAll(text).map { it.range.first }.toList() }.getOrDefault(emptyList())
        } else if (findCaseSensitive) {
            EditorTextOps.findAll(text, findQuery)
        } else {
            EditorTextOps.findAllIgnoreCase(text, findQuery)
        }
    }

    fun currentMatches(): List<Int>? {
        val text = liveText()
        if (findQuery.isEmpty()) return emptyList()
        return if (findRegex) {
            runCatching { Regex(findQuery).findAll(text).map { it.range.first }.toList() }.getOrNull()
        } else if (findCaseSensitive) {
            EditorTextOps.findAll(text, findQuery)
        } else {
            EditorTextOps.findAllIgnoreCase(text, findQuery)
        }
    }

    fun jumpToMatch(dir: Int, cached: List<Int>? = null) {
        // cached 是 UI 层已经算好的命中表：原来每点一次「下一个」都对着全文重跑一遍
        // 正则/查找（8 MiB 的文本上这是几十到上百毫秒的卡顿）。
        val starts = cached ?: currentMatches().orEmpty()
        if (starts.isEmpty()) return
        val cur = tf.selection.start
        val target = if (dir >= 0) starts.firstOrNull { it > cur } ?: starts.first()
        else starts.lastOrNull { it < cur } ?: starts.last()
        tf = TextFieldValue(liveText(), selection = TextRange(target, (target + findQuery.length).coerceAtMost(liveText().length)))
        cm.setSelectionOffsets(target, (target + findQuery.length).coerceAtMost(liveText().length))
    }

    fun replaceCurrentMatch(cached: List<Int>? = null) {
        val starts = cached ?: currentMatches().orEmpty()
        if (starts.isEmpty()) return
        val text = liveText()
        val cur = tf.selection
        val at = starts.firstOrNull { it == cur.start && it + findQuery.length == cur.end } ?: starts.first()
        val newText = text.substring(0, at) + replaceQuery + text.substring(at + findQuery.length)
        setCodeAt(newText, at + replaceQuery.length)
    }

    fun replaceAllMatches(cached: List<Int>? = null) {
        if (findQuery.isEmpty()) return
        val hits = cached?.size ?: currentMatches().orEmpty().size
        val text = liveText()
        val newText = if (findRegex) {
            runCatching { Regex(findQuery).replace(text, replaceQuery) }.getOrDefault(text)
        } else if (findCaseSensitive) {
            text.replace(findQuery, replaceQuery)
        } else {
            Regex(Regex.escape(findQuery), RegexOption.IGNORE_CASE).replace(text, replaceQuery)
        }
        setCode(newText)
        appendOut(if (t.zh) "\n[已替换 $hits 处]\n" else "\n[replaced $hits]\n")
    }

    fun followCursor() {
        // 滚动由 CM 接管（setSel 自带 scrollIntoView），这里只把焦点还给编辑器
        if (!viewerMode) cm.focus()
    }

    fun jumpToLine(n: Int) {
        if (liveText().isEmpty()) return
        val off = EditorTextOps.lineStartOffset(liveText(), n)
        tf = TextFieldValue(liveText(), selection = TextRange(off))
        cm.setSelectionOffsets(off, off)
        followCursor()
    }

    fun moveCaretTo(offset: Int) {
        tf = TextFieldValue(liveText(), selection = TextRange(offset.coerceIn(0, liveText().length)))
        cm.setSelectionOffsets(offset, offset)
    }

    /** 跳到上一个/下一个折叠块的首行（长文件里按方法/对象跳，比滚屏快）。 */
    fun jumpBlock(dir: Int) {
        // 块表由 CM 用语法树/正则现场算（Kotlin 侧不再维护块索引，也就不存在过期问题）
        cm.jumpBlock(dir)
    }

    fun applyTextOp(res: Pair<String, Int>) {
        setCodeAt(res.first, res.second)
    }

    val contentFontSize = if (editorFontSize in 10..24) editorFontSize.sp else AppText.bodyStrong
    // 缩进参考线：只在「不折行」时有意义（折行后竖线与文字的相对位置不再逐行对应）。
    // 默认关：它是可读性辅助，会多画几千条短线，不希望默认吃掉帧预算。
    var showIndentGuides by remember { mutableStateOf(edPrefs.getBoolean("editor_indent_guides", false)) }
    // 当前块卡片：折叠的第三种形态——不改文档内容，只把块的首尾摆出来
    var blockCardOpen by remember { mutableStateOf(false) }
    // 多行同列插入（列编辑）：BasicTextField 只有一个光标，真多光标要自绘布局，
    // 而「这几行同一位置各插一段同样的东西」才是行编辑里天天遇到的需求。
    var multiInsertOpen by remember { mutableStateOf(false) }
    // 批量加同一个注解/修饰符往往连做几行几次，记住上次输入与落点能省掉重复打字
    var multiInsertText by remember { mutableStateOf(edPrefs.getString("editor_multi_insert_text", "") ?: "") }
    var multiInsertAtEnd by remember { mutableStateOf(edPrefs.getBoolean("editor_multi_insert_at_end", false)) }
    // 第三种落点：按绝对列插入（短行补空格）—— 需要视觉对齐时才有用
    var multiInsertUseColumn by remember { mutableStateOf(edPrefs.getBoolean("editor_multi_insert_use_column", false)) }
    var multiInsertColumn by remember { mutableStateOf(edPrefs.getInt("editor_multi_insert_column", 0)) }
    // 光标所在括号块的行范围：参考线用它把「正在改的那块」画成主色，
    // 大纲用它显示每个符号的块区间（折叠的可用替代——不改文档内容，只做导航）。
    val blockLineRange = remember(code, tf.selection.min) {
        if (code.length > 200_000) null else runCatching {
            val blk = EditorCodeIntel.enclosingBlock(code, tf.selection.min) ?: return@runCatching null
            EditorTextOps.lineOf(code, blk.first) to EditorTextOps.lineOf(code, blk.second)
        }.getOrNull()
    }

    // 诊断只覆盖「结构性」问题；>200k 字符的文本跳过——那种体量下每次按键全篇扫描会让光标发涩，
    // 而用户在这种文件里本来也是在找字符串而不是看括号。
    val diagnoseOn = code.length <= 200_000 && mode != CodeHighlighter.Lang.TEXT
    val editorDiags = remember(code, mode, diagnoseOn) {
        if (!diagnoseOn) emptyList()
        else runCatching { EditorCodeIntel.diagnose(code, mode.name) }.getOrDefault(emptyList())
    }
    val editorBracket = remember(code, tf.selection.min, diagnoseOn) {
        if (!diagnoseOn) null else runCatching { EditorCodeIntel.matchBracket(code, tf.selection.min) }.getOrNull()
    }
    fun insertText(s: String) {
        applyTextOp(EditorTextOps.insert(liveText(), tf.selection.min, tf.selection.max, s))
    }

    fun clipboardCopy(cut: Boolean = false) {
        val text = liveText()
        val a = tf.selection.min
        val b = tf.selection.max
        if (a == b) return
        copyToClipboard(context, text.substring(a, b))
        if (cut) applyTextOp(text.substring(0, a) + text.substring(b) to a)
    }

    fun clipboardPaste() {
        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val item = cm.primaryClip?.getItemAt(0) ?: return
        val seg = item.coerceToText(context).toString()
        if (seg.isNotEmpty()) insertText(seg)
    }

    // ── 多 tab ──
    val autosaveFile = remember { File(context.filesDir, "editor_files/autosave.json") }

    LaunchedEffect(Unit) {
        val saved = runCatching { JSONArray(autosaveFile.readText()) }.getOrNull() ?: return@LaunchedEffect
        if (saved.length() == 0) return@LaunchedEffect
        val list = mutableListOf<EditorTab>()
        for (i in 0 until saved.length()) {
            val o = saved.optJSONObject(i) ?: continue
            val m = runCatching { CodeHighlighter.Lang.valueOf(o.optString("mode", "PYTHON")) }.getOrDefault(CodeHighlighter.Lang.PYTHON)
            val codeTxt = o.optString("code")
            // 恢复时磁盘内容未知：会话里带了 savedCode 就按它还原 dirty
            val savedTxt = if (o.optBoolean("savedCodeKnown", false)) o.optString("savedCode", codeTxt) else codeTxt
            list.add(
                EditorTab(
                    name = o.optString("name", if (zh) "草稿" else "Draft"),
                    path = o.optString("path").ifBlank { null },
                    code = codeTxt,
                    mode = m,
                    untitled = o.optBoolean("untitled", true),
                    savedCode = savedTxt,
                )
            )
        }
        if (list.isEmpty()) return@LaunchedEffect
        // 崩溃/被杀后的恢复改成「问一句再恢复」：先读会话元信息，弹框让用户选 恢复 / 忽略
        sessionEntries = withContext(Dispatchers.IO) { EditorSessionStore.load(context) }
        pendingRestore = list
    }
    LaunchedEffect(code, tabs.size) {
        delay(2000)
        // 还没回答「是否恢复上次会话」时不要回写，否则会把待恢复的 autosave.json 冲掉
        if (pendingRestore != null) return@LaunchedEffect
        if (activeTab < tabs.size) {
            tabs = tabs.toMutableList().also { it[activeTab] = it[activeTab].copy(code = code, mode = mode) }
        }
        val savingTabs = tabs
        val activeDirty = code != savedCode
        // 正文写 autosave.json（> 200KB 的标签只留标题，正文省略并标注）；元信息写 SharedPreferences
        runCatchingCancellable {
            withContext(Dispatchers.IO) {
                val arr = JSONArray()
                savingTabs.forEach { tb ->
                    val big = tb.code.length > EditorSessionStore.MAX_INLINE_BYTES
                    arr.put(JSONObject().put("name", tb.name).put("path", tb.path ?: "").put("code", if (big) "" else tb.code)
                        .put("mode", tb.mode.name).put("untitled", tb.untitled).put("omitted", big)
                        .put("savedCodeKnown", !big).put("savedCode", if (big) "" else tb.savedCode))
                }
                com.soreverse.mcp.core.AtomicWrite.text(autosaveFile, arr.toString())
                EditorSessionStore.save(context, savingTabs.mapIndexed { idx, tb ->
                    SessionEntry(
                        name = tb.name,
                        path = tb.path,
                        // 每个标签都有自己的 savedCode 基线，dirty 直接读它
                        dirty = tb.dirty,
                        sizeBytes = tb.code.length.toLong(),
                        omitted = tb.code.length > EditorSessionStore.MAX_INLINE_BYTES,
                    )
                })
            }
        }
    }

    // 自动 checkpoint：文本停止变化 8 秒后压一份（等价「空闲即快照」，绝不逐键写盘）。
    // 内容没变（code == savedCode）不压，避免刚打开就产生一份和内容相同的快照。
    LaunchedEffect(code, currentFilePath) {
        if (code.isBlank() || code == savedCode) return@LaunchedEffect
        delay(8000)
        pushCheckpoint(if (zh) "自动保存" else "auto")
    }

    /** 应用「上次编辑会话」的标签集合（正文来自 autosave.json）。 */
    fun applyRestoredSession(list: List<EditorTab>) {
        if (list.isEmpty()) return
        tabs = list
        activeTab = 0
        val first = list[0]
        code = first.code
        tf = TextFieldValue(first.code, selection = TextRange(first.code.length))
        cm.setText(first.code, first.code.length)
        refreshUndoState()
        // 上次会话里首个标签是脏的，就保持「未保存」标记（savedCode 置空即 dirty）
        savedCode = first.savedCode
        mode = first.mode
        currentFile = if (first.untitled) null else first.name
        currentFilePath = first.path
        val p = first.path
        if (p != null) {
            scope.safeLaunch {
                val st = withContext(Dispatchers.IO) { FileStampUtil.stamp(File(p)) }
                if (st != null) fileStamps[p] = st else fileStamps.remove(p)
            }
        }
        appendOut(if (zh) "\n[已恢复 ${list.size} 个未关闭标签的自动草稿]\n" else "\n[Restored ${list.size} autosaved tab(s)]\n")
    }

    fun snapshotCurrent() {
        if (activeTab >= tabs.size) return
        // 用精确文本：code 是 250ms 节流快照，切标签时直接用它会把最后几次按键丢掉
        val live = liveText()
        tabs = tabs.toMutableList().also { it[activeTab] = it[activeTab].copy(code = live, mode = mode) }
    }

    fun switchTab(i: Int) {
        if (i == activeTab || i !in tabs.indices) return
        snapshotCurrent()
        activeTab = i
        val tb = tabs[i]
        setCode(tb.code)
        // 用标签自己的基线（不是 code）：否则切走再切回，未保存标记会被抹掉
        savedCode = tb.savedCode
        mode = tb.mode
        currentFile = if (tb.untitled) null else tb.name
        currentFilePath = tb.path
        showCompletions = false
    }

    fun closeTab(i: Int) {
        if (i !in tabs.indices) return
        val closing = tabs[i]
        val wasActive = i == activeTab
        val closingCode = if (wasActive) liveText() else closing.code
        // 只有真有未保存改动才落备份：干净的标签也写一份 .bak，会让「回滚」的目标
        // 变成刚关闭那份内容（用户点回滚拿到的不是上一版）。
        if (closingCode.isNotBlank() && closingCode != closing.savedCode) {
            runCatching {
                // 关闭标签留的未保存内容单独放 closed/：混在 backup/ 里会顶掉
                // 「保存前快照」这份行级 diff 基线，下次打开同一文件标记全消失。
                val bakDir = File(context.filesDir, "editor_files/closed").apply { mkdirs() }
                // 文件名消毒 + 带 uid 前缀：草稿名是「草稿/Draft」，直接当文件名会互相覆盖，
                // 按前缀清理时还会把别的标签的备份一起删掉。
                val base = EditorTabs.safeFileBase(closing.name) + "-" + closing.uid.take(8)
                File(bakDir, "$base.${System.currentTimeMillis()}.bak").writeText(closingCode)
                bakDir.listFiles { f -> f.name.startsWith("$base.") }
                    ?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
            }
        }
        val oldActive = activeTab
        val (finalTabs, na) = EditorTabs.close(tabs, oldActive, i, zh)
        tabs = finalTabs
        activeTab = na
        // 关掉的是别的标签、且当前下标没变 → 编辑区内容不变，不要重设：
        // 重设会把光标送回文首、清空撤销栈，而且用的是节流快照（最后几次按键会丢）。
        if (!wasActive && na == oldActive) return
        val tb = finalTabs[na]
        setCode(tb.code)
        savedCode = tb.savedCode
        mode = tb.mode
        currentFile = if (tb.untitled) null else tb.name
        currentFilePath = tb.path
    }

    fun ensureTab(name: String, path: String?) {
        if (path != null) {
            val hit = tabs.indexOfFirst { it.path == path }
            if (hit >= 0) {
                switchTab(hit)
                return
            }
        }
        snapshotCurrent()
        val detected = CodeHighlighter.Lang.fromExt(name.substringAfterLast('.', ""))
        tabs = tabs + EditorTab(name, path, "", detected, path == null, "")
        activeTab = tabs.size - 1
        // 新标签必须把编辑区也清空：只加 tab 不改编辑器，2 秒后的自动会话会把上一个标签的
        // 正文写进这份新标签（读盘失败时最明显：空标签里躺着别的文件的内容）。
        setCode("")
        savedCode = ""
        mode = detected
        currentFile = if (path == null) null else name
        currentFilePath = path
        showCompletions = false
    }

    fun loadWsFile(path: String) {
        scope.safeLaunch {
            val text = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val f = File(path)
                    // 与 SAF 选择路径统一上限：原来是 64 MiB，比 SAF 宽 8 倍。几十 MB 的文本
                    // 塞进 BasicTextField 不是「慢一点」，是整个界面卡死（甚至有 OOM）。
                    when {
                        f.length() > 8L * 1024 * 1024 -> null
                        FileSniff.sniffFile(f) != FileSniff.Kind.TEXT -> null
                        else -> f.readText()
                    }
                }.getOrNull()
            }
            if (text != null) {
                snapshotIfChanged(path)
                val detected = CodeHighlighter.Lang.fromExt(File(path).extension)
                val existing = tabs.indexOfFirst { it.path == path }
                if (existing >= 0) {
                    // 已经打开过：用磁盘内容刷新那个标签并切过去（不再覆盖当前标签）
                    tabs = EditorTabs.update(
                        tabs, existing,
                        code = text, savedCode = text, mode = detected, name = File(path).name,
                    )
                    if (existing != activeTab) switchTab(existing)
                } else {
                    snapshotCurrent()
                    tabs = tabs + EditorTab(File(path).name, path, text, detected, false, text)
                    activeTab = tabs.size - 1
                }
                code = text
                tf = TextFieldValue(text)
                cm.setText(text, text.length)
                refreshUndoState()
                savedCode = text
                currentFilePath = path
                currentFile = File(path).name
                // 记录打开瞬间的文件指纹，供保存前的「外部修改」冲突检测比对（sha256 在 IO 线程算）
                val st = withContext(Dispatchers.IO) { FileStampUtil.stamp(File(path)) }
                if (st != null) fileStamps[path] = st else fileStamps.remove(path)
                mode = detected
                if (detected == CodeHighlighter.Lang.EXT) {
                    CodeHighlighter.activePack = com.soreverse.mcp.core.EditorSyntaxPacks.forExt(File(path).extension)
                }
            } else {
                val kind = withContext(Dispatchers.IO) {
                    runCatchingCancellable { FileSniff.sniffFile(File(path)) }.getOrDefault(FileSniff.Kind.TEXT)
                }
                if (kind != FileSniff.Kind.TEXT) {
                    appendOut("\n[${kind.labelZh} —— ${FileSniff.hint(kind, zh)}]\n")
                } else {
                    appendOut("\n[无法读取: $path]（不存在、无权限，或超过 8 MiB 上限）\n")
                }
            }
        }
    }


    // ── 代码智能 ──
    // 文档内的标识符集合（补全候选）：只在 code 变化时重算一次，避免每键对全文跑正则
    val docSymbols = remember(code) {
        // 补全候选的全篇标识符表：同样挡大文件（2 MB 上每键几十万次匹配，主线程）
        if (code.length > 200_000) emptySet()
        else Regex("\\b([A-Za-z_][A-Za-z0-9_]{2,})\\b").findAll(code).map { it.value }.toSet()
    }

    // JSON 键补全候选：旧实现每次补全都对全文跑 findAll（还重新编译正则），随文档增大线性变慢。
    val docJsonKeys = remember(code) {
        if (code.length > 200_000) emptyList()
        else JSON_DOC_KEY_RE.findAll(code).map { it.groupValues[1] }.distinct().toList()
    }

    fun showCompletionsFor(items: List<JSONObject>, via: String) {
        completions = items
        completionVia = via
        showCompletions = items.isNotEmpty()
    }

    fun requestPythonSmart(kind: String) {
        val script = PythonRuntime.supportScript(context, "completion.py")
        // liveText() 是 editor.text.toString()——每调一次就是一份全文拷贝（大文件几百 KB 起）。
        // 旧实现这里连取 4 次，等于每次打字停顿都白拷三份。
        val text = liveText()
        val caret = tf.selection.start.coerceIn(0, text.length)
        if (kind == "complete" && caret > 0) {
            val prev = text[caret - 1]
            if (prev == '\n' || prev == '\t' || prev == ' ' || prev == '(') { showCompletions = false; return }
        }
        val ln = EditorTextOps.lineOf(text, caret)
        val col = EditorTextOps.columnOf(text, caret)
        if (kind == "complete" && caret > 0) {
            val word = tailWord(text, caret)
            if (word.length >= 2) {
                val local = (PYTHON_WORDS + docSymbols).filter { it.startsWith(word) && it != word }
                    .sorted().take(24)
                    .map { JSONObject().put("name", it).put("type", "local").put("doc", if (zh) "本地即时补全" else "instant local") }
                if (local.isNotEmpty()) {
                    completions = local
                    completionVia = if (zh) "补全 (本地词表)" else "Completion (local)"
                    showCompletions = true
                }
            }
        }
        completing = true
        scope.safeLaunch {
            val items = mutableListOf<JSONObject>()
            var via = "jedi"
            val lspOk = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    if (!LspClient.ensureStarted(context)) return@runCatchingCancellable false
                    LspClient.didChange(text)
                    when (kind) {
                        "complete" -> {
                            via = "LSP"
                            LspClient.completion(ln - 1, col - 1).forEach {
                                items.add(JSONObject().put("name", it.label).put("type", it.kind)
                                    .put("doc", if (it.detail.isNotBlank()) "${it.detail} · ${it.doc}" else it.doc))
                            }
                            true
                        }
                        "hover" -> {
                            via = "LSP"
                            LspClient.hover(ln - 1, col - 1)?.let {
                                items.add(JSONObject().put("name", "hover").put("type", "LSP").put("doc", it))
                            }
                            true
                        }
                        else -> false
                    }
                }.getOrDefault(false)
            }
            if (!lspOk || kind == "defs") {
                val script2 = script
                if (script2 == null) {
                    completing = false
                    appendOut("\n[代码智能不可用：内置 Python 未就绪]\n")
                    return@safeLaunch
                }
                via = if (kind == "defs") "jedi" else "jedi (LSP 回退)"
                val payload = JSONObject().put("code", text).put("line", ln).put("col", col).put("kind", kind)
                val r = withContext(Dispatchers.IO) {
                    PythonRuntime.run(context, payload.toString(), args = listOf(script2), timeoutSec = 30)
                }
                runCatching {
                    val out = r.output.trim()
                    val start = out.indexOf('[')
                    val end = out.lastIndexOf(']')
                    if (start >= 0 && end > start) {
                        val arr = JSONArray(out.substring(start, end + 1))
                        for (i in 0 until arr.length()) items.add(arr.getJSONObject(i))
                    }
                }
            }
            completing = false
            when (kind) {
                "complete" -> {
                    completions = items.filter { it.optString("name") != "__error__" }
                    completionVia = "补全 ($via)"
                    showCompletions = completions.isNotEmpty()
                    val err = items.firstOrNull { it.optString("name") == "__error__" }
                    if (err != null) appendOut("\n[jedi] ${err.optString("doc")}\n")
                }
                else -> {
                    appendOut("\n── 代码智能 ($via) ──\n")
                    if (items.isEmpty()) appendOut("(无结果)\n")
                    items.forEach { c -> appendOut("${c.optString("name")} [${c.optString("type")}] ${c.optString("doc").lineSequence().firstOrNull().orEmpty()}\n") }
                }
            }
        }
    }

    fun shellCompletions(): List<JSONObject> {
        val word = tailWord(liveText(), tf.selection.start, "-.")
        return SHELL_CMDS.filter { it.first.startsWith(word) && it.first != word }
            .take(30)
            .map { JSONObject().put("name", it.first).put("type", "cmd").put("doc", it.second) }
    }

    fun jsonKeyCompletions(): List<JSONObject> {
        val text = liveText()
        var s = tf.selection.start.coerceIn(0, text.length)
        // 与旧正则一致：允许光标停在 key 的收尾引号之后
        if (s > 0 && text[s - 1] == '"') s--
        val word = tailWord(text, s, "-.")
        val keys = docJsonKeys
        return keys.filter { it.startsWith(word) && it != word }.take(30)
            .map { JSONObject().put("name", it).put("type", "key").put("doc", if (zh) "文档中已有的键" else "existing key") }
    }

    fun requestDiagnostics() {
        scope.safeLaunch {
            val ok = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    if (!LspClient.ensureStarted(context)) return@runCatchingCancellable false
                    LspClient.didChange(liveText())
                    kotlinx.coroutines.delay(1200)
                    true
                }.getOrDefault(false)
            }
            if (!ok) {
                // 没配置/没启动语言服务器 ≠ 没有问题：旧实现会输出「（无诊断问题）」，误导
                appendOut(
                    "\n── 诊断 (LSP) ──\n[LSP 未启动] 到「设置 → 编辑器 → LSP」配置语言服务器后重试；" +
                        "内置的结构性检查（括号/语法）在编辑时实时显示\n"
                )
                return@safeLaunch
            }
            val diags = LspClient.takeDiagnostics()
            // 同时把诊断画到编辑器里（整行波浪线）：只在控制台里列文字太远，
            // 原来的自绘红底已经随 BasicTextField 一起去掉了。
            cm.setDiagnostics(
                diags.map {
                    CmDiag(
                        line1 = it.line,
                        severity = when (it.severity) {
                            "E" -> CmDiag.ERROR
                            "W" -> CmDiag.WARNING
                            else -> CmDiag.INFO
                        },
                        message = it.message,
                    )
                },
            )
            appendOut("\n── 诊断 (LSP) ──\n")
            if (diags.isEmpty()) appendOut("（无诊断问题）\n")
            diags.forEach { appendOut("[${it.severity}] 行 ${it.line}: ${it.message}\n") }
        }
    }

    fun requestCompletion(kind: String) {
        when (mode) {
            CodeHighlighter.Lang.PYTHON -> if (kind == "diag") requestDiagnostics() else requestPythonSmart(kind)
            CodeHighlighter.Lang.SHELL -> if (kind == "complete") showCompletionsFor(shellCompletions(), if (zh) "补全 (shell 命令表)" else "Completion (shell commands)")
            CodeHighlighter.Lang.JSON -> if (kind == "complete") showCompletionsFor(jsonKeyCompletions(), if (zh) "补全 (文档已有键)" else "Completion (keys in doc)")
            else -> {}
        }
    }

    fun insertCompletion(name: String) {
        val text = liveText()
        val s = tf.selection.start.coerceIn(0, text.length)
        val wordStart = s - tailWord(text, s).length
        setCodeAt(text.substring(0, wordStart) + name + text.substring(s), wordStart + name.length)
        showCompletions = false
    }

    LaunchedEffect(lastInputAt) {
        if (lastInputAt == 0L) return@LaunchedEffect
        delay(500)
        requestCompletion("complete")
    }

    // key 用 pendingPath 本身：编辑器常驻不销毁，LaunchedEffect(Unit) 只会跑一次，
    // 第二次从外部跳进来就没反应了。
    LaunchedEffect(EditorBridge.pendingPath.value) {
        val p = EditorBridge.pendingPath.value ?: return@LaunchedEffect
        EditorBridge.pendingPath.value = null
        loadWsFile(p)
    }

    // ── Python REPL / Shell ──
    fun stopSession() {
        val p = sessionProc
        sessionProc = null
        sessionActive = false
        runCatching { p?.destroy() }
    }

    // Python REPL 会话同理：页面销毁时要 shutdown，否则 python3 -i 子进程常驻
    DisposableEffect(Unit) { onDispose { stopSession() } }
    fun startSession() {
        stopSession()
        val python = PythonRuntime.pythonPath(context) ?: return
        val proc = runCatching {
            ProcessBuilder(python, "-i").redirectErrorStream(true).apply {
                environment()["PYTHONUNBUFFERED"] = "1"
                environment()["HOME"] = File(python).parentFile.parentFile.absolutePath
            }.start()
        }.getOrNull() ?: return
        sessionProc = proc
        sessionActive = true
        Thread {
            try {
                readChildText(proc.inputStream, { sessionProc === proc }) { chunk ->
                    val text = chunk.replace("$marker\n", "").replace(marker, "")
                    appendOut(text)
                }
            } catch (_: Exception) {
            } finally {
                if (sessionProc === proc) { sessionActive = false; sessionProc = null }
            }
        }.apply { isDaemon = true }.start()
    }
    fun writeToSession(cmd: String) {
        val proc = sessionProc ?: return
        try {
            proc.outputStream.write((cmd + "\n").toByteArray(Charsets.UTF_8)); proc.outputStream.flush()
            proc.outputStream.write(("print('$marker')\n").toByteArray(Charsets.UTF_8)); proc.outputStream.flush()
        } catch (_: Exception) { sessionActive = false; sessionProc = null }
    }
    fun sendRepl(cmd: String) {
        if (cmd.isBlank() || !sessionActive) return
        if (Regex("^\\s*[!$]?\\s*pip3?\\b").containsMatchIn(cmd)) {
            replInput = ""
            appendOut(
                "\n[内置 Python 只带标准库，没有 pip]\n" +
                    "装第三方包：在 shell 里用系统 Python（pip3 install xxx），或推到 Linux rootfs 里 pip install\n"
            )
            return
        }
        replInput = ""
        appendOut(">>> $cmd\n")
        writeToSession(cmd)
    }
    fun shellExec(cmd: String) {
        if (cmd.isBlank()) return
        replInput = ""
        appendOut("\n$ $cmd\n")
        busy = true
        scope.safeLaunch {
            try {
                val r = withContext(Dispatchers.IO) {
                    if (PermissionManager.isRootAvailable() || PermissionManager.isShizukuGranted()) {
                        RootShell.exec(cmd, timeoutSec = 30)
                    } else {
                        execShellCaptured(cmd)
                    }
                }
                appendOut(r.stdout.ifEmpty { "(无输出, exit=${r.code})" } + "\n")
            } finally {
                busy = false
            }
        }
    }

    fun runCode() {
        // 执行/格式化都是「把当前内容送出去」，必须用精确文本而不是 250ms 前的节流快照
        val live = liveText()
        if (live.isBlank()) return
        panel = EditorPanel.CONSOLE
        when (mode) {
            CodeHighlighter.Lang.PYTHON -> {
                if (!sessionActive) startSession()
                sessionProc ?: run { appendOut("\n[内置 Python 不可用]\n"); return }
                busy = true
                scope.safeLaunch {
                    try {
                        val path = withContext(Dispatchers.IO) {
                            val dir = File(context.filesDir, "editor_files").apply { mkdirs() }
                            // 清掉旧的运行临时文件（保留最近 4 份）：原来只写不删，长期占私有目录
                            runCatching {
                                dir.listFiles { f -> f.name.startsWith("_run_") && f.name.endsWith(".py") }
                                    ?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach { it.delete() }
                            }
                            val f = File(dir, "_run_${System.currentTimeMillis()}.py")
                            f.writeText(live); f.absolutePath
                        }
                        appendOut("\n── 运行 Python ──\n")
                        // 原来是 r'...' 里塞 \' —— raw string 不处理反斜杠转义，路径含 ' 时是语法错误。
                        // 改成普通字符串转义 + 显式 utf-8（内置 Python 的 locale 未必是 UTF-8）。
                        val pyPath = path.replace("\\", "\\\\").replace("'", "\\'")
                        writeToSession("exec(open('$pyPath', encoding='utf-8').read())")
                    } finally {
                        busy = false
                    }
                }
            }
            CodeHighlighter.Lang.SHELL -> {
                busy = true
                appendOut("\n── 运行 Shell ──\n")
                scope.safeLaunch {
                    try {
                        val r = withContext(Dispatchers.IO) {
                            if (PermissionManager.isRootAvailable() || PermissionManager.isShizukuGranted()) {
                                RootShell.exec(live, timeoutSec = 30)
                            } else {
                                execShellCaptured(live)
                            }
                        }
                        appendOut(r.stdout.ifEmpty { "(无输出, exit=${r.code})" } + "\n")
                    } finally {
                        busy = false
                    }
                }
            }
            CodeHighlighter.Lang.JSON -> {
                // 这里只做校验 + 预览：真正写回正文的是命令「格式化」（line.format）。
                // 原来说「已格式化」并倒出整份 JSON，既误导又把控制台刷满。
                val formatted = EditorTextOps.formatJson(live)
                if (formatted != null) {
                    val head = formatted.lines().take(40).joinToString("\n")
                    appendOut("\n✅ JSON 有效（预览前 40 行；写回正文请执行命令「格式化」）\n$head\n")
                } else appendOut("\n❌ JSON 无效\n")
            }
            CodeHighlighter.Lang.TEXT -> appendOut("\n[文本模式] ${live.lines().size} 行 / ${live.length} 字符\n")
            else -> appendOut(
                when (mode) {
                    CodeHighlighter.Lang.SMALI -> "\n[Smali] 语法检查请用 taffy_apk_rebuild(build) 的 smali 汇编；运行请在终端/工作区完成\n"
                    CodeHighlighter.Lang.C -> "\n[C/C++] 无本地编译器——可在终端（Linux 环境 rootfs 内 gcc/clang）或插件中编译\n"
                    CodeHighlighter.Lang.JAVA -> "\n[Java/Kt] 无本地编译器——可在终端（rootfs 内 javac/kotlinc）编译\n"
                    CodeHighlighter.Lang.XML -> "\n[XML] ${live.lines().size} 行（Manifest 修改请用 taffy_apk_manifest_edit）\n"
                    else -> "\n[Markdown] ${live.lines().size} 行 / ${live.length} 字符\n"
                }
            )
        }
    }

    var aiBusy by remember { mutableStateOf(false) }

    fun requestAiAssist(question: String = "解释这段代码的功能、潜在问题，并给出改进建议（含代码）。") {
        if (liveText().isBlank()) { appendOut("\n[AI] 代码为空，先写点内容\n"); return }
        // 每次请求前读一次配置：旧实现用 remember 缓存的 aiReady，改完 AI 配置要退出重进才生效
        val cfgNow = EditorAiHelper.config(SettingsStore(context))
        if (!runCatching { EditorAiHelper.isReady(cfgNow) }.getOrDefault(false)) {
            appendOut("\n[AI 未配置] 到「设置 → AI」填端点 / Key / 模型后再试\n")
            return
        }
        aiBusy = true
        panel = EditorPanel.CONSOLE
        appendOut("\n── 🤖 AI 助手 ──\n[发送中] $question\n")
        scope.safeLaunch {
            val r = withContext(Dispatchers.IO) {
                runCatchingCancellable { EditorAiHelper.ask(EditorAiHelper.config(SettingsStore(context)), liveText(), question, mode.name.lowercase()) }
            }
            aiBusy = false
            r.onSuccess { appendOut("$it\n") }
                .onFailure { appendOut("[AI 请求失败] ${it.message}\n（检查 AI 深度分析页的端点/Key/模型配置与网络）\n") }
        }
    }

    /** 真正落盘（冲突对话框的「覆盖」也走这里；forcePath 用于另存为新副本）。 */
    fun writeCurrentFile(forcePath: String? = null) {
        val text = liveText()
        // Compose 状态在 IO 线程里读拿到的是「进快照那一刻」的值，统一在主线程先取好
        val targetPath = forcePath ?: currentFilePath
        val curTab = tabs.getOrNull(activeTab)
        val ext = mode.ext
        scope.safeLaunch {
            // 返回值带「是否真的写成功」：以前不管成败都把 savedCode 设成新内容，
            // 写失败时界面显示已保存、退出也不提示，等于骗用户。
            // 第三项是「这次到底写到了哪个路径」：新建的草稿文件必须被记住，
            // 否则下一次「保存」又会按时间戳新建一份（用户看到的是同一份内容到处是副本）。
            val (ok, result, savedPath) = withContext(Dispatchers.IO) {
                val target = targetPath
                if (target != null && (forcePath != null || File(target).isFile)) {
                    snapshotIfChanged(target)
                    // 原子写：先写同目录临时文件再 rename。直接 writeText 会先把原文件截断，
                    // 写到一半被杀（大文件 / 存储满）就只剩 0 字节或半截内容。
                    val written = com.soreverse.mcp.core.AtomicWrite.text(File(target), text)
                    if (written) {
                        // 写完刷新指纹，避免下一次保存把自己刚写的当成外部修改
                        val fresh = FileStampUtil.stamp(File(target))
                        if (fresh != null) fileStamps[target] = fresh else fileStamps.remove(target)
                        Triple(true, "已保存到工作区: $target", target)
                    } else {
                        Triple(false, "写回失败（无权限？用 root/Termux 或改为另存）", null)
                    }
                } else {
                    val dir = File(context.filesDir, "editor_files").apply { mkdirs() }
                    // 首次落盘按标签 uid 起名：拿「草稿 / Draft」当文件名，多份草稿会互相覆盖
                    // （关标签时的备份早已按 uid 消毒，这里一直漏着）。
                    val base = "draft-" + (curTab?.uid?.take(8) ?: System.currentTimeMillis().toString())
                    val f = File(dir, "$base.$ext")
                    // 私有目录同样原子写：这是用户的草稿，写坏就是直接丢内容
                    val written = com.soreverse.mcp.core.AtomicWrite.text(f, text)
                    Triple(written, if (written) "已保存: ${f.absolutePath}" else "保存失败（私有目录不可写？）",
                        if (written) f.absolutePath else null)
                }
            }
            if (ok) {
                savedCode = text
                if (savedPath != null && savedPath != currentFilePath) {
                    // 记住落点（另有另存/工作区路径时同步文件名与 untitled 标记）
                    currentFilePath = savedPath
                    currentFile = File(savedPath).name
                    val fresh = withContext(Dispatchers.IO) { FileStampUtil.stamp(File(savedPath)) }
                    if (fresh != null) fileStamps[savedPath] = fresh else fileStamps.remove(savedPath)
                    tabs = EditorTabs.update(
                        tabs, activeTab, code = text, savedCode = text,
                        name = File(savedPath).name, path = savedPath, untitled = false,
                    )
                } else {
                    tabs = EditorTabs.update(tabs, activeTab, code = text, savedCode = text)
                }
            }
            appendOut("\n[$result]\n")
            pushCheckpoint(if (zh) "手动保存" else "manual save")
            refreshRecent()
        }
    }

    /** 冲突时「另存为新副本」：写到 editor_files/<名字>-<时间戳>.<扩展名>，原文件一个字不动。 */
    fun saveAsNewCopy() {
        val srcPath = pendingConflict?.path
        pendingConflict = null
        val srcName = if (srcPath != null) File(srcPath).name else (currentFile ?: "file.${mode.ext}")
        val base = srcName.substringBeforeLast('.', srcName)
        val ext = srcName.substringAfterLast('.', mode.ext)
        val text = liveText()
        scope.safeLaunch {
            val target = File(File(context.filesDir, "editor_files").apply { mkdirs() }, "$base-${System.currentTimeMillis()}.$ext")
            val ok = withContext(Dispatchers.IO) { com.soreverse.mcp.core.AtomicWrite.text(target, text) }
            if (ok) {
                savedCode = text
                currentFile = target.name
                currentFilePath = target.absolutePath
                val fresh = withContext(Dispatchers.IO) { FileStampUtil.stamp(target) }
                if (fresh != null) fileStamps[target.absolutePath] = fresh
                tabs = EditorTabs.update(
                    tabs, activeTab,
                    code = text, savedCode = text, name = target.name,
                    path = target.absolutePath, untitled = false,
                )
                appendOut("\n[已另存为副本: ${target.absolutePath}]\n")
                pushCheckpoint(if (zh) "另存" else "save-as")
                refreshRecent()
            } else {
                appendOut("\n[另存失败: ${target.absolutePath}]\n")
            }
        }
    }

    /** 保存入口（工具条 💾 / 命令 save / 命令面板都走这里）：先查「外部修改」冲突，再落盘。 */
    fun saveFile() {
        if (liveText().isBlank()) return
        scope.safeLaunch {
            val target = currentFilePath
            if (target != null) {
                val known = fileStamps[target]
                // 算 sha256 可能读整文件，必须离开主线程
                val cur = withContext(Dispatchers.IO) { FileStampUtil.stamp(File(target)) }
                if (FileStampUtil.changed(known, cur)) {
                    // 打开后文件被外部（MCP 工具 / 终端 / git）改过 —— 交给用户三选一
                    pendingConflict = SaveConflict(target, known, cur)
                    return@safeLaunch
                }
            }
            writeCurrentFile()
        }
    }

    fun loadFile(name: String) {
        scope.safeLaunch {
            val dir = File(context.filesDir, "editor_files")
            // name 来自「最近文件」/会话恢复：先钉死在 editor_files 内（防 ../ 穿越），
            // 再走与工作区打开一致的闸门（8 MiB + 文本嗅探）——原来一个裸 readText() 什么都不挡。
            val paths = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val d = dir.canonicalPath
                    val f = File(dir, name).canonicalPath
                    if (!f.startsWith(d + File.separator)) null else d to f
                }.getOrNull()
            }
            if (paths == null) {
                appendOut("\n[拒绝打开: $name（不在编辑器目录内）]\n")
                return@safeLaunch
            }
            val (_, canonical) = paths
            val file = File(canonical)
            val text = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    when {
                        file.length() > 8L * 1024 * 1024 -> null
                        FileSniff.sniffFile(file) != FileSniff.Kind.TEXT -> null
                        else -> file.readText()
                    }
                }.getOrNull()
            }
            if (text != null) {
                setCode(text)
                savedCode = text
                currentFile = file.name
                // 记住完整路径：不记的话「保存」会把它当草稿再新建一份
                currentFilePath = canonical
                val ext = file.name.substringAfterLast('.', "")
                val detected = CodeHighlighter.Lang.fromExt(ext)
                mode = detected
                if (detected == CodeHighlighter.Lang.EXT) {
                    CodeHighlighter.activePack = com.soreverse.mcp.core.EditorSyntaxPacks.forExt(ext)
                }
                val fresh = withContext(Dispatchers.IO) { FileStampUtil.stamp(file) }
                if (fresh != null) fileStamps[canonical] = fresh else fileStamps.remove(canonical)
                tabs = EditorTabs.update(
                    tabs, activeTab,
                    code = text, savedCode = text, mode = detected,
                    name = file.name, path = canonical, untitled = false,
                )
            } else {
                appendOut("\n[无法读取: $name]（不存在、非文本，或超过 8 MiB 上限）\n")
            }
        }
    }

    fun rollbackLatest() {
        val name = currentFile
        if (name == null) { appendOut("\n[先打开或保存一个文件]\n"); return }
        val cur = tabs.getOrNull(activeTab)
        // 备份有两套命名：保存前快照写「<消毒名>.<时间戳>.bak」，关闭标签写「<消毒名>-<uid8>.<时间戳>.bak」。
        // 旧实现只匹配后者，导致「保存前的那份备份」永远回滚不到。
        val fileBase = EditorTabs.safeFileBase(cur?.name ?: name)
        val tabBase = if (cur != null) fileBase + "-" + cur.uid.take(8) else fileBase
        // 两类备份在两个目录：backup/（保存前快照，兼 diff 基线）、closed/（关闭标签的未保存内容）
        val latest = listOf("backup", "closed").flatMap { sub ->
            File(context.filesDir, "editor_files/$sub").listFiles { f ->
                f.name.endsWith(".bak") && (f.name.startsWith("$fileBase.") || f.name.startsWith("$tabBase."))
            }?.toList().orEmpty()
        }.maxByOrNull { it.lastModified() }
        if (latest == null) { appendOut("\n[没有可回滚的备份]\n") } else {
            scope.safeLaunch {
                val text = withContext(Dispatchers.IO) { runCatchingCancellable { latest.readText() }.getOrNull() }
                if (text != null) { setCode(text); appendOut("\n[已回滚到备份: ${latest.name}]\n") }
            }
        }
    }

    fun newFile() {
        // 新开一个标签：旧实现直接覆盖当前标签，等于把当前未保存内容扔掉
        snapshotCurrent()
        tabs = tabs + EditorTab(if (zh) "草稿" else "Draft", null, "", mode, true, "")
        activeTab = tabs.size - 1
        setCode(""); savedCode = ""; currentFile = null; currentFilePath = null; showCompletions = false
    }

    fun performJump(raw: String) {
        val s = raw.trim()
        if (s.isEmpty()) return
        val off = when {
            s.startsWith("0x", true) -> s.substring(2).toLongOrNull(16)
            s.startsWith("@") -> s.substring(1).toLongOrNull(16)
            DIGITS_ONLY.matches(s) && s.length >= 4 -> s.toLongOrNull()
            else -> null
        }
        if (off != null) {
            val text = liveText()
            val bytes = text.toByteArray(Charsets.UTF_8)
            val targetByte = off.coerceIn(0L, bytes.size.toLong()).toInt()
            // 按码点算 UTF-8 长度：原来每个字符都 toString().toByteArray() —— 一个 8 MB 的
            // 文件跳一次偏移会临时分配几百万个小数组。
            var consumed = 0
            var charIdx = 0
            while (charIdx < text.length && consumed < targetByte) {
                val c = text[charIdx]
                consumed += when {
                    c.code < 0x80 -> 1
                    c.code < 0x800 -> 2
                    Character.isHighSurrogate(c) -> {
                        charIdx++   // 代理对占两个 char / 四个字节，一起跳过
                        4
                    }
                    else -> 3
                }
                charIdx++
            }
            moveCaretTo(charIdx)
            appendOut("\n[跳转 偏移 0x${off.toString(16)} → 行 ${EditorTextOps.lineOf(text, charIdx)}, 列 ${EditorTextOps.columnOf(text, charIdx)}]\n")
            followCursor()
            return
        }
        val lineNo = s.removePrefix(":").removePrefix("L").removePrefix("l").toIntOrNull()
        if (lineNo != null && lineNo > 0) { jumpToLine(lineNo); return }
        val all = outlineOf(liveText(), mode)
        val hit = all.firstOrNull { it.name.equals(s, true) } ?: all.firstOrNull { it.name.contains(s, true) }
        if (hit != null) { jumpToLine(hit.line); appendOut("\n[跳转符号 ${hit.name} @ 行 ${hit.line}]\n") }
        else appendOut("\n[无法解析跳转目标: $s]\n")
    }

    LaunchedEffect(output) { runCatching { consoleScroll.scrollTo(consoleScroll.maxValue) } }

    // ── 命令宿主：把页面能力暴露给 EditorCommands / EditorTextActions ──
    val host = object : EditorHost {
        override val text get() = liveText()
        override val selStart get() = tf.selection.min
        override val selEnd get() = tf.selection.max
        override val lang get() = mode
        override val canUndo get() = undoable
        override val canRedo get() = redoable
        override val zh get() = t.zh
        // 不需要手动记账：程序化编辑走 Content.replace，编辑器的 UndoManager 自己记
        override fun recordUndo() { }
        override fun setText(newText: String, caret: Int) = setCodeAt(newText, caret)
        override fun say(msg: String) = appendOut("\n$msg\n")
        override fun flag(name: String): Boolean = when (name) {
            "linenums" -> showLineNumbers
            "readonly" -> readOnly
            "windowed" -> viewerMode
            "keys" -> showExtraKeys
            "pairs" -> autoPair
            "autoindent" -> autoIndent
            "wrap" -> softWrap
            "guides" -> showIndentGuides
            else -> false
        }

        override fun act(id: String) {
            when (id) {
                "undo" -> doUndo()
                "redo" -> doRedo()
                "copy" -> clipboardCopy(false)
                "cut" -> clipboardCopy(true)
                "paste" -> clipboardPaste()
                "selectall" -> { tf = TextFieldValue(liveText(), TextRange(0, liveText().length)); cm.setSelectionOffsets(0, liveText().length) }
                "save" -> saveFile()
                "open" -> loadLauncher.launch(arrayOf("text/plain", "text/x-python", "application/json", "*/*"))
                "new" -> newFile()
                "rollback" -> rollbackLatest()
                "find" -> showFind = true
                "jump" -> showJump = true
                "packs" -> showPackManager = true
                "toggle:linenums" -> showLineNumbers = !showLineNumbers
                "toggle:readonly" -> readOnly = !readOnly
                "toggle:windowed" -> { viewerManual = true; viewerMode = !viewerMode }
                "toggle:keys" -> showExtraKeys = !showExtraKeys
                "toggle:pairs" -> {
                    autoPair = !autoPair
                    persistBool("editor_auto_pair", autoPair)
                    appendOut(if (autoPair) "\n[自动补右括号: 开]\n" else "\n[自动补右括号: 关]\n")
                }
                "toggle:guides" -> {
                    showIndentGuides = !showIndentGuides
                    persistBool("editor_indent_guides", showIndentGuides)
                    appendOut(
                        when {
                            else -> "\n[缩进参考线已由编辑器库的代码折叠取代，不再单独绘制]\n"
                        }
                    )
                }
                "toggle:wrap" -> {
                    softWrap = !softWrap
                    persistBool("editor_soft_wrap", softWrap)
                    appendOut(if (softWrap) "\n[自动换行: 开]\n" else "\n[自动换行: 关（横向滚动）]\n")
                }
                "toggle:autoindent" -> {
                    autoIndent = !autoIndent
                    persistBool("editor_auto_indent", autoIndent)
                    appendOut(if (autoIndent) "\n[回车自动缩进: 开]\n" else "\n[回车自动缩进: 关]\n")
                }
                "nav:bracket" -> {
                    val m = editorBracket
                    if (m == null) appendOut("\n[光标不在括号旁]\n") else moveCaretTo(m.close)
                }
                "nav:blockcard" -> blockCardOpen = true
                "line:multiinsert" -> multiInsertOpen = true
                // 折叠：sora 没有隐藏行内核，这三条命令已置灰（分支保留给旧工具条配置兜底）
                "fold:all" -> cm.foldAll()
                "fold:none" -> cm.unfoldAll()
                "fold:current" -> cm.toggleFoldAtCursor()
                "nav:prevblock" -> jumpBlock(-1)
                "nav:nextblock" -> jumpBlock(1)
                "nav:block" -> {
                    val blk = EditorCodeIntel.enclosingBlock(liveText(), tf.selection.min)
                    if (blk == null) appendOut("\n[光标不在括号块内]\n")
                    else {
                        tf = TextFieldValue(liveText(), TextRange(blk.first, (blk.second + 1).coerceAtMost(liveText().length)))
                        cm.setSelectionOffsets(blk.first, (blk.second + 1).coerceAtMost(liveText().length))
                        followCursor()
                    }
                }
                "ai:complete" -> requestCompletion("complete")
                "ai:hover" -> requestCompletion("hover")
                "ai:defs" -> requestCompletion("defs")
                "ai:diag" -> requestCompletion("diag")
                "ai:ask" -> requestAiAssist()
                "panel:console" -> panel = EditorPanel.CONSOLE
                "panel:files" -> panel = EditorPanel.FILES
                "panel:outline" -> panel = EditorPanel.OUTLINE
            }
        }
    }

    // ══════════════════════ UI ══════════════════════
    val dirty = code != savedCode
    // 换文件后不能留着上一个文件的波浪线
    LaunchedEffect(currentFile) { cm.setDiagnostics(emptyList()) }
    // 未保存状态暴露给 MainActivity（切换底部导航时做「离开前确认」）：
    // 旧实现只看当前标签，后台标签有改动时切走不会提示。
    val anyTabDirty = dirty || tabs.any { it.dirty }
    LaunchedEffect(anyTabDirty) { EditorSession.dirty = anyTabDirty }
    LaunchedEffect(Unit) { EditorSession.confirmOnExit = EditorCommands.confirmOnExit(context) }
    // 光标行列由 onCursorMoved 回传：原来每次重组都对着 liveText() 从头扫到光标，
    // 2 MB 文件里这就是每帧几十万次字符比较。
    var curLn by remember { mutableStateOf(1) }
    var curCol by remember { mutableStateOf(1) }
    // 大纲要对全篇跑正则：2 MB 的文件每 250 ms 一遍会明显拖慢输入。
    // 与 blockLineRange / diagnose 一致加 200k 闸门，超限就不出大纲（面板里会说明原因）。
    val outline = remember(code, mode) {
        if (code.length > 200_000) emptyList() else outlineOf(code, mode)
    }
    // 三色差异标记：remember 一次。每次重组 new 一个 map 会让渲染层里的
    // remember(markColors) 失效，进而每帧重算 diffLines。
    val markColors = remember {
        mapOf(
            EditorDiffMarks.Mark.ADDED to AppPalette.green.copy(alpha = 0.13f),
            EditorDiffMarks.Mark.MODIFIED to AppPalette.orange.copy(alpha = 0.15f),
            EditorDiffMarks.Mark.DELETED to AppPalette.red.copy(alpha = 0.15f),
        )
    }
    val toolbarIds = remember(toolbarVersion, context) { EditorCommands.order(context) }
    val textActions = EditorTextActions.all()
    val matchCount = remember(findQuery, code, findRegex, findCaseSensitive, showFind) {
        if (!showFind) emptyList() else matchesInSnapshot(code)
    }
    // 超大文本：计数不扫描（显示「文本过大」），但跳转/替换按钮仍走实时匹配，不限制功能
    val findScanTooLarge = showFind && findQuery.isNotEmpty() && code.length > FIND_SCAN_MAX
    // 行级改动标记（以最近一次备份为基线；IO 放到后台）
    val marks by produceState<Map<Int, EditorDiffMarks.Mark>>(emptyMap(), code, currentFile) {
        // 每个按键都读一次备份文件 + 全量 diff 太浪费；400 ms 内没有新输入才算一次
        delay(400)
        value = withContext(Dispatchers.IO) { EditorDiffMarks.marksFor(context, currentFile, code) }
    }

    // ── CM → Compose 的同步 ──
    // 打字/粘贴产生的文本走「节流快照」进 code：派生计算（大纲、差异、计数）每 250ms 才跑一次，
    // 而不是每键一次全量正则扫描。选区单独进 tf —— 它很小，光标移动只影响读它的少数控件。
    LaunchedEffect(cm.snapText.value) {
        val snap = cm.snapText.value
        if (code != snap) {
            // 只有「文本变长」才算一次输入：删字 / 等长替换（改一个字）后弹补全是最烦人的
            val grew = snap.length > code.length
            code = snap
            if (grew) lastInputAt = System.currentTimeMillis()
        }
    }
    val cmSelNow = cm.sel.value
    LaunchedEffect(cmSelNow) {
        curLn = cmSelNow.line
        curCol = cmSelNow.col
        if (tf.selection.min != cmSelNow.min || tf.selection.max != cmSelNow.max) {
            // tf 现在只承载选区（全文读取一律走 liveText()），用节流快照即可，
            // 免得每次光标移动都对 1 MB 文本做一次 toString
            tf = TextFieldValue(code, TextRange(cmSelNow.min, cmSelNow.max))
        }
    }
    // 语言 / 行号 / 折行 / 差异标记：全部交给 CM 的扩展重新配置
    LaunchedEffect(showLineNumbers) { cm.setGutter(showLineNumbers) }
    LaunchedEffect(softWrap) { cm.setWordWrap(softWrap) }
    LaunchedEffect(marks) {
        cm.setDiffMarks(
            marks.map { (line, m) ->
                Triple(
                    line,
                    when (m) {
                        EditorDiffMarks.Mark.ADDED -> "add"
                        EditorDiffMarks.Mark.MODIFIED -> "mod"
                        else -> "del"
                    },
                    "",
                )
            },
        )
    }

    // ══════════════════════ UI：Xed-Editor 骨架 ══════════════════════
    // 版式逐项照 Xed-Editor（MainContent.kt + tabs/editor/EditorTab.kt）：
    //   ① TopAppBar：☰（文件抽屉）+ 命令动作（48dp 一项，按可用宽度裁切）+ MoreVert 溢出
    //   ② PrimaryScrollableTabRow(edgePadding = 0, divider = {}) + HorizontalDivider
    //   ③ 内容 Column：搜索面板 → 进度条 → 编辑器(weight = 1) → ExtraKeys
    // Xed 的顶栏 title 为空（动作条优先占宽），文件名交给页签条。
    val findFocus = remember { FocusRequester() }
    LaunchedEffect(showFind) { if (showFind) runCatching { findFocus.requestFocus() } }
    // 正则是否合法只取决于 pattern，别每次重组都跑一遍全文匹配
    val regexErr = remember(showFind, findQuery, findRegex) {
        showFind && findRegex && findQuery.isNotEmpty() && runCatching { Regex(findQuery) }.isFailure
    }
    val hitIndex = remember(matchCount, tf.selection.start) {
        val k = matchCount.indexOfFirst { it >= tf.selection.start }
        if (k < 0) matchCount.size else k
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        // ── ① 顶栏 ──
        TopAppBar(
            windowInsets = WindowInsets(0, 0, 0, 0),
            navigationIcon = {
                IconButton(onClick = { panel = if (panel == EditorPanel.FILES) null else EditorPanel.FILES }) {
                    Icon(
                        Icons.Default.Menu,
                        if (zh) "文件" else "Files",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            // Xed 的顶栏标题是空的（动作条优先占宽），文件名由下方的页签条显示
            title = {},
            actions = {
                run {
                    // 手机竖屏顶栏放得下：☰ + 3 个动作 + 溢出。Xed 是按 64dp 一项算宽度，
                    // 但它的 title 为空且依赖父约束；这里固定 3 项，任何宽度都不会把标题区挤爆。
                    val shown = if (toolbarIds.size > 4) toolbarIds.take(3) else toolbarIds
                    val hidden = toolbarIds.drop(shown.size)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        shown.forEach { id ->
                            val cmd = EditorCommands.byId(id) ?: return@forEach
                            XedActionButton(
                                label = cmd.label(zh),
                                enabled = cmd.enabled(host),
                                accent = cmd.isOn(host),
                                icon = cmd.icon,
                                onClick = { cmd.perform(host) },
                            )
                        }
                        if (hidden.isNotEmpty()) {
                            Box(Modifier.wrapContentSize(Alignment.TopEnd)) {
                                IconButton(onClick = { showMoreMenu = true }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.MoreVert, if (zh) "更多" else "More", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                                    // Xed 没有底部状态栏：行列/语言/未保存这些信息收进这里（未保存状态另有页签圆点）
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Ln $curLn:$curCol · $editorLineCount ${if (zh) "行" else "L"}" +
                                                    (if (dirty) (if (zh) " · 未保存" else " · unsaved") else ""),
                                                fontSize = AppText.label,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        },
                                        onClick = {},
                                        enabled = false,
                                    )
                                    DropdownMenuItem(
                                        text = { Text((if (zh) "语言" else "Language") + " · " + langLabel(mode, zh)) },
                                        onClick = { showMoreMenu = false; showLangMenu = true },
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text(if (zh) "命令面板 / 自定义工具条" else "Command palette / toolbar") },
                                        leadingIcon = { Icon(Icons.Default.Search, null, modifier = Modifier.size(18.dp)) },
                                        onClick = { showMoreMenu = false; cmdQuery = ""; showCommandPalette = true },
                                    )
                                    hidden.forEach { id ->
                                        val cmd = EditorCommands.byId(id) ?: return@forEach
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    cmd.label(zh),
                                                    color = if (cmd.isOn(host)) MaterialTheme.colorScheme.primary else Color.Unspecified,
                                                )
                                            },
                                            leadingIcon = if (cmd.icon != null) {
                                                { Icon(cmd.icon!!, null, modifier = Modifier.size(18.dp)) }
                                            } else null,
                                            enabled = cmd.enabled(host),
                                            onClick = { showMoreMenu = false; cmd.perform(host) },
                                        )
                                    }
                                    // 文本动作（Xed 的 EditorTextActionWindow）收进同一菜单
                                    val shownActions = textActions.filter { it.showWhen(host) }
                                    if (shownActions.isNotEmpty()) {
                                        HorizontalDivider()
                                        shownActions.forEach { action ->
                                            DropdownMenuItem(
                                                text = { Text(action.label(zh)) },
                                                onClick = { showMoreMenu = false; action.perform(host) },
                                            )
                                        }
                                    }
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                (if (zh) "离开前确认" else "Confirm on exit") + " · " +
                                                    if (EditorSession.confirmOnExit) (if (zh) "开" else "on") else (if (zh) "关" else "off")
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            val v = !EditorSession.confirmOnExit
                                            EditorSession.confirmOnExit = v
                                            EditorCommands.setConfirmOnExit(context, v)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (zh) "历史快照" else "History snapshots") },
                                        leadingIcon = { Text("⟲", fontSize = AppText.label, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                        onClick = { showMoreMenu = false; showHistoryMenu = true; reloadCheckpoints() },
                                    )
                                }
                                DropdownMenu(expanded = showLangMenu, onDismissRequest = { showLangMenu = false }) {
                                    CodeHighlighter.Lang.entries.forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text((if (mode == m) "✓ " else "") + langLabel(m, zh)) },
                                            onClick = {
                                                mode = m
                                                if (m == CodeHighlighter.Lang.EXT) {
                                                    // currentFilePath 在未命名草稿上是 null：File(null) 会 NPE
                                                    val srcName = currentFilePath ?: currentFile
                                                    val ext = srcName?.substringAfterLast('.', "").orEmpty()
                                                    CodeHighlighter.activePack = com.soreverse.mcp.core.EditorSyntaxPacks.forExt(ext)
                                                        ?: com.soreverse.mcp.core.EditorSyntaxPacks.packs.firstOrNull()
                                                }
                                                showLangMenu = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
        )

        // ── ② 页签条 ──
        PrimaryScrollableTabRow(
            selectedTabIndex = activeTab.coerceIn(0, (tabs.size - 1).coerceAtLeast(0)),
            modifier = Modifier.fillMaxWidth(),
            edgePadding = 0.dp,
            divider = {},
        ) {
            tabs.forEachIndexed { i, tabItem ->
                val sel = i == activeTab
                // 选中标签用实时 dirty（tabs 里的 code 有 250ms/2s 延迟），其余标签用自己的基线
                val tabDirty = if (sel) dirty else tabItem.dirty
                Tab(
                    selected = sel,
                    onClick = { switchTab(i) },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (tabDirty) {
                                Box(
                                    Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Spacer(Modifier.size(5.dp))
                            }
                            Text(
                                if (tabItem.untitled) (if (zh) "草稿" else "Draft") else tabItem.name,
                                fontSize = AppText.label,
                                fontWeight = if (sel) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 132.dp),
                            )
                            if (sel) {
                                Spacer(Modifier.size(2.dp))
                                Text(
                                    "×",
                                    fontSize = AppText.bodyStrong,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { closeTab(i) }
                                        .padding(horizontal = 5.dp),
                                )
                            }
                        }
                    },
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // ── ③ 内容 ──
        Column(Modifier.fillMaxWidth().weight(1f)) {
            // 搜索面板（EditorSearchPanel 版式：展开箭头 + 输入框 + MoreVert 选项 + ✕，底部 [上一个][下一个]…n/m）
            if (showFind) {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { replaceExpanded = !replaceExpanded }) {
                                    Text(
                                        if (replaceExpanded) "▴" else "▾",
                                        fontSize = AppText.bodyStrong,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                OutlinedTextField(
                                    value = findQuery,
                                    onValueChange = { findQuery = it },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 46.dp)
                                        .focusRequester(findFocus),
                                    singleLine = true,
                                    isError = regexErr,
                                    shape = RoundedCornerShape(8.dp),
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    trailingIcon = {
                                        Box(Modifier.wrapContentSize(Alignment.TopEnd)) {
                                            IconButton(onClick = { showFindOptions = true }) {
                                                Icon(
                                                    Icons.Default.MoreVert,
                                                    if (zh) "选项" else "Options",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            DropdownMenu(expanded = showFindOptions, onDismissRequest = { showFindOptions = false }) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Checkbox(checked = findCaseSensitive, onCheckedChange = null)
                                                            Spacer(Modifier.size(12.dp))
                                                            Text(if (zh) "区分大小写" else "Match case")
                                                        }
                                                    },
                                                    onClick = { findCaseSensitive = !findCaseSensitive; showFindOptions = false },
                                                )
                                                DropdownMenuItem(
                                                    text = {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Checkbox(checked = findRegex, onCheckedChange = null)
                                                            Spacer(Modifier.size(12.dp))
                                                            Text(if (zh) "正则表达式" else "Regex")
                                                        }
                                                    },
                                                    onClick = { findRegex = !findRegex; showFindOptions = false },
                                                )
                                            }
                                        }
                                    },
                                )
                                IconButton(onClick = { showFind = false }) {
                                    Text("✕", fontSize = AppText.bodyStrong, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (replaceExpanded) {
                                Row(Modifier.fillMaxWidth()) {
                                    Spacer(Modifier.size(48.dp))
                                    OutlinedTextField(
                                        value = replaceQuery,
                                        onValueChange = { replaceQuery = it },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 46.dp)
                                            .padding(horizontal = 8.dp),
                                        singleLine = true,
                                        shape = RoundedCornerShape(8.dp),
                                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        placeholder = { Text(if (zh) "替换为" else "Replace", fontSize = AppText.label) },
                                    )
                                    Spacer(Modifier.size(48.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.size(2.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.Start,
                        ) {
                            // 动作不用 matchCount 当缓存：它是 250ms 节流快照算出来的，刚打完字时偏移可能过期
                            // （按旧偏移替换会改错位置）。点击时用实时文本现算；enabled 只看「有查询且正则合法」，
                            // 所以大文本被 FIND_SCAN_MAX 跳过计数时按钮依然可用。
                            val canFind = findQuery.isNotEmpty() && !regexErr
                            TextButton(onClick = { jumpToMatch(-1) }, enabled = canFind) {
                                Text((if (zh) "上一个" else "Prev").uppercase(), fontSize = AppText.label)
                            }
                            TextButton(onClick = { jumpToMatch(1) }, enabled = canFind) {
                                Text((if (zh) "下一个" else "Next").uppercase(), fontSize = AppText.label)
                            }
                            if (replaceExpanded) {
                                TextButton(onClick = { replaceCurrentMatch() }, enabled = canFind) {
                                    Text((if (zh) "替换" else "Replace").uppercase(), fontSize = AppText.label)
                                }
                                TextButton(onClick = { replaceAllMatches() }, enabled = canFind) {
                                    Text((if (zh) "全部替换" else "Replace all").uppercase(), fontSize = AppText.label)
                                }
                            }
                        }
                        Text(
                            if (regexErr) (if (zh) "正则错误" else "bad regex")
                            else if (findScanTooLarge) (if (zh) "文本过大" else "too large to count")
                            else (if (matchCount.isEmpty()) "0/0" else "${hitIndex + 1}/${matchCount.size}"),
                            fontSize = AppText.label,
                            color = if (regexErr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp),
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            // 编辑器：Xed 里代码区是整块铺满（没有圆角卡片与外框），这里同样全幅
            Box(Modifier.fillMaxWidth().weight(1f).background(edBg)) {
                SoraEditorView(
                    handle = cm.handle,
                    text = code,
                    readOnly = readOnly || viewerMode,
                    lang = mode,
                    dark = editorDark,
                    colors = SoraColors(
                        background = edBg,
                        text = edFg,
                        gutter = edBg,
                        gutterCurrent = edCursor.copy(alpha = 0.10f),
                        selection = edCursor.copy(alpha = 0.26f),
                        currentLine = edFg.copy(alpha = 0.05f),
                        accent = edCursor,
                    ),
                    fontSizeSp = contentFontSize.value,
                    lineNumbers = showLineNumbers,
                    wordWrap = softWrap,
                    autoPair = autoPair,
                    autoIndent = autoIndent,
                    modifier = Modifier.fillMaxSize(),
                    marks = marks,
                    markColors = markColors,
                    onTextChanged = { txt, a, b -> cm.onEditorText(txt, a, b) },
                    onCursorMoved = { line0, col0 -> cm.onCursor(line0, col0) },
                    // 外接键盘：Ctrl+S/Z/Y/F/H/A/D// 等（桌面编辑器习惯）
                    onShortcut = { cmd ->
                        when (cmd) {
                            "save" -> saveFile()
                            "undo" -> doUndo()
                            "redo" -> doRedo()
                            "find" -> showFind = true
                            "replace" -> {
                                showFind = true
                                replaceExpanded = true
                            }
                            "gotoline" -> showJump = true
                            "completion" -> requestCompletion("complete")
                            "selectall" -> {
                                moveCaretTo(0)
                                cm.setSelectionOffsets(0, liveText().length)
                            }
                            "duplicate" -> EditorCommands.byId("line.dup")?.let { if (it.enabled(host)) it.perform(host) }
                            "comment" -> EditorCommands.byId("line.comment")?.let { if (it.enabled(host)) it.perform(host) }
                        }
                    },
                )

                // WebView 加载 assets 有几百毫秒的空白期：盖一层同色底，避免闪白
                if (!cm.readyState.value) {
                    Box(
                        Modifier.fillMaxSize().background(edBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (zh) "编辑器加载中…" else "Loading editor…",
                            style = MaterialTheme.typography.labelSmall,
                            color = edDim,
                        )
                    }
                }

                if (readOnly) {
                    Text(
                        if (zh) "只读" else "read-only",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusWarning(editorDark),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(AppShape.xs))
                            .background(edBg.copy(alpha = 0.82f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }

                if (showCompletions && mode != CodeHighlighter.Lang.TEXT) {
                    // 弹层贴在光标那一行下方（放不下就翻到上方）：原来钉在编辑区底部，
                    // 光标在屏幕上半部时用户要横跨半屏去点候选项。
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val dn = LocalDensity.current
                        val panelW = 340.dp.coerceAtMost(maxWidth - 8.dp)
                        val panelMaxH = 190.dp.coerceAtMost(maxHeight - 8.dp)
                        val pt = remember(curLn, curCol, showCompletions) { cm.cursorPoint() }
                        val xDp = with(dn) { pt.first.toDp() }
                        val yDp = with(dn) { pt.second.toDp() }
                        val x = xDp.coerceIn(4.dp, (maxWidth - panelW - 4.dp).coerceAtLeast(4.dp))
                        val below = yDp + 24.dp
                        val y = if (below + panelMaxH > maxHeight) (yDp - panelMaxH).coerceAtLeast(0.dp) else below
                        Column(
                            Modifier
                                .offset(x = x, y = y)
                                .width(panelW)
                                .heightIn(max = panelMaxH)
                                .background(edBg.copy(alpha = 0.97f), RoundedCornerShape(AppShape.md)),
                        ) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                (completionVia.ifBlank { if (zh) "补全" else "Completion" }) + if (completing) " · 分析中…" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = edCursor,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (zh) "关闭" else "close",
                                style = MaterialTheme.typography.labelSmall,
                                color = edDim,
                                modifier = Modifier.clip(RoundedCornerShape(AppShape.xs)).clickable { showCompletions = false }.padding(horizontal = 6.dp),
                            )
                        }
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 158.dp)) {
                            items(completions.size) { i ->
                                val c = completions[i]
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { insertCompletion(c.optString("name")) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TypeChip(c.optString("type"))
                                    Text(
                                        c.optString("name"),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = edFg,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        c.optString("doc").lineSequence().firstOrNull().orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = edDim,
                                        modifier = Modifier.weight(1.2f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        }
                    }
                }
            }

            // 输出预览条
            if (output.isNotBlank()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(AppShape.sm))
                        .background(TerminalColors.bg)
                        .clickable { panel = EditorPanel.CONSOLE }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("$", color = TerminalColors.prompt, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace))
                    Text(
                        output.lineSequence().lastOrNull { it.isNotBlank() } ?: "",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = TerminalColors.fg,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(if (zh) "展开 ⌃" else "open ⌃", style = MaterialTheme.typography.labelSmall, color = TerminalColors.dim)
                }
            }

            // ExtraKeys（Xed: LazyRow + 32dp 键帽 + 8dp 间距 + 外层 8dp 内边距，拆成 命令 / 符号 两行）
            if (showExtraKeys) {
                Column(
                    Modifier.fillMaxWidth().padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { KeyCap("Tab") { insertText(if (mode == CodeHighlighter.Lang.SHELL || mode == CodeHighlighter.Lang.SMALI) "\t" else "    ") } }
                        item { KeyCap("←", repeatOnHold = true) { moveCaretTo(EditorTextOps.moveCaret(liveText(), tf.selection.start, -1)) } }
                        item { KeyCap("→", repeatOnHold = true) { moveCaretTo(EditorTextOps.moveCaret(liveText(), tf.selection.start, 1)) } }
                        item { KeyCap("↑", repeatOnHold = true) { moveCaretTo(EditorTextOps.moveCaretVertical(liveText(), tf.selection.start, -1)) } }
                        item { KeyCap("↓", repeatOnHold = true) { moveCaretTo(EditorTextOps.moveCaretVertical(liveText(), tf.selection.start, 1)) } }
                        item { KeyCap("Home") { moveCaretTo(EditorTextOps.moveCaretEdge(liveText(), tf.selection.start, false)) } }
                        item { KeyCap("End") { moveCaretTo(EditorTextOps.moveCaretEdge(liveText(), tf.selection.start, true)) } }
                        item {
                            KeyCap("⌫", repeatOnHold = true) {
                                applyTextOp(EditorTextOps.deleteBackward(liveText(), tf.selection.min, tf.selection.max))
                            }
                        }
                        item { KeyCap("⏎") { insertText("\n") } }
                        item { KeyCap("↶", accent = true, enabled = undoable) { doUndo() } }
                        item { KeyCap("↷", enabled = redoable) { doRedo() } }
                        item {
                            KeyCap("A-") {
                                editorFontSize = (if (editorFontSize == 0) 13 else editorFontSize - 1).coerceIn(10, 24)
                                persistInt("editor_font_size", editorFontSize)
                            }
                        }
                        item {
                            KeyCap("A+") {
                                editorFontSize = (if (editorFontSize == 0) 13 else editorFontSize + 1).coerceIn(10, 24)
                                persistInt("editor_font_size", editorFontSize)
                            }
                        }
                        item {
                            KeyCap("()", enabled = editorBracket != null) {
                                editorBracket?.let { moveCaretTo(it.close) }
                            }
                        }
                        item {
                            // 这两个键原来滚的是 BasicTextField 时代的 ScrollState —— 换 sora 后
                            // 完全没反应（假按钮，而 Home/End 已经在左边了）。
                            // 改成上移 / 下移当前行：长按可以连续挪，比再放一对行首行尾更有用。
                            KeyCap("↥", repeatOnHold = true) {
                                EditorCommands.byId("line.up")?.let { if (it.enabled(host)) it.perform(host) }
                            }
                        }
                        item {
                            KeyCap("↧", repeatOnHold = true) {
                                EditorCommands.byId("line.down")?.let { if (it.enabled(host)) it.perform(host) }
                            }
                        }
                        item {
                            KeyCap("⚠", accent = editorDiags.isNotEmpty(), enabled = editorDiags.isNotEmpty()) {
                                editorDiags.firstOrNull()?.let { jumpToLine(it.line) }
                            }
                        }
                        item { KeyCap("💾", accent = true) { saveFile() } }
                    }
                    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            listOf(
                                "{", "}", "(", ")", "[", "]", "<", ">", "\"", "'", "=", "+", "-", "*", "/", "\\",
                                "|", "&", "!", "?", "#", "@", "_", ";", ":", ",", ".", "$", "%", "~", "^", "`",
                            )
                        ) { s ->
                            KeyCap(s) { insertText(s) }
                        }
                    }
                }
            }
        }
    }

    // ══════════════════════ 命令面板 / 工具条自定义 ══════════════════════
    if (showCommandPalette) {
        val filtered = remember(cmdQuery) {
            val q = cmdQuery.trim()
            if (q.isEmpty()) EditorCommands.ALL else EditorCommands.ALL.filter {
                it.id.contains(q, true) || it.zh.contains(q) || it.en.contains(q, true)
            }
        }
        val currentToolbar = EditorCommands.order(context)
        Dialog(onDismissRequest = { showCommandPalette = false }) {
            Surface(shape = RoundedCornerShape(AppShape.md), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (zh) "命令面板" else "Command palette",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        MiniAction(if (zh) "关闭" else "Close") { showCommandPalette = false }
                    }
                    OutlinedTextField(
                        value = cmdQuery,
                        onValueChange = { cmdQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text(if (zh) "搜索命令（id / 中文 / 英文）" else "Search commands") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                    Text(
                        if (zh) "当前工具条（★ 已加入，可排序/移除）" else "Toolbar (★ = in toolbar)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(currentToolbar) { id ->
                            val cmd = EditorCommands.byId(id) ?: return@items
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(AppShape.sm))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (cmd.icon != null) {
                                    Icon(
                                        imageVector = cmd.icon!!,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                                Text(cmd.label(zh), fontSize = AppText.label, color = MaterialTheme.colorScheme.primary)
                                Text("←", fontSize = AppText.label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { EditorCommands.moveInToolbar(context, id, -1); toolbarVersion++ }.padding(horizontal = 3.dp))
                                Text("→", fontSize = AppText.label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clickable { EditorCommands.moveInToolbar(context, id, 1); toolbarVersion++ }.padding(horizontal = 3.dp))
                                Text("×", fontSize = AppText.label, color = MaterialTheme.colorScheme.error, modifier = Modifier.clickable { EditorCommands.removeFromToolbar(context, id); toolbarVersion++ }.padding(horizontal = 3.dp))
                            }
                        }
                        item {
                            MiniAction(if (zh) "重置" else "Reset") { EditorCommands.resetToolbar(context); toolbarVersion++ }
                        }
                    }
                    LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                        EditorCommands.grouped().forEach { (g, _) ->
                            val group = filtered.filter { it.group == g }
                            if (group.isEmpty()) return@forEach
                            item {
                                Text(
                                    group.first().groupLabel(zh),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                                )
                            }
                            items(group) { cmd ->
                                val inToolbar = currentToolbar.contains(cmd.id)
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(AppShape.sm))
                                        .clickable(enabled = cmd.enabled(host)) { cmd.perform(host); showCommandPalette = false }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (cmd.icon != null) {
                                        Icon(
                                            imageVector = cmd.icon!!,
                                            contentDescription = null,
                                            tint = if (cmd.enabled(host)) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Text(
                                        cmd.label(zh),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (cmd.enabled(host)) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (cmd.isOn(host)) {
                                        Text(
                                            if (zh) "开" else "on",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = statusSuccess(editorDark),
                                        )
                                    }
                                    Text(
                                        cmd.id,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    )
                                    Icon(
                                        if (inToolbar) Icons.Default.Star else Icons.Default.StarBorder,
                                        null,
                                        tint = if (inToolbar) AppPalette.ink("yellow", editorDark) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clickable { EditorCommands.toggleInToolbar(context, cmd.id); toolbarVersion++ },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ══════════════════════ 面板：控制台 / 文件 / 大纲 ══════════════════════
    if (panel != null) {
        Dialog(onDismissRequest = { panel = null }) {
            Surface(shape = RoundedCornerShape(AppShape.md), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniAction(if (zh) "控制台" else "Console", accent = panel == EditorPanel.CONSOLE) { panel = EditorPanel.CONSOLE }
                        MiniAction(if (zh) "文件" else "Files", accent = panel == EditorPanel.FILES) { panel = EditorPanel.FILES }
                        MiniAction((if (zh) "大纲" else "Outline") + " ${outline.size}", accent = panel == EditorPanel.OUTLINE) { panel = EditorPanel.OUTLINE }
                        Spacer(Modifier.weight(1f))
                        MiniAction(if (zh) "关闭" else "Close") { panel = null }
                    }
                    when (panel) {
                        EditorPanel.CONSOLE -> {
                            // 终端渲染由 :terminal-view 模块提供
                            TerminalScreen(
                                text = output,
                                modifier = Modifier.fillMaxWidth().height(400.dp),
                                title = "console" + when {
                                    sessionActive -> " · python"
                                    mode == CodeHighlighter.Lang.PYTHON -> " · python"
                                    else -> " · shell"
                                },
                                placeholder = if (zh) "（输出显示在这里——运行代码或输入命令）" else "(output appears here)",
                                inputValue = replInput,
                                onInputChange = { replInput = it },
                                prompt = if (mode == CodeHighlighter.Lang.PYTHON && sessionActive) ">>>" else "$",
                                inputPlaceholder = if (mode == CodeHighlighter.Lang.PYTHON && sessionActive)
                                    (if (zh) "Python 表达式" else "python expression")
                                else (if (zh) "shell 命令（id / ls / pm list packages…）" else "shell command"),
                                busy = busy,
                                onSend = { if (mode == CodeHighlighter.Lang.PYTHON && sessionActive) sendRepl(replInput) else shellExec(replInput) },
                                onClear = { output = "" },
                                onCopy = { if (output.isNotBlank()) copyToClipboard(context, output) },
                            )
                        }
                        EditorPanel.FILES -> {
                            Column(Modifier.fillMaxWidth().heightIn(min = 220.dp, max = 430.dp)) {
                                if (recentFiles.isNotEmpty()) {
                                    Text(if (zh) "最近文件" else "Recent", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    LazyRow(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(recentFiles) { name ->
                                            FilterChip(
                                                selected = currentFile == name,
                                                onClick = {
                                                    ensureTab(name, File(File(context.filesDir, "editor_files"), name).absolutePath)
                                                    loadFile(name)
                                                    panel = null
                                                },
                                                label = { Text(name, fontSize = AppText.label, maxLines = 1) },
                                            )
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (zh) "工作区" else "Workspace",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    MiniAction(if (wsPanelExpanded) (if (zh) "收起" else "collapse") else (if (zh) "展开" else "expand")) { wsPanelExpanded = !wsPanelExpanded }
                                    Spacer(Modifier.width(6.dp))
                                    MiniAction("↻") { wsTreeTick++ }
                                }
                                if (wsPanelExpanded) {
                                    val rows = remember(wsTreeExpanded, panel, wsTreeTick) {
                                        val acc = ArrayList<Triple<String, Boolean, Int>>()
                                        flattenTree(context, "", 0, wsTreeExpanded, acc)
                                        acc
                                    }
                                    LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                                        items(rows.size) { i ->
                                            val (rel, isDir, depth) = rows[i]
                                            val name = rel.substringAfterLast('/')
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        if (isDir) {
                                                            wsTreeExpanded = if (rel in wsTreeExpanded) wsTreeExpanded - rel else wsTreeExpanded + rel
                                                        } else {
                                                            val ws = WorkspacePolicy.workDirPath(context)
                                                            if (ws != null) {
                                                                val target = File(ws, rel).absolutePath
                                                                ensureTab(name, target)
                                                                loadWsFile(target)
                                                                panel = null
                                                            }
                                                        }
                                                    }
                                                    .padding(start = (depth * 14 + 8).dp, top = 6.dp, bottom = 6.dp, end = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    if (isDir) (if (rel in wsTreeExpanded) "▾" else "▸") else "·",
                                                    fontSize = AppText.label,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                                Text(
                                                    name,
                                                    fontSize = AppText.label,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = if (isDir) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        EditorPanel.OUTLINE -> {
                            if (outline.isEmpty()) {
                                InlineHint(
                                    if (code.length > 200_000)
                                        (if (zh) "文件超过 200 KB，大纲已跳过（改为按块导航：上一块 / 下一块）"
                                        else "File exceeds 200 KB — outline skipped")
                                    else (if (zh) "未解析到符号（支持 def/class/fun/func/fn/struct/.method 等）" else "No symbols found")
                                )
                            } else {
                                // 每一项的块区间 = 下一项的行号 - 1（遇到同类结束）；没有区间时显示单行。
                                // 这就是「折叠」在只读导航上的等价物：知道每块多大、点一下就跳过去，
                                // 而不是改写文档内容（那会破坏 BasicTextField 的 OffsetMapping）。
                                val sortedOutline = remember(outline) { outline.sortedBy { it.line } }
                                val outlineEnd = remember(sortedOutline) {
                                    sortedOutline.mapIndexed { i, it ->
                                        val next = sortedOutline.getOrNull(i + 1)
                                        if (next != null && next.kind == it.kind) next.line - 1 else it.line
                                    }
                                }
                                LazyColumn(Modifier.fillMaxWidth().heightIn(min = 220.dp, max = 430.dp)) {
                                    items(sortedOutline.size) { i ->
                                        val item = sortedOutline[i]
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .clickable { panel = null; jumpToLine(item.line) }
                                                .padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            TypeChip(text = item.kind, color = AppPalette.ink("indigo", editorDark))
                                            Text(
                                                item.name,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                if (outlineEnd[i] > item.line) "L${item.line}-${outlineEnd[i]}" else "L${item.line}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        null -> {}
                    }
                }
            }
        }
    }

    if (multiInsertOpen) {
        // 行操作基于精确文本算，否则会把用户刚敲的内容覆盖掉
        val live = liveText()
        val (rgFrom, rgTo) = EditorTextOps.selectionLineRange(live, tf.selection.min, tf.selection.max)
        val lineCount = (rgTo - rgFrom + 1).coerceAtLeast(1)
        AlertDialog(
            onDismissRequest = { multiInsertOpen = false },
            title = { Text(if (zh) "多行同列插入" else "Multi-line insert") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (zh) "对选中的 $lineCount 行，在同一列位插入同一段文本（默认对齐到选区里最浅的缩进，空行跳过）。"
                        else "Insert the same text at one column across $lineCount selected line(s); blank lines are skipped.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = multiInsertText,
                        onValueChange = { multiInsertText = it },
                        label = { Text(if (zh) "插入内容" else "Text") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = !multiInsertAtEnd && !multiInsertUseColumn,
                            onClick = { multiInsertAtEnd = false; multiInsertUseColumn = false },
                            label = { Text(if (zh) "对齐缩进后" else "After indent") },
                        )
                        FilterChip(
                            selected = multiInsertAtEnd && !multiInsertUseColumn,
                            onClick = { multiInsertAtEnd = true; multiInsertUseColumn = false },
                            label = { Text(if (zh) "行尾" else "Line end") },
                        )
                        FilterChip(
                            selected = multiInsertUseColumn,
                            onClick = { multiInsertUseColumn = true },
                            label = { Text(if (zh) "指定列" else "Column") },
                        )
                    }
                    if (multiInsertUseColumn) {
                        OutlinedTextField(
                            value = if (multiInsertColumn <= 0) "" else multiInsertColumn.toString(),
                            onValueChange = { v ->
                                multiInsertColumn = v.filter { it.isDigit() }.take(4).toIntOrNull() ?: 0
                            },
                            label = { Text(if (zh) "列号（从 0 开始）" else "Column (0-based)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = multiInsertText.isNotEmpty(),
                    onClick = {
                        val res = EditorTextOps.insertAtColumn(
                            live, tf.selection.min, tf.selection.max, multiInsertText, multiInsertAtEnd,
                            // 指定列：函数里 column >= 0 会优先于 atEnd
                            column = if (multiInsertUseColumn) multiInsertColumn else -1,
                        )
                        host.recordUndo()
                        host.setText(res.first, res.second)
                        runCatching {
                            edPrefs.edit()
                                .putString("editor_multi_insert_text", multiInsertText)
                                .putBoolean("editor_multi_insert_at_end", multiInsertAtEnd)
                                .putBoolean("editor_multi_insert_use_column", multiInsertUseColumn)
                                .putInt("editor_multi_insert_column", multiInsertColumn)
                                .apply()
                        }
                        multiInsertOpen = false
                        appendOut(
                            "\n[" + (if (zh) "已在 $lineCount 行同列插入 " else "inserted into $lineCount lines: ") +
                                multiInsertText + "]\n"
                        )
                    },
                ) { Text(if (zh) "插入" else "Insert") }
            },
            dismissButton = {
                TextButton(onClick = { multiInsertOpen = false }) { Text(if (zh) "取消" else "Cancel") }
            },
        )
    }

    if (blockCardOpen) {
        val blk = EditorCodeIntel.enclosingBlock(code, tf.selection.min)
        if (blk != null) {
            val startLine = EditorTextOps.lineOf(code, blk.first)
            val endLine = EditorTextOps.lineOf(code, blk.second)
            val body = code.substring(blk.first, (blk.second + 1).coerceAtMost(code.length))
            val bodyLines = body.split('\n')
            val preview = buildString {
                bodyLines.take(3).forEach { appendLine(it) }
                if (bodyLines.size > 6) appendLine("⋯ " + (bodyLines.size - 6) + (if (zh) " 行" else " lines"))
                if (bodyLines.size > 3) bodyLines.takeLast(3).forEach { appendLine(it) }
            }
            AlertDialog(
                onDismissRequest = { blockCardOpen = false },
                title = {
                    Text(
                        (if (zh) "当前块 L" else "Block L") + startLine + "-" + endLine +
                            " · " + (endLine - startLine + 1) + (if (zh) " 行" else " lines"),
                        fontSize = AppText.title,
                    )
                },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            preview.trimEnd(),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = AppText.label,
                                lineHeight = 16.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            if (zh) "这是只读预览：折叠不会改动文档内容（改写显示文本会破坏光标映射），所以这里只摆块首尾。"
                            else "Read-only preview: folding never rewrites the document, so only the head and tail are shown.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        moveCaretTo(blk.first)
                        blockCardOpen = false
                    }) { Text(if (zh) "跳到块首" else "Go to start") }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = {
                            moveCaretTo(blk.second)
                            blockCardOpen = false
                        }) { Text(if (zh) "跳到块尾" else "Go to end") }
                        TextButton(onClick = {
                            tf = TextFieldValue(liveText(), TextRange(blk.first, (blk.second + 1).coerceAtMost(liveText().length)))
                            cm.setSelectionOffsets(blk.first, (blk.second + 1).coerceAtMost(liveText().length))
                            blockCardOpen = false
                            followCursor()
                        }) { Text(if (zh) "选中整块" else "Select") }
                    }
                },
            )
        }
    }

    // 崩溃 / 被杀后的「恢复上次编辑会话」（只提示一次，进程内不再弹）
    val restoreList = pendingRestore
    if (restoreList != null) {
        val dirtyCount = sessionEntries.count { it.dirty }
        val omitted = sessionEntries.count { it.omitted }
        AlertDialog(
            onDismissRequest = { pendingRestore = null; EditorSessionStore.clear(context) },
            title = { Text(if (zh) "恢复上次编辑会话？" else "Restore last session?", fontSize = AppText.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        (if (zh) "上次退出时有 " else "") + restoreList.size + (if (zh) " 个标签未关闭" else " tab(s) were open") +
                            (if (dirtyCount > 0) (if (zh) "，其中 $dirtyCount 个有未保存改动" else ", $dirtyCount with unsaved changes") else ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    restoreList.take(8).forEachIndexed { i, tb ->
                        val e = sessionEntries.getOrNull(i)
                        Text(
                            "· " + (tb.path ?: (if (zh) "草稿" else "Draft")) +
                                (if (e != null && e.dirty) (if (zh) "（未保存）" else " (unsaved)") else ""),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (restoreList.size > 8) {
                        Text(
                            if (zh) "… 另有 ${restoreList.size - 8} 个标签" else "… ${restoreList.size - 8} more",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (omitted > 0) {
                        Text(
                            if (zh) "注意：$omitted 个标签正文超过 200KB，已省略正文，仅恢复标题。" else "Note: $omitted tab(s) over 200KB — body omitted.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { applyRestoredSession(restoreList); pendingRestore = null }) {
                    Text(if (zh) "恢复" else "Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    EditorSessionStore.clear(context)
                    // 只清元信息是不够的：正文在 autosave.json 里，下次进编辑器还会再弹一次
                    runCatching { com.soreverse.mcp.core.AtomicWrite.text(autosaveFile, "[]") }
                }) {
                    Text(if (zh) "忽略" else "Ignore")
                }
            },
        )
    }

    // 保存前的「文件已被外部修改」冲突：覆盖 / 另存副本 / 放弃
    val conflict = pendingConflict
    if (conflict != null) {
        AlertDialog(
            onDismissRequest = { pendingConflict = null },
            title = { Text(if (zh) "文件已被外部修改" else "File changed externally", fontSize = AppText.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        conflict.path,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (zh) "你打开这个文件之后，它被编辑器之外的进程（MCP 工具 / 终端 / git 等）改动过。直接保存会覆盖掉那些改动。"
                        else "This file was modified by another process since you opened it. Saving will overwrite those changes.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val k = conflict.known
                    val c = conflict.current
                    Text(
                        (if (zh) "打开时: " else "opened: ") + (k?.let { "${it.size}B ${it.sha256.take(8)}" } ?: "-") +
                            "\n" + (if (zh) "现在: " else "now: ") + (c?.let { "${it.size}B ${it.sha256.take(8)}" } ?: (if (zh) "文件已不存在" else "gone")),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { pendingConflict = null }) { Text(if (zh) "放弃" else "Discard") }
                    TextButton(onClick = { saveAsNewCopy() }) { Text(if (zh) "另存" else "Save as") }
                    TextButton(onClick = { pendingConflict = null; writeCurrentFile() }) {
                        Text(if (zh) "覆盖" else "Overwrite", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
        )
    }

    // 跳转对话框（行号 / 0x 字节偏移 / 符号名）
    if (showJump) {
        AlertDialog(
            onDismissRequest = { showJump = false },
            title = { Text(if (zh) "跳转" else "Go to", fontSize = AppText.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (zh) "支持三种目标：行号（12 或 :12）、十六进制字节偏移（0x1F2A）、符号名（函数/类名）。"
                        else "Line (12 / :12), hex byte offset (0x1F2A), or symbol name.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = jumpText,
                        onValueChange = { jumpText = it },
                        singleLine = true,
                        label = { Text(if (zh) "行 / 偏移 / 符号" else "Line / offset / symbol", fontSize = AppText.label) },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                    if (outline.isNotEmpty()) {
                        Text(if (zh) "符号列表" else "Symbols", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
                            items(outline.take(120)) { item ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { jumpToLine(item.line); showJump = false }
                                        .padding(vertical = 5.dp, horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TypeChip(item.kind, AppPalette.ink("indigo", editorDark))
                                    Text(
                                        item.name,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                    )
                                    Text(":${item.line}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { performJump(jumpText); showJump = false }) { Text(if (zh) "跳转" else "Go") } },
            dismissButton = { TextButton(onClick = { showJump = false }) { Text(if (zh) "取消" else "Cancel") } },
        )
    }

    // 语法包管理
    if (showPackManager) {
        var packJson by rememberSaveable { mutableStateOf("") }
        var packMsg by remember { mutableStateOf("") }
        val packs = com.soreverse.mcp.core.EditorSyntaxPacks.packs
        AlertDialog(
            onDismissRequest = { showPackManager = false },
            title = { Text(if (zh) "语法包 · 语言插件" else "Syntax Packs", fontSize = AppText.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (zh)
                            "语法包用 JSON 描述一种语言（关键字/内置名/注释符/扩展名）。安装后编辑器即可高亮该语言，并按文件扩展名自动识别——无需改代码即可扩展编辑器语言。内置示范包：Rust / Go / Lua / SQL。"
                        else
                            "A syntax pack describes a language in JSON (keywords/builtins/comments/extensions). Installed packs get full highlighting and auto-detection by file extension. Built-ins: Rust / Go / Lua / SQL.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    packs.forEach { p ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("✦ ${p.name}", Modifier.weight(1f), fontSize = AppText.body, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface)
                            Text(p.extensions.joinToString(" "), fontSize = AppText.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = {
                                com.soreverse.mcp.core.EditorSyntaxPacks.remove(context, p.id)
                                if (CodeHighlighter.activePack?.id == p.id) CodeHighlighter.activePack = null
                                packVersion++
                            }) { Text(if (zh) "删除" else "Del", color = MaterialTheme.colorScheme.error, fontSize = AppText.label) }
                        }
                    }
                    if (packs.isEmpty()) {
                        Text(if (zh) "（尚未安装语法包）" else "(no packs installed)", fontSize = AppText.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedTextField(
                        value = packJson,
                        onValueChange = { packJson = it },
                        label = { Text(if (zh) "粘贴语法包 JSON 导入" else "Paste syntax pack JSON to import") },
                        minLines = 4,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = AppText.label),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (packMsg.isNotBlank()) Text(packMsg, fontSize = AppText.label, color = MaterialTheme.colorScheme.primary)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val r = com.soreverse.mcp.core.EditorSyntaxPacks.save(context, packJson)
                        packMsg = r.fold(
                            { "${if (zh) "已安装" else "Installed"}: ${it.name} (${it.extensions.joinToString(", ")})" },
                            { "${if (zh) "导入失败" else "Failed"}: ${it.message}" },
                        )
                        packVersion++
                    },
                    enabled = packJson.isNotBlank(),
                ) { Text(if (zh) "导入" else "Install") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        com.soreverse.mcp.core.EditorSyntaxPacks.restoreBuiltins(context)
                        packVersion++
                        packMsg = if (zh) "已恢复内置包" else "Built-ins restored"
                    }) { Text(if (zh) "恢复内置" else "Restore") }
                    TextButton(onClick = { showPackManager = false }) { Text(if (zh) "关闭" else "Close") }
                }
            },
        )
    }

    BusyOverlay(visible = aiBusy, message = if (zh) "AI 分析中…" else "AI working…")
}

/** 工作区目录展开树 → 扁平列表（供 LazyColumn 渲染）。 */
private fun flattenTree(
    context: android.content.Context,
    rel: String,
    depth: Int,
    expanded: Set<String>,
    out: MutableList<Triple<String, Boolean, Int>>,
) {
    if (depth > 6 || out.size > 600) return
    val ws = WorkspacePolicy.workDirPath(context) ?: return
    val dir = File(ws, rel)
    if (!dir.isDirectory) return
    val dirs = dir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }?.map { it.name }?.sorted().orEmpty()
    val files = dir.listFiles { f -> f.isFile && !f.name.startsWith(".") }?.sortedByDescending { it.lastModified() }?.map { it.name }.orEmpty()
    dirs.take(60).forEach { n ->
        val childRel = if (rel.isEmpty()) n else "$rel/$n"
        out.add(Triple(childRel, true, depth))
        if (childRel in expanded) flattenTree(context, childRel, depth + 1, expanded, out)
    }
    files.take(120).forEach { n ->
        val childRel = if (rel.isEmpty()) n else "$rel/$n"
        out.add(Triple(childRel, false, depth))
    }
}

/**
 * 非 root 路径执行 sh 命令并捕获输出。
 *
 * 原来是 `p.inputStream.readBytes()` —— 整块读进内存。编辑器控制台里一条 `cat /dev/zero`、
 * 递归 `find /`、或者 `yes`，就能把进程直接撑爆（OOM 崩掉整个 App）。
 * 现在按 4 MiB 截断并提示，超时未退出则 destroyForcibly，避免进程一直挂着往管道里写。
 */
private fun execShellCaptured(cmd: String, timeoutSec: Long = 30L): RootShell.Result = runCatching {
    val p = ProcessBuilder("/system/bin/sh", "-c", cmd).redirectErrorStream(true).start()
    val limit = 4 * 1024 * 1024
    val out = java.io.ByteArrayOutputStream()
    val chunk = ByteArray(64 * 1024)
    val timedOut = java.util.concurrent.atomic.AtomicBoolean(false)
    // 读管道是阻塞的：`sleep 100`、等 stdin 的命令会让 read 一直挂着 —— 原来「先读完再
    // waitFor(timeout)」，超时根本没机会执行（控制台就永远停在 busy）。改由看门狗线程强杀。
    val killer = Thread {
        runCatching {
            if (!p.waitFor(timeoutSec, java.util.concurrent.TimeUnit.SECONDS)) {
                timedOut.set(true)
                p.destroyForcibly()
            }
        }
    }
    killer.isDaemon = true
    killer.start()
    try {
        while (true) {
            val n = p.inputStream.read(chunk)
            if (n < 0) break
            val room = limit - out.size()
            if (room <= 0) break
            out.write(chunk, 0, minOf(n, room))
        }
    } catch (_: Exception) {
    }
    // 进程可能已经被看门狗杀掉，这里只做一个短暂的收尾等待
    val finished = runCatching {
        p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)
    }.getOrDefault(false)
    val text = out.toByteArray().decodeToString()
    val clipped = if (out.size() >= limit) {
        "$text\n…(输出超过 ${limit / 1024 / 1024} MiB，已截断；需要完整输出请重定向到文件)"
    } else {
        text
    }
    RootShell.Result(
        if (finished) runCatching { p.exitValue() }.getOrDefault(-1) else -1,
        clipped,
        if (timedOut.get()) "命令超时（${timeoutSec}s）已终止" else "",
    )
}.getOrElse { RootShell.Result(-1, "", it.message ?: "执行失败") }
