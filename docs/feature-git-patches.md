# feature:git 本地补丁清单（同步太墟上游时必读）

`feature:git` 是从太墟（`taixu-lab/taixu`）vendored 进来的，塔菲在它上面改了 10 处。
上游更新后**不能直接覆盖这 4 个文件**，必须按本文重放；否则 Git 页会退回「只能管太墟工作区项目、
必须 rootfs 里装 git」的旧形态。

> 配套改动（不在这 4 个文件里，但缺一不可）：
> - `taixu/src/main/java/top/wkbin/taixu/di/TaiXuModules.kt`：`includes(featureGitModule)`
> - `app/src/main/java/com/soreverse/mcp/SettingsHub.kt`：`SettingsDest.Git -> SettingsGitPage(t, onBack)`（**不再**套 `ToolPageScaffold`，GitScreen 自带顶栏）
> - `app/src/main/java/com/soreverse/mcp/SettingsGitPage.kt`：选目录页 + 整屏 GitScreen

## 补丁点清单

| # | 文件 | 符号 | 作用 |
|---|---|---|---|
| 1 | GitManager.kt | `initRepository(hostPath)` | JGit `init`（默认分支 main + 写本地身份），非仓库页的「初始化仓库」 |
| 2 | GitManager.kt | `clone(remoteUrl, destHostPath, onProgress)` | JGit `cloneRepository` + 按 host 取凭据 + ProgressMonitor |
| 3 | GitManager.kt | `loadOverview(hostPath, withStatus = true)` | 进页面跳过 JGit status（大仓库全树扫描），徽章数由改动列表回填 |
| 4 | GitViewModel.kt | `bindPath(hostPath, displayName, linuxPath)` | 按宿主路径绑定仓库，跳过 `workspaceManager` 项目查找 |
| 5 | GitViewModel.kt | `initRepository()` | 调 GitManager.initRepository + 刷新 |
| 6 | GitViewModel.kt | `cloneRepository(remoteUrl, destPath, onDone)` | 克隆；成功后**先把 lastProjectName 置 null 再 bindPath**（否则同路径直接 return） |
| 7 | GitViewModel.kt | `loadChanges()` / `refreshInternal(showLoading, withChanges)` / `GitUiState.changesLoaded/changesLoading` / `GitOperation.CLONE` | 改动列表延迟加载 |
| 8 | GitScreen.kt | `directPath` / `embedded` / `onCloned` 三个新参数 + `LaunchedEffect(selectedTab)` + `CloneRepoDialog` + `NotARepoContent(onInit,onClone)` | 任意目录、不重复状态栏 inset、克隆入口、懒加载触发 |
| 9 | GitEmptyStates.kt | `NotARepoContent(onInit, onClone)` | 空态两个按钮：初始化仓库 / 从远程克隆 |
| 10 | strings.xml | `fgit_init_repo` `fgit_clone*` `fgit_loading_changes` + `fgit_title` 改「Git 仓库」 | — |

## 重放后的自检

编译通过后，用下面几条确认补丁都在（任一缺失说明被上游覆盖了）：

```bash
grep -n "fun bindPath\|fun loadChanges\|fun cloneRepository\|fun initRepository" \
  feature/git/src/main/java/top/wkbin/taixu/ui/git/GitViewModel.kt
grep -n "fun clone(\|withStatus\|setInitialBranch" \
  feature/git/src/main/java/top/wkbin/taixu/ui/git/GitManager.kt
grep -n "directPath\|embedded\|onCloned\|CloneRepoDialog" \
  feature/git/src/main/java/top/wkbin/taixu/ui/git/GitScreen.kt
grep -n "featureGitModule" taixu/src/main/java/top/wkbin/taixu/di/TaiXuModules.kt
```

## 完整 diff

### GitManager.kt

```diff
--- a/feature/git/src/main/java/top/wkbin/taixu/ui/git/GitManager.kt
+++ b/feature/git/src/main/java/top/wkbin/taixu/ui/git/GitManager.kt
@@ -96,6 +96,38 @@
             }.getOrElse { GitOpResult.Failed(friendlyError(it)) }
         }
 
+    /**
+     * 克隆远程仓库到 [destHostPath]（HTTPS + Token，凭据按 host 从 [credentialsStore] 取）。
+     * 目标目录必须不存在或为空 —— JGit 的 clone 不接受非空目录。
+     */
+    suspend fun clone(
+        remoteUrl: String,
+        destHostPath: String,
+        onProgress: (GitProgress) -> Unit,
+    ): GitOpResult = withContext(Dispatchers.IO) {
+        runCatching {
+            val dir = File(destHostPath)
+            if (dir.exists() && dir.listFiles()?.isNotEmpty() == true) {
+                return@runCatching GitOpResult.Failed("目标目录非空：${'$'}{dir.absolutePath}")
+            }
+            val creds = runCatching { credentialsStore.get(GitCredentialsStore.extractHost(remoteUrl)) }.getOrNull()
+            val command = Git.cloneRepository()
+                .setURI(remoteUrl.trim())
+                .setDirectory(dir)
+                .setProgressMonitor(progressMonitor(onProgress))
+            if (creds != null) {
+                command.setCredentialsProvider(UsernamePasswordCredentialsProvider(creds.first, creds.second))
+            }
+            val git = command.call()
+            try {
+                // 克隆完成后仓库已落盘，句柄可以立刻释放
+            } finally {
+                git.close()
+            }
+            GitOpResult.Ok("已克隆到 ${'$'}{dir.absolutePath}")
+        }.getOrElse { GitOpResult.Failed(friendlyError(it)) }
+    }
+
     private fun shellEscape(value: String): String {
         val trimmed = value.trim()
         // POSIX sh：单引号包裹 + 内部单引号拆成 '\''，任意路径（含 $、`、"、空格）都安全。
@@ -118,6 +150,30 @@
     )
 
     /** 工作区全部改动（暂存区 + 未暂存 + 未跟踪），按路径排序 */
+    /**
+     * 把目录初始化为 Git 仓库（JGit init，不依赖 rootfs 里的 git 可执行）。
+     * 已经是仓库时直接返回成功。
+     */
+    suspend fun initRepository(hostPath: String): GitOpResult = withContext(Dispatchers.IO) {
+        runCatching {
+            val dir = File(hostPath)
+            if (!dir.exists() && !dir.mkdirs()) {
+                return@runCatching GitOpResult.Failed("目录不可创建：$hostPath")
+            }
+            if (RepositoryBuilder().findGitDir(dir).gitDir == null) {
+                // 默认分支用 main（现代仓库习惯）：老 JGit 默认 master，会让推送后远端多一条无关历史
+                val git = Git.init().setDirectory(dir).setInitialBranch("main").call()
+                try {
+                    // Android 无 /etc/gitconfig 与 user.home：先写仓库本地身份，避免首次提交失败
+                    ensureUserIdent(git.repository)
+                } finally {
+                    git.close()
+                }
+            }
+            GitOpResult.Ok("已初始化为 Git 仓库")
+        }.getOrElse { GitOpResult.Failed(friendlyError(it)) }
+    }
+
     suspend fun listChanges(hostPath: String): List<GitFileChange> = withContext(Dispatchers.IO) {
         withGit(hostPath) { git ->
             val status = git.status().call()
@@ -431,7 +487,7 @@
     // 概览：当前分支 / 分支列表 / 远程地址 / 领先落后 / 工作区状态
     // ------------------------------------------------------------------
 
-    suspend fun loadOverview(hostPath: String): GitOverview = withContext(Dispatchers.IO) {
+    suspend fun loadOverview(hostPath: String, withStatus: Boolean = true): GitOverview = withContext(Dispatchers.IO) {
         withGit(hostPath) { git ->
             val repo = git.repository
             val currentBranch = repo.branch ?: ""
@@ -467,7 +523,9 @@
                     .firstOrNull { it.name == "origin" } ?: git.remoteList().call().firstOrNull()
             }.getOrNull()?.urIs?.firstOrNull()?.toString() ?: ""
 
-            val status = runCatching { git.status().call() }.getOrNull()
+            // withStatus=false：进页面时跳过 JGit status（大仓库要遍历整个工作树），
+            // 徽章里的变更数等用户打开「改动」页签后再回填
+            val status = if (withStatus) runCatching { git.status().call() }.getOrNull() else null
             val uncommitted = status?.let {
                 it.added.size + it.changed.size + it.removed.size + it.modified.size +
                     it.conflicting.size + it.missing.size
```

### GitViewModel.kt

```diff
--- a/feature/git/src/main/java/top/wkbin/taixu/ui/git/GitViewModel.kt
+++ b/feature/git/src/main/java/top/wkbin/taixu/ui/git/GitViewModel.kt
@@ -13,7 +13,7 @@
 
 /** 正在执行的远程/分支操作 */
 enum class GitOperation {
-    PUSH, PULL, CHECKOUT, CREATE_BRANCH, DELETE_BRANCH, REFRESH, UNSHALLOW,
+    PUSH, PULL, CHECKOUT, CREATE_BRANCH, DELETE_BRANCH, REFRESH, UNSHALLOW, CLONE,
     STAGE, COMMIT, AI_MESSAGE, DISCARD, TAG, DETAIL,
 }
 
@@ -34,6 +34,10 @@
     val progress: GitProgress? = null,
     val credentialHosts: List<String> = emptyList(),
     val changes: List<GitManager.GitFileChange> = emptyList(),
+    /** 「改动」页签是否已经加载过：进页面时刻意不扫工作树（大仓库 JGit status 要一两秒），
+     *  等用户切到「改动」页签再加载。 */
+    val changesLoaded: Boolean = false,
+    val changesLoading: Boolean = false,
     val tags: List<GitManager.GitTagInfo> = emptyList(),
     /** 已加载的提交详情（hash → 完整信息+diff），点击提交行时懒加载 */
     val commitDetails: Map<String, String> = emptyMap(),
@@ -77,7 +81,7 @@
                     loading = false,
                 )
             }
-            if (isRepo) refreshInternal(showLoading = false)
+            if (isRepo) refreshInternal(showLoading = false, withChanges = false)
         }
     }
 
@@ -94,8 +98,11 @@
         if (!state.initialized || !state.isRepository || state.busy) return
         val path = state.projectPath
         viewModelScope.launch {
-            val overview = runCatching { gitManager.loadOverview(path) }
-            val changes = runCatching { gitManager.listChanges(path) }.getOrDefault(emptyList())
+            val overview = runCatching { gitManager.loadOverview(path, withStatus = state.changesLoaded) }
+            // 没打开过「改动」页签就别扫工作树（onResume 会被频繁调用）
+            val changes = if (state.changesLoaded) {
+                runCatching { gitManager.listChanges(path) }.getOrDefault(state.changes)
+            } else state.changes
             val tags = runCatching { gitManager.listTags(path) }.getOrDefault(emptyList())
             _uiState.update { s ->
                 s.copy(
@@ -108,16 +115,62 @@
         }
     }
 
-    private fun refreshInternal(showLoading: Boolean) {
+    /**
+     * 直接按宿主路径绑定仓库（塔菲：任意目录，不经太墟工作区项目）。
+     * 与 [bind] 的区别只是跳过 workspaceManager 查找，其余流程一致。
+     */
+    fun bindPath(hostPath: String, displayName: String = "", linuxPath: String = "") {
+        val key = "path:$hostPath"
+        if (lastProjectName == key && _uiState.value.initialized) return
+        lastProjectName = key
+        viewModelScope.launch {
+            val name = displayName.ifBlank { java.io.File(hostPath).name.ifBlank { hostPath } }
+            _uiState.update { it.copy(projectName = name, initialized = true, loading = true) }
+            val isRepo = gitManager.isRepository(hostPath)
+            _uiState.update {
+                it.copy(
+                    projectPath = hostPath,
+                    projectLinuxPath = linuxPath.ifBlank { hostPath },
+                    isRepository = isRepo,
+                    loading = false,
+                )
+            }
+            if (isRepo) refreshInternal(showLoading = false, withChanges = false)
+        }
+    }
+
+    /** 把当前路径初始化为 Git 仓库（JGit init），成功后立刻刷新概览 */
+    fun initRepository() {
+        val path = _uiState.value.projectPath
+        if (path.isBlank() || _uiState.value.busy) return
+        viewModelScope.launch {
+            _uiState.update { it.copy(operation = GitOperation.REFRESH, error = null) }
+            val result = gitManager.initRepository(path)
+            _uiState.update {
+                it.copy(
+                    operation = null,
+                    notice = (result as? GitOpResult.Ok)?.message,
+                    error = (result as? GitOpResult.Failed)?.message,
+                )
+            }
+            if (result is GitOpResult.Ok) refreshInternal(showLoading = true)
+        }
+    }
+
+    private fun refreshInternal(showLoading: Boolean, withChanges: Boolean = true) {
         val path = _uiState.value.projectPath
         if (path.isBlank() || _uiState.value.busy) return
         viewModelScope.launch {
             _uiState.update { it.copy(operation = GitOperation.REFRESH, loading = showLoading, commitsLoading = true, error = null) }
-            val overview = runCatching { gitManager.loadOverview(path) }
+            val overview = runCatching { gitManager.loadOverview(path, withStatus = withChanges) }
             val commits = runCatching { gitManager.loadCommitGraph(path) }
             val hosts = runCatching { credentialsStore.listHosts() }.getOrDefault(emptyList())
             val shallow = gitManager.isShallow(path)
-            val changes = runCatching { gitManager.listChanges(path) }.getOrDefault(emptyList())
+            val changes = if (withChanges) {
+                runCatching { gitManager.listChanges(path) }.getOrDefault(emptyList())
+            } else {
+                _uiState.value.changes
+            }
             val tags = runCatching { gitManager.listTags(path) }.getOrDefault(emptyList())
             _uiState.update { state ->
                 state.copy(
@@ -130,10 +183,65 @@
                     credentialHosts = hosts,
                     isShallow = shallow,
                     changes = changes,
+                    changesLoaded = state.changesLoaded || withChanges,
                     tags = tags,
                 )
             }
         }
+    }
+
+    /**
+     * 克隆远程仓库到 [destPath]（即当前打开的空目录）。
+     * 成功后切换到该仓库，并通过 [onDone] 通知宿主更新选中的仓库路径。
+     */
+    fun cloneRepository(remoteUrl: String, destPath: String, onDone: (String) -> Unit = {}) {
+        if (remoteUrl.isBlank() || destPath.isBlank() || _uiState.value.busy) return
+        viewModelScope.launch {
+            _uiState.update { it.copy(operation = GitOperation.CLONE, error = null, progress = null) }
+            val result = gitManager.clone(remoteUrl.trim(), destPath.trim()) { p ->
+                _uiState.update { it.copy(progress = p) }
+            }
+            _uiState.update { it.copy(operation = null, progress = null) }
+            when (result) {
+                is GitOpResult.Ok -> {
+                    _uiState.update { it.copy(notice = result.message) }
+                    // 路径没变、但目录内容变了：清掉「同路径不重复绑定」的缓存，强制重新探测仓库
+                    lastProjectName = null
+                    bindPath(destPath.trim(), java.io.File(destPath.trim()).name)
+                    onDone(destPath.trim())
+                }
+                is GitOpResult.Failed -> _uiState.update { it.copy(error = result.message) }
+            }
+        }
+    }
+
+    /**
+     * 只加载「改动」列表（[GitScreen] 切到「改动」页签时调用）。
+     * 大仓库的 JGit status 要一两秒，放到用户真的要看改动时再扫。
+     */
+    fun loadChanges() {
+        val state = _uiState.value
+        if (!state.initialized || !state.isRepository || state.busy) return
+        if (state.changesLoaded || state.changesLoading) return
+        val path = state.projectPath
+        if (path.isBlank()) return
+        viewModelScope.launch {
+            _uiState.update { it.copy(changesLoading = true) }
+            val changes = runCatching { gitManager.listChanges(path) }.getOrDefault(emptyList())
+            _uiState.update { s ->
+                val untracked = changes.count { it.changeType == GitManager.ChangeType.UNTRACKED }
+                s.copy(
+                    changesLoading = false,
+                    changesLoaded = true,
+                    changes = changes,
+                    // 顺带回填概览里的变更徽章（进页面时为了不扫工作树跳过了 status）
+                    overview = s.overview?.copy(
+                        uncommittedChanges = changes.size - untracked,
+                        untrackedFiles = untracked,
+                    ),
+                )
+            }
+        }
     }
 
     fun checkout(branch: GitBranchInfo) {
```

### GitScreen.kt

```diff
--- a/feature/git/src/main/java/top/wkbin/taixu/ui/git/GitScreen.kt
+++ b/feature/git/src/main/java/top/wkbin/taixu/ui/git/GitScreen.kt
@@ -73,11 +73,20 @@
     projectName: String,
     onBack: () -> Unit,
     viewModel: GitViewModel? = previewOrNull { koinViewModel() },
+    /** 非空时直接按宿主目录绑定仓库（不经太墟工作区项目） */
+    directPath: String? = null,
+    /** 嵌在宿主已处理状态栏 inset 的页面里时为 true：不再重复 statusBarsPadding */
+    embedded: Boolean = false,
+    /** 克隆完成后回调新仓库路径（宿主据此更新自己记录的仓库目录） */
+    onCloned: (String) -> Unit = {},
 ) {
     val state by viewModel?.uiState?.collectAsStateWithLifecycle() ?: previewStateOf(GitUiState())
     val context = LocalContext.current
 
-    LaunchedEffect(projectName) { viewModel?.bind(projectName) }
+    LaunchedEffect(projectName, directPath) {
+        if (!directPath.isNullOrBlank()) viewModel?.bindPath(directPath, projectName)
+        else viewModel?.bind(projectName)
+    }
 
     LaunchedEffect(state.notice) {
         state.notice?.let {
@@ -88,6 +97,7 @@
 
     var selectedTab by rememberSaveable { mutableIntStateOf(0) }
     var showCreateBranch by remember { mutableStateOf(false) }
+    var showClone by remember { mutableStateOf(false) }
     var showCredentials by remember { mutableStateOf(false) }
     var showCreateTag by remember { mutableStateOf(false) }
     var deleteTarget by remember { mutableStateOf<GitBranchInfo?>(null) }
@@ -111,7 +121,7 @@
         Column(
             modifier = Modifier
                 .fillMaxSize()
-                .statusBarsPadding(),
+                .then(if (embedded) Modifier else Modifier.statusBarsPadding()),
         ) {
         // 顶栏
         Row(
@@ -158,7 +168,10 @@
                 }
             }
 
-            !state.isRepository -> NotARepoContent()
+            !state.isRepository -> NotARepoContent(
+                onInit = { viewModel?.initRepository() },
+                onClone = { showClone = true },
+            )
 
             else -> {
                 val overview = state.overview
@@ -314,6 +327,22 @@
         )
     }
 
+    if (showClone) {
+        CloneRepoDialog(
+            projectPath = state.projectPath,
+            busy = state.operation == GitOperation.CLONE,
+            progress = state.progress,
+            error = state.error,
+            onDismiss = { showClone = false },
+            onClone = { url ->
+                viewModel?.cloneRepository(url, state.projectPath) { path ->
+                    showClone = false
+                    onCloned(path)
+                }
+            },
+        )
+    }
+
     deleteTarget?.let { branch ->
         RuntimeAlertDialog(
             onDismissRequest = { deleteTarget = null },
@@ -1406,3 +1435,67 @@
         )
     }
 }
+
+/** 克隆远程仓库到当前打开的空目录（HTTPS + Token 走已保存凭据） */
+@Composable
+private fun CloneRepoDialog(
+    projectPath: String,
+    busy: Boolean,
+    progress: GitProgress?,
+    error: String?,
+    onDismiss: () -> Unit,
+    onClone: (String) -> Unit,
+) {
+    var url by remember { mutableStateOf("") }
+    RuntimeAlertDialog(
+        onDismissRequest = { if (!busy) onDismiss() },
+        title = { Text(stringResource(R.string.fgit_clone_title)) },
+        text = {
+            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
+                Text(
+                    stringResource(R.string.fgit_clone_hint, projectPath),
+                    style = MaterialTheme.typography.bodySmall,
+                    color = MaterialTheme.colorScheme.onSurfaceVariant,
+                )
+                OutlinedTextField(
+                    value = url,
+                    onValueChange = { url = it },
+                    singleLine = true,
+                    label = { Text(stringResource(R.string.fgit_clone_url)) },
+                    modifier = Modifier.fillMaxWidth(),
+                )
+                if (busy) {
+                    Row(
+                        verticalAlignment = Alignment.CenterVertically,
+                        horizontalArrangement = Arrangement.spacedBy(8.dp),
+                    ) {
+                        RuntimeCircularProgressIndicator(Modifier.size(14.dp))
+                        Text(
+                            progress?.let { p ->
+                                if (p.total > 0) "${p.title} ${p.completed * 100 / p.total}%" else p.title
+                            } ?: stringResource(R.string.fgit_clone_running),
+                            style = MaterialTheme.typography.bodySmall,
+                            color = MaterialTheme.colorScheme.onSurfaceVariant,
+                        )
+                    }
+                } else if (error != null) {
+                    Text(
+                        error,
+                        style = MaterialTheme.typography.bodySmall,
+                        color = MaterialTheme.colorScheme.error,
+                    )
+                }
+            }
+        },
+        confirmButton = {
+            RuntimeTextButton(onClick = { if (!busy && url.isNotBlank()) onClone(url.trim()) }) {
+                Text(stringResource(R.string.fgit_clone_start))
+            }
+        },
+        dismissButton = {
+            RuntimeTextButton(onClick = { if (!busy) onDismiss() }) {
+                Text(stringResource(R.string.fgit_cancel))
+            }
+        },
+    )
+}
```

### GitEmptyStates.kt

```diff
--- a/feature/git/src/main/java/top/wkbin/taixu/ui/git/GitEmptyStates.kt
+++ b/feature/git/src/main/java/top/wkbin/taixu/ui/git/GitEmptyStates.kt
@@ -7,7 +7,9 @@
 import androidx.compose.foundation.layout.fillMaxSize
 import androidx.compose.foundation.layout.fillMaxWidth
 import androidx.compose.foundation.layout.padding
+import androidx.compose.material3.Button
 import androidx.compose.material3.MaterialTheme
+import androidx.compose.material3.OutlinedButton
 import androidx.compose.material3.Text
 import androidx.compose.runtime.Composable
 import androidx.compose.ui.Alignment
@@ -25,7 +27,7 @@
 // ----------------------------------------------------------------------
 
 @Composable
-internal fun NotARepoContent() {
+internal fun NotARepoContent(onInit: (() -> Unit)? = null, onClone: (() -> Unit)? = null) {
     Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
         Column(
             horizontalAlignment = Alignment.CenterHorizontally,
@@ -45,6 +47,16 @@
                 textAlign = TextAlign.Center,
                 modifier = Modifier.padding(horizontal = 12.dp),
             )
+            if (onInit != null) {
+                Button(onClick = onInit) {
+                    Text(stringResource(R.string.fgit_init_repo))
+                }
+            }
+            if (onClone != null) {
+                OutlinedButton(onClick = onClone) {
+                    Text(stringResource(R.string.fgit_clone))
+                }
+            }
         }
     }
 }
```

### strings.xml

```diff
--- a/feature/git/src/main/res/values/strings.xml
+++ b/feature/git/src/main/res/values/strings.xml
@@ -1,12 +1,13 @@
 <?xml version="1.0" encoding="utf-8"?>
 <resources>
-    <string name="fgit_title">分支管理</string>
+    <string name="fgit_title">Git 仓库</string>
     <string name="fgit_loading">正在读取仓库…</string>
     <string name="fgit_tab_branches">分支</string>
     <string name="fgit_tab_branches_count">分支 %1$d</string>
     <string name="fgit_tab_commits">提交</string>
 
     <string name="fgit_not_repo_title">当前工作区不是 Git 仓库</string>
+    <string name="fgit_init_repo">初始化仓库</string>
     <string name="fgit_not_repo_hint">让智能体执行 git init / git clone，或在创建项目时选择「从 Git 导入」，之后即可在这里管理分支与提交</string>
 
     <string name="fgit_pull">拉取</string>
@@ -27,6 +28,12 @@
     <string name="fgit_delete_branch_title">删除分支</string>
     <string name="fgit_delete_branch_confirm">确定删除分支 %1$s 吗？未合并的提交将不可恢复。</string>
     <string name="fgit_delete">删除</string>
+    <string name="fgit_clone">从远程克隆</string>
+    <string name="fgit_clone_title">克隆远程仓库</string>
+    <string name="fgit_clone_hint">将克隆到：%1$s（目录需为空）</string>
+    <string name="fgit_clone_url">远程地址（https://…）</string>
+    <string name="fgit_clone_start">开始克隆</string>
+    <string name="fgit_clone_running">正在克隆…</string>
     <string name="fgit_cancel">取消</string>
 
     <string name="fgit_no_commits">暂无提交记录</string>
@@ -38,6 +45,7 @@
 
     <string name="fgit_tab_changes">改动</string>
     <string name="fgit_tab_changes_count">改动 %1$d</string>
+    <string name="fgit_loading_changes">正在读取改动…</string>
     <string name="fgit_no_changes">工作区很干净，没有待提交的改动</string>
     <string name="fgit_staged_count">已暂存 %1$d / %2$d</string>
     <string name="fgit_stage_all">全部暂存</string>
```
