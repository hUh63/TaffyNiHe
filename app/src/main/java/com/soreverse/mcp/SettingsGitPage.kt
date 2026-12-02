package com.soreverse.mcp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.soreverse.mcp.core.WorkspacePolicy
import top.wkbin.taixu.ui.git.GitScreen
import java.io.File

/**
 * 设置 → Git 仓库：直接用太墟（Xed 血统）的 `feature:git` —— GitScreen。
 *
 * 与旧实现的根本区别：旧版是在 Linux rootfs 里起 proot 跑 `git` 命令，每次操作几百 ms 到秒级，
 * 且必须先解压发行版、装 git；新版由 JGit 在主进程直接读写 `.git`，分支 / 提交 / 改动 / 标签 /
 * 推送 / 拉取全部即时可用，不需要 rootfs。
 *
 * 页面结构：
 *  - 未选目录 → 选目录页（路径输入 + 快捷目录），仓库不存在时可一键「初始化仓库」；
 *  - 已选目录 → 整屏交给 GitScreen（自带顶栏，此时不再套 ToolPageScaffold，避免双顶栏）。
 */
@Composable
internal fun SettingsGitPage(t: UiText, onBack: () -> Unit = {}) {
    val context = LocalContext.current.applicationContext
    var repoPath by BrowseMemory.gitRepoPath
    // 是否正在看仓库：返回只切这个标志，路径留在 BrowseMemory 里，
    // 下次进设置直接回到上次的仓库，不用重新输路径
    var viewing by remember { mutableStateOf(repoPath.isNotBlank()) }
    val workDir = remember {
        WorkspacePolicy.workDirPath(context) ?: context.filesDir.resolve("workspace").absolutePath
    }
    // 目录可能已被删：失效就清空，回到选目录页
    LaunchedEffect(Unit) { BrowseMemory.takeExistingDir(BrowseMemory.gitRepoPath) }

    // 不要求目录已存在：新建仓库时用户会先输一个空目录，进去点「初始化仓库」即可（内部 mkdirs）
    if (viewing && repoPath.isNotBlank()) {
        GitScreen(
            projectName = File(repoPath).name.ifBlank { repoPath },
            onBack = { viewing = false },
            directPath = repoPath,
            embedded = true,
            // 克隆成功后仓库落在同一目录，但目录内容变了 —— 让宿主重新走一遍绑定
            onCloned = { repoPath = it },
        )
    } else {
        var input by remember { mutableStateOf(workDir) }
        ToolPageScaffold(
            title = if (t.zh) "Git 仓库" else "Git Repository",
            subtitle = if (t.zh) "JGit · 直接管理本地目录" else "JGit · manage local directories",
            onBack = onBack,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    if (t.zh) {
                        "选一个目录打开。JGit 直接读写 .git，不需要 Linux 环境，也不需要装 git。" +
                            "目录还不存在或还不是仓库时，进去点「初始化仓库」就会建好。"
                    } else {
                        "Pick a directory. JGit reads .git directly — no Linux env or git binary needed. " +
                            "If the directory does not exist or is not a repo yet, press Init inside."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text(if (t.zh) "仓库路径" else "Repository path") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { input = workDir },
                        label = { Text(if (t.zh) "工作区目录" else "Workspace") },
                    )
                    AssistChip(
                        onClick = { input = context.filesDir.absolutePath },
                        label = { Text(if (t.zh) "应用私有目录" else "App files") },
                    )
                }
                Button(
                    onClick = { repoPath = input.trim(); viewing = true },
                    enabled = input.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (t.zh) "打开仓库" else "Open repository")
                }
            }
        }
    }
}
