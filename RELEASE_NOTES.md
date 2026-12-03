## 塔菲逆核 v1.8.3 —— AI 多通道故障转移

### 能力

配了多条 AI 通道时，发请求前先探一下当前通道，挂了**自动按顺序切到能用的那条**：

- **判定「值得换」的错误**：网络不通（code=0）、401/403（key 失效）、404（端点或模型不存在）、
  408、429（限流/欠费）、5xx（上游故障）。业务性 400/422 不换 —— 换通道也是同样的错。
- **探测代价可控**：短超时（连接 5s / 读 8s）+ `max_tokens=1` 的真实请求；成功过的通道缓存 5 分钟；
  全挂时最多探 3 条，不会把用户卡在启动上。
- **覆盖三条链路**：AI 深度分析、动态分析、多智能体编排（都走 `AgentKernel` 单点）。
- **AI 设置页新增「通道故障转移」开关**（默认开）：关掉后回到只用激活通道，零额外请求。
- 通道内容变更（保存 key/端点、新增、删除）、手动切换、备份恢复后都会立刻清掉成功缓存。

### 为什么是「请求前探测」而不是「失败重试」

AI 请求是长连接流式，一轮可能跑几分钟、中间反复执行工具调用。失败后重放会**重复副作用**
（工具已经跑过了），所以把选择提到入口，而不是中途回滚。

### 工程

- `AiProbe` 增加 `connectTimeoutMs` / `readTimeoutMs` 参数（默认值不变，其它调用点无感）
- `AgentKernel.engine` 改为 `suspend`（唯一调用点在 suspend 上下文）
- `SettingsStore.ensureUsableAiChannel()` 用 `runCatchingCancellable`：探测期间用户关页面，
  不能把 CancellationException 吞成「可用」

## 塔菲逆核 v1.8.2 —— 上游同步（太墟 v1.15.0）+ 自检页退出诊断 + Git 记住仓库

### 上游同步

核对结果：SOMCP 仍是 v1.0.23（之后只有 README/ktlint 类提交，无代码改动）；太墟发了 **v1.15.0**，
从里面挑了两项对塔菲有用的：

**StartupTimeline（rootfs 配置分阶段耗时）**
装 / 更新 Linux 环境时打一行 `[taixu] startup(rootfs-xxx): app=…, prepare=…, finalize=…, total=…`，
超过 30 秒的冷启动窗口会自动省略 `app=` 段（热重启没有意义）。装环境慢时能直接看出卡在配置阶段哪一段。

**ProcessExitDiagnostics（进程退出历史）**
`设置 → 自检` 新增「最近进程退出」区块，读 Android 11+ 的 `ApplicationExitInfo`：
能区分 **JVM 未捕获崩溃 / Native 层崩溃 / ANR / 系统低内存强杀（LMK）/ 资源超限**，
并带退出码、重要级与 PSS/RSS 水位。之前只有 CrashReporter 记 Java 崩溃，ANR 和 native 崩溃是盲区。

### Git 页

从仓库返回选择页不再清空路径：下次进「设置 → Git 仓库」直接回到上次那个仓库，不用重新输。
目录被删时仍会自动退回选择页（`takeExistingDir` 兜底）。

## 塔菲逆核 v1.8.1 —— Git 暂存/丢弃一致性 + feature:git 补丁防退化

### Bug 修复

**全部暂存 / 全部取消暂存 / 丢弃文件后，顶部「N 个变更」徽章不更新**

这三条路径原来各自调 `listChanges()` 后只替换 `changes`，没有重算 overview 里的
uncommitted / untracked 计数 —— 列表已经变了，徽章还停在旧数字。更糟的是 `listChanges` 一旦失败，
`getOrDefault(emptyList())` 会把列表清空，界面直接显示「工作区很干净」，看起来像改动凭空消失。

现在统一走 `refreshInternal()`：列表与徽章一起刷新，失败时保留原列表。

### 工程：feature:git 补丁不再可能被静默覆盖

`feature/git` 是 vendored 自太墟的模块，塔菲在上面打了 **10 处补丁**（`directPath` / `bindPath` /
`clone` / `loadOverview(withStatus)` / 改动懒加载 / 初始化仓库 / 克隆弹窗 …）。

同步上游时如果整文件覆盖，Git 页会**编译通过但功能退回旧形态**（只能管太墟工作区、需要 rootfs 里装 git），
这种退化在编译和单测里都发现不了。所以：

- 新增 `docs/feature-git-patches.md`：10 处补丁点清单 + 重放后的自检命令 + 完整 unified diff
  （带 `a/` `b/` 前缀，可直接 `git apply`）
- `build-apk.yml` 新增「feature:git 本地补丁自检」步骤：按符号 grep，缺任何一个直接失败并指向文档

## 塔菲逆核 v1.8.0 —— Git 页支持克隆远程仓库 + 进页面零工作树扫描

### 克隆远程仓库

Git 页的「不是仓库」空态现在有两个入口：**初始化仓库** 和 **从远程克隆**。

克隆目标就是设置页里选的那个目录（目录需为空或不存在），填 URL 点「开始克隆」：

- HTTPS + Token：凭据按 host 从「凭据」弹窗里取（私有仓库先在那里存 Personal Access Token）
- 实时进度：JGit `ProgressMonitor` 的四段（压缩对象 / 接收对象 / 更新引用 / 检出文件）带百分比
- 完成后自动切换到这个仓库，直接进分支 / 提交界面

### 进页面不再扫两遍工作树

上一版把「改动」列表延到了切页签时加载，但 `loadOverview` 自己也会跑一次 JGit status
（为了顶部「N 个变更」徽章）—— 所以进页面其实还是全树扫描了一遍。这次 `loadOverview(withStatus)`
也支持跳过，变更徽章等打开「改动」页签后从改动列表回填。

现在进 Git 页只读 refs / 远程地址 / ahead-behind，不再碰工作树。

### 验证

JGit 5.13.5 的 `init → add → commit → cloneRepository(setProgressMonitor) → log` 全流程在 JVM 跑通，
进度回调按 `beginTask` / `update` 正常触发（一次本地克隆 22 次回调），克隆后分支与文件齐全。

## 塔菲逆核 v1.7.9 —— Git 打开即用（改动列表懒加载）+ 日志轮询去重 + 3 个真 bug

### Git 页：打开仓库不再等 JGit 扫工作树

进 Git 页原先一次性拉概览 + 提交树 + 改动 + 标签四份。其中「改动」走 JGit status，会遍历整个
工作树 —— 几万个文件的仓库要一两秒，而用户进来多半先看分支和提交。

现在进页面只拉概览 / 提交树 / 标签，改动列表延到切到「**改动**」页签时才加载（页签里有
「正在读取改动…」态）；`onResume` 的轻量刷新也只在已经加载过改动时才重新扫。

「初始化仓库」的默认分支改成 `main`（JGit 默认 `master`，推到远端会多出一条无关历史）。

### Bug 修复

**分析页换 SO 后停在失效视图**：停在 cfg / 伪 C / 函数详情这类依赖上一个 SO 的视图上时只剩空态，
看起来像"打开失败"。现在换文件统一回到函数列表。

**logcat 轮询兜底会叠加**：自检降级与「切换特权通道」各调一次 `startPolling`，两路并发把同一行
日志重复写进缓冲（表现是日志成对出现）。现在 `startPolling` 先取消上一路，`stop()` 也一起取消。

### 顺带验证

JGit 5.13.5 的 `init → add → status → commit → reopen` 全流程在 JVM 上跑通（含无 system config
的环境），确认「初始化仓库 + 首次提交」这条链不会因 JGit API 差异失败。

## 塔菲逆核 v1.7.8 —— 分析页换 SO 不再串数据 + Git 页可用性补齐

### 分析页：换 SO 时重建整棵视图树

分析页有一百多处视图状态是 `remember { mutableStateOf(...) }` 且没有把工作区当 key，
于是上一个 SO 的结果（伪 C、交叉引用、去平坦化报告、XOR 结果、签名批量还原…）会在新打开的
SO 上继续显示 —— 看起来就像「刚打开的文件已经有分析结果了」。逐个补 `remember(ws)` 既不现实
也容易漏，改为在视图分发处包一层：

```kotlin
key(tools.sharedWorkspaceId) {
    when (view) { ... }
}
```

切 SO 时整棵子树重建（所有视图状态一起归零），同一 SO 内切视图则照常保留状态。
（`AnalysisWorkspace.kt` 有「只许收缩」的行数门禁，所以只加了 4 行，仍在基线 13823 之内。）

工具层的状态是另一半：`resetForNewWorkspace()` 原来只清分析页缓存（列表 / 反汇编 / 伪 C / CFG / 签名），
**反编译、模拟、SO 分析、回编、脱壳、编辑** 六个页面的输出会原样挂到新文件名下。
现已全部补齐，并顺带修了「换文件时 CFG 查询中 → loading 永久停在转圈」。
另外从 **Unidbg 面板**打开 SO 原本不会走这条清理逻辑，现在也会重置。

### Git 页

- **可以打开尚不存在的目录**：新建仓库时直接输一个空路径进去，点「初始化仓库」即可
  （内部 `mkdirs` 后 `git init`，并写入本地 `user.name` / `user.email`）。
- 页面标题从「分支管理」改为「**Git 仓库**」—— 页面里还有提交、改动、标签、远程，
  旧标题只覆盖了四分之一的功能。

## 塔菲逆核 v1.7.7 —— Git 页换成 JGit（Xed/太墟 GitScreen）+ Shizuku 超时修复

### Git 页重构：不再依赖 rootfs

设置 → Git 仓库现在直接复用太墟（Xed 血统）的 `feature:git` —— `GitScreen`：

- **分支**：列表、切换、新建、删除（含分离头指针提示）
- **提交**：多色泳道提交树（哈希 / 作者 / 时间 / refs 标签），点开看完整信息与 diff
- **改动**：暂存区 / 未暂存 / 未跟踪分列，支持单个文件暂存、全部暂存、取消暂存、丢弃
- **标签**：新建（含附注）、删除
- **远程**：推送 / 拉取（HTTPS +Token，凭据按 host 保存到系统密钥库），推送前有预览
- **仓库**：JGit 在主进程直接读写 `.git` —— 不启 proot、不需要 rootfs 里装 git，打开即用

配套改动：

- 目录还不是仓库时显示「**初始化仓库**」按钮（`git init` 并写入本地 `user.name` / `user.email`，
  避免 Android 上没有 `/etc/gitconfig` 导致的首次提交失败）
- 设置页本身只做「选目录」（路径输入 + 工作区目录 / 应用私有目录快捷入口），选中后整屏交给 GitScreen
- Koin 挂上 `featureGitModule`，视图模型 / 凭据存储 / GitManager 由 DI 提供

### Bug 修复

**Shizuku 通道忽略超时** —— `PermissionManager.execShizuku` 把 `timeoutSec` 参数完全丢掉，
而 UserService 的 `executeNow` 内部兜底是 **600 秒**。在 rootfs 里跑一条挂住的命令
（`sleep`、等待 stdin、网络无响应）时，上层传给 rootfs 的 60 秒超时等于不存在，
表现就是「执行中」一直转圈十分钟。现在按调用方超时主动放弃等待，且执行池与
`ForkJoinPool.commonPool` 隔离（否则一条挂死命令会吃掉全进程的并行度）。

**加固报告结构层串行** —— 「结构层判定」原先依次调 `taffy_so_packer_fingerprint` 与
`taffy_so_anti_debug`，每个都要跑一遍 native ELF 分析，串行等于两倍等待；改为并行发起。

## 塔菲逆核 v1.7.6 —— 上游同步（太墟 v1.12→v1.14 / SOMCP）+ 启动「第一下不等」+ 真 bug

### 上游同步：太墟 v1.12 → v1.14

**JGit 7.8.1 → 5.13.5.202508271544-r**

JGit 6.x 起依赖 Java 11 API（`InputStream.readNBytes`，Android 13 / API 33 才内置）。本项目 minSdk 29，
在 Android 10–12 上任何走到这些路径的 Git 调用都会抛 `NoSuchMethodError` —— 而 `LinkageError`
不是 `Exception`，`catch (e: Exception)` 拦不住，只能崩。上游现在固定在 Java 8 LTS 的 5.13.x 分支。
配套删掉了 `GitManager` 里 6.x 才有的 `ProgressMonitor.showDuration` override。

（`feature:git` 目前没有接入塔菲界面 —— 塔菲的 Git 页走 rootfs 里的 git 命令行 ——
但它的依赖确实打在 APK 里：这是 3.4 MB 包体，也是一条会被误触的崩溃路径。）

**setup_jadx.sh：JADX 安装从来没成功过**

发行 tag 带前缀 `v`（`v1.5.0`），而 zip 资源名不带（`jadx-1.5.0.zip`）。原实现用同一个变量拼两处，
实际请求的是 `jadx-v1.5.0.zip` —— 三个镜像全部 404。于是终端里「安装 JADX-CLI」永远停在下载失败。
现在 tag 与版本号分开，并补了 `--print-urls` 无网络回归入口（可以直接断言最终 URL）。

**PRoot 停止改三级链路**

PRoot 是 tracer：它对 SIGTERM 没有反应；直接 SIGKILL 会让它 trace 的全部子进程 reparent 到 init，
继续占着端口、锁着 rootfs 目录 —— 用户看到的就是「port already in use」「umount: target is busy」，
而且重启 App 也收不回来。现在按上游同源实现改成 **SIGTERM → SIGQUIT（tracer 自己收掉 tracee）→ SIGKILL**，
并在杀根之前快照整棵后代，最后按快照逐个补刀。`Process.pid()` 是 API 33 才有的方法，
子进程 pid 改从 `/proc/self/task/<tid>/children` 读。

**sora-editor 0.24.7 试过、回退了**

0.24.7 移除了 `CodeEditor.setDiagnostics(DiagnosticsContainer)`，改成 `registerDiagnosticProvider` 机制，
属于破坏性 API 变更。它不是本版必须的东西，先留在 0.24.6，等有明确收益再整体适配。

### 上游同步：SOMCP

v1.0.23 之后只有 CI / license / README 类调整。唯一实质修复是 #38「伪 C 打印器空指针」——
塔菲在 v1.5.87 已经同源修过（守卫 console context + `pdg → pdgj → pdd` 回退链），本次无需再跟。

### 启动：「点哪都快」这一批做的是「别让第一下等」

**权限探测移出主线程** —— 真正的元凶

`Application.onCreate` 里原来会直接调 `isRootAvailable()` 只为打一行日志。它是
`su id` 的一次 fork + 等待（超时 8 秒）：有 root 的设备上，Root 管理器弹授权框、用户没点，
主线程就会一直等到超时 —— 表现就是「启动白屏几秒」。现在这行日志和 Logcat 提示都挪到后台。

**引擎预热提前到用户点击之前**

`NativeSoEngine` 构造会 dlopen LIEF / XAnSo / unidbg / Frida 四套 native。
现在首屏稳定后（约 4 秒）由低优先级后台线程预热，第一次点「打开文件」不再等这段加载。

**启动分段计时**

应用日志里直接给 `boot=xx ms taixu=xx ms verify=xx ms`，卡在哪一段可以直接读出来，
不再是靠猜。

### 顺带修掉的真 bug

**rootfs 执行超时其实无效**

先阻塞读完管道、再 `waitFor(timeout)` —— 命令「不输出也不退出」时永远走不到超时那一步，
rootfs 里一条 `sleep 999` 就能把执行通道永久占住。现在由看门狗线程到点强杀。

**内核切换后 ExtraKeys 的 `⇤ / ⇥` 是假按钮**（上一批残留）

它们滚的是 BasicTextField 时代的 ScrollState，sora 根本不看它 —— 改成「上移行 / 下移行」。

## 塔菲逆核 v1.7.5 —— 编辑器第五批排查（保存 / 多标签 / 备份语义 / 假开关）

### 保存：草稿不再每点一次就多出一个文件

未命名草稿保存后没记住落点，`currentFilePath` 一直是 null，于是每次「保存」都按时间戳新建一份，
`editor_files/` 里堆一串副本；两份都叫「草稿」时还会互相覆盖。现在首次落盘按标签 uid 起名
（`draft-xxxxxxxx.<扩展名>`），之后沿用同一路径，标签名与 untitled 标记同步更新。

### 打开文件：补上限、补类型闸门、补路径约束

「最近文件」与会话恢复走的是裸 `readText()`：没有 8 MiB 上限、不判二进制、也不防 `../` 穿越。
现在与工作区打开完全一致（体积 + 文本嗅探 + 必须落在 `editor_files` 内），并记住完整路径
（不记的话保存时又被当成草稿另存一份）。

### 关闭标签：只备份真有改动的，且不和 diff 基线抢目录

- 干净的标签关闭时也写一份 `.bak`，会把「回滚」的目标换成刚关闭那份内容。
- 关闭备份与「保存前快照」原来同在 `editor_files/backup`，而后者正是行级改动标记的基线 ——
  关一个脏标签，重新打开同一文件标记就全消失。现在关闭备份单独放 `editor_files/closed/`，
  回滚时两个目录都找。

### 关闭别的标签不再重置当前编辑区

关掉一个非当前标签会走一遍「重设编辑器」：光标跳回文首、撤销栈清空，而且用的是节流快照
（最后几次按键会丢）。现在只有当前标签被动到时才重设。

### 新建标签不再被上一个标签的正文污染

`ensureTab` 只往标签栏加了一项、没清编辑区，2 秒后的自动会话会把上一个标签的正文写进这份空标签
（读盘失败时最明显）。

### 大文件：大纲与补全词表加闸门

两者都要对全篇跑正则。2 MB 文件上每 250 ms 一次全篇扫描，输入会明显发涩。现在 >200 KB 跳过，
大纲面板会说明原因并提示改用「上一块 / 下一块」导航。

### 换 sora 之后的残留

- ExtraKeys 的 `⇤ / ⇥` 滚的是 BasicTextField 时代的 ScrollState —— 点了完全没反应（假按钮），
  改成「上移行 / 下移行」（长按连续挪）。
- 「不折行」时按最长行量内容宽度的整段计算没有任何使用者，却每次按键都跑一遍 20k 行 `replace`，删掉。
- 编辑器 View 还没挂载就 `setText` 会丢文本（页面重建 / 异步打开文件的竞态）：句柄现在先记下，挂载时回填。

### 一批「看着能用其实没生效」的开关

- **窗口化（大文件只读）**：手动拨开后下一次按键就被自动判定拨回去。
- **工作区树刷新 `↻`**：`wsTreeExpanded = wsTreeExpanded`（自己赋值给自己），永远不刷新。
- **会话恢复点「忽略」**：只清了元信息，`autosave.json` 还在，下次进编辑器又问一遍。
- **控制台 30 秒超时**：先读完管道再 `waitFor`，`sleep` / 等 stdin 的命令会让控制台永久停在「执行中」；
  `busy` 也没有 finally 兜底。现在超时由看门狗线程强杀进程。
- **JSON 的「运行」**：把整份格式化结果倒进控制台，还说「已格式化」（其实没有写回正文），改成校验 + 前 40 行预览。
- **语法包**：每次安装/删除都把当前选中的包重置成第一个。

### 其它

- 查找面板每次点「下一个」都对着全文重搜 → 复用已经算好的命中表。
- 跳转框的字节偏移转字符索引按码点算（原来每个字符分配一个 ByteArray）。
- 行级改动标记对含空格 / 括号的文件名永远找不到基线（备份名做过消毒，匹配却用原始文件名）。

## 塔菲逆核 v1.7.4 —— 清理 CM6 遗留 + 第四批排查

### 清理：删掉 CodeMirror 6 的全部遗留

内核换 sora 之后，WebView 那一套已经完全不执行了，但还留在包里：

- `CodeMirrorView.kt`（19 KB）：句柄、WebView 容器、JS 桥
- `assets/editor/cm.js`（841 KB）+ `index.html`（2.9 KB）

保留的只有两个与内核无关的数据类型 `CmSel` / `CmDiag`，已搬到独立的 `EditorCompat.kt`。
**APK 因此少约 840 KB。**

### 离开确认：看所有标签，不只看当前

`EditorSession.dirty` 只反映当前标签 —— A 标签改了没保存、切到干净的 B 标签再切底部导航，
不会提示「有未保存修改」。现在按「任一标签脏」判断。

### 保存前备份：上限从 256 MiB 收到 16 MiB

`snapshotIfChanged` 会整份复制原文件当 diff 基线，保留 5 份。原上限是 256 MiB ——
大文件下光备份就能吃掉 1.3 GB 私有目录。编辑器本来只打开 ≤8 MiB 的文本，收到 16 MiB 足够。

### LSP 没配好时不再谎报「无诊断问题」

`requestDiagnostics` 以前在 `LspClient.ensureStarted` 失败时也输出「（无诊断问题）」，
等于告诉用户「代码没问题」。现在明确说「LSP 未启动」，并指出内置的结构性检查（括号/语法）
是实时生效的。`Thread.sleep` 也换成了 `delay`（不阻塞线程池）。

### 补全：删字不再弹候选

补全触发只看「停顿 500ms」，所以按退格删字也会弹。现在只有文本**变长**才记一次输入
时间点（删除/整段替换不触发）。

## 塔菲逆核 v1.7.3 —— 编辑器业务层排查第三批（命令真实性）

这一批盯的是「命令存在、点了却没效果」的假按钮。

### 折叠 / 缩进参考线：置灰而不是假装能用

sora 0.24 没有「隐藏行」的折叠内核，也没有缩进参考线。之前这两组命令排在命令面板里，
点了什么都不发生（折叠三条只是调了空实现，缩进参考线还会回一句「始终生效」的误导提示）。

现在 `折叠全部 / 展开全部 / 折叠当前块 / 缩进参考线` 四条命令**置灰**，标签后缀标注
「当前内核不支持」。要按块移动请用「上一块 / 下一块」（走词法分析出的块起始行）。

### 自动配对括号 / 自动缩进：真正生效

这两个开关以前只切了一个变量，然后提示「由编辑器库提供，始终生效」—— 关不掉。

现在接到语言层：`getSymbolPairs()` 在关闭时返回空配对表，`getIndentAdvance()` 在关闭时返回 0。
切换后立即重建语言配置（不影响文本与光标）。

### 大纲：补上 JSON / XML

- JSON：列出顶层键（缩进 ≤4 的 `"key":`）
- XML：列出元素名（排除 `</tag>`）+ `android:id`

之前这两种语言走的是通用兜底正则，基本什么也抓不到。

### 终端：内置 Python 没有 pip 时给明确指引

在 Python 会话里输入 `pip install xxx`，现在会直接说明「内置 Python 只带标准库，没有
pip」，并给出两条可用路径（shell 里的系统 Python / Linux rootfs），而不是抛一个
`SyntaxError` 让用户猜。

### 回滚：能找到「保存前」的备份

备份有两套命名（保存前快照 `<名>.<时间戳>.bak`、关标签 `<名>-<uid8>.<时间戳>.bak`），
`rollbackLatest` 原来只匹配后者。现在两套都匹配。

## 塔菲逆核 v1.7.2 —— 编辑器业务层排查第二批（补全/AI/快捷键/SAF）

### 补全弹层贴光标

旧实现把候选弹层钉在编辑区底部：光标在屏幕上半部时，用户要横跨半屏去点候选项。
现在按光标在编辑区里的**像素坐标**定位（`Layout.getCharLayoutOffset`），弹层出现在光标
那一行下方；下方放不下就自动翻到光标上方。宽度上限 340dp，右侧不会溢出。

### 外接键盘快捷键

sora 的 `EditorKeyEvent` 接了一层 Ctrl 组合键，命中就吃掉事件（不会让 sora 再处理一遍，
避免 Ctrl+Z 撤销两回）：

| 键 | 动作 |
|---|---|
| Ctrl+S | 保存（含外部修改冲突检测） |
| Ctrl+Z / Ctrl+Shift+Z / Ctrl+Y | 撤销 / 重做 |
| Ctrl+F | 查找 |
| Ctrl+H | 替换（顺带展开替换行） |
| Ctrl+G | 跳转到行 |
| Ctrl+A | 全选 |
| Ctrl+D | 复制当前行 |
| Ctrl+/ | 注释/取消注释 |
| Ctrl+Space | 触发补全 |

### AI：改完配置即时生效

旧代码用 `remember` 缓存了一个「AI 是否配置好」，改完端点/Key 必须退出页面重进。现在每次
请求前读一次配置；没配置时直接给一句「到设置 → AI 填端点/Key/模型」，而不是发一个必然
失败的请求。

### 其它

- 大文件（>200k 字符）跳过「光标所在括号块」的全篇扫描（原来光标每动一次就扫一遍）
- SAF（系统文件选择器）打开的文件也开新标签，并按显示名识别语言（旧实现只覆盖当前内容，
  标签名和语言都不更新）
- 文档标识符补全集合随 `code` 缓存（上一版的改动，这版一起发）

## 塔菲逆核 v1.7.1 —— 编辑器业务层排查：多标签/快照/补全/终端

### 多标签：未保存标记不再丢

旧模型每个标签只有 `code`，切换标签时把 `savedCode` 一律设成 `code` —— 于是
「A 改了两行 → 切到 B → 切回 A」，A 的未保存标记就没了，看起来像已保存（实际没落盘）。

现在 `EditorTab` 带自己的 `savedCode` 基线：切走再切回，脏标记、页签圆点都还在；
页签圆点也改成**每个标签各自**的 dirty（原来只看选中标签）。

顺带修掉四个同源问题：

- **草稿身份唯一**：草稿的 checkpoint / 自动会话键原来是 `"untitled/" + currentFile`，
  而 `currentFile` 为 null —— 所有草稿共用一个键，快照互相污染。现在用标签 uid。
- **「新建」不再覆盖当前标签**：旧实现把当前标签直接替换成空草稿，等于把没保存的内容扔掉。
- **打开文件开新标签**：工作区里点文件，已打开就切过去、没打开就开新标签（旧实现一律覆盖当前标签）。
- **关闭标签的备份不再互相误删**：备份名改成 `消毒名-uid前8位.时间戳.bak`，清理只按自己的前缀；
  旧实现用 `startsWith(标签名)`，两个「草稿」的备份会互相覆盖、还会顺带删掉别的标签的备份。

### 备份快照：恢复后 dirty 是准的

`autosave.json` 多存一个 `savedCode`，恢复会话时逐个标签还原；`SessionEntry.dirty` 直接用
标签自己的基线（旧实现「非 active 标签一律算脏」）。

### 补全：不再每键扫全文

文档标识符集合改成随 `code` 缓存 —— 旧实现每次按键都对全文跑一遍正则（大文件里这是纯浪费）。

### 终端：临时文件不再堆积

「运行 Python」每次生成 `_run_<ts>.py`，旧实现只写不删，长期占私有目录；现在保留最近 4 份。
文本 / XML / Markdown 的运行信息也改用精确文本（节流快照会少算最后几次按键）。

### 单测

新增 `EditorTabModelTest`：dirty 归属、草稿身份唯一、关闭后的选中下标、备份文件名消毒 ——
这几个点是上面两个老 bug 的根因，以后改动必须过这组断言。

## 塔菲逆核 v1.7.0 —— 编辑器内核换成 sora-editor（Xed-Editor 同款）

### 为什么换

Xed-Editor 的编辑器本体就是 `io.github.rosemoe:editor`（sora-editor），它的 Compose 代码只是外壳。
塔菲 v1.6.0 曾把内核换成 WebView + CodeMirror 6，代价是「手感是网页的」：选区、放大镜、
双击选词、长按菜单、滚动惯性都不是原生 TextView 那一套。

这一版把内核换回 **sora-editor 0.24.6**，外壳仍是上一版对齐好的 Xed 骨架（TopAppBar +
PrimaryScrollableTabRow + Xed 版式搜索面板 + 32dp ExtraKeys + 全幅代码区）。

### 怎么接的

- 恢复 `SoraEditorView.kt` / `EditorAnalyzer.java` / `core/EditorLexer.kt`（词法高亮、折叠块、
  行级差异底色都在这里）；
- 新增 `SoraEditorAdapter`：对外提供与 CM6 句柄**完全相同的 API**（全文读写、选区、撤销/重做、
  诊断、差异标记、块跳转、就绪状态），编辑器的业务逻辑（多标签、快照、备份、补全、AI、终端）
  一行没改；
- 行号槽的折叠三角、当前行高亮、括号匹配、括号自动补全、回车自动缩进（按未闭合括号深度 +
  Python 冒号）全部由 sora 负责。

### 能力边界（说清楚，免得以为是 bug）

sora 0.24 没有「隐藏行」的折叠内核：`foldAll` / `unfoldAll` / 「折叠当前块」是空操作
（行号槽的三角仍会画，但点了不会收起来）。替代方案是保留的「上一块 / 下一块」跳转 —— 用
词法分析出的块起始行跳，长文件里按方法/对象跳比滚屏快。

### 同时包含 v1.6.9 的调用图修复

热点模式改为按调用关系的热度选点（一定有连线）；完整模式 fit 允许全图（下限 0.05）+ 全景
点模式，不再「卡住 / 一坨乱线」。

## 塔菲逆核 v1.6.9 —— 热点模式有连线、完整模式能看全、编辑器去掉状态栏

### 调用图 · 热点模式：终于有连线了

旧实现取「度数 Top-N 的函数」当热点 —— 这些热点（printf / memcpy 这类）之间往往互不调用，
子图里一条边都没有，画出来就是一片孤立方块。

现在改成按**调用关系**的热度选点：把 6908 条边按「两端度数之和」排序，取最热的那些边的
两端作为热点节点，最多 120 个 —— 构成的是真实的调用网络，一定有连线。

### 调用图 · 完整模式：能看全 + 不再一坨乱线

两个根因一起修：

1. `applyFit` 的缩放下限原本卡在 0.22，导致 400 个节点 fit 下来只显示中间一小块、还偏在
   右下角 —— 用户看到的就是「视图卡住、控制不了」。现在下限放到 0.05，**点开完整模式就是
   整张图**。
2. 全景视角下节点改为**圆点模式**：半径按屏幕像素固定（2.6dp），按角色色合并成几条 Path
   一次画完；连线宽度同样不随缩放变细。这样缩小后是「一张点线网络图」，而不是一堆 1px
   矩形混着线看起来像乱码。

### 编辑器：去掉底部状态栏（Xed 没有这条）

上一版还留着一条 22dp 的自造状态条（行列 / 行数 / 语言 / 未保存）——Xed-Editor 里没有这个
东西。现在整条删掉，信息收进顶栏 ⋯ 菜单：第一行是只读的 `Ln 12:34 · 320 行`，第二行是
「语言 · Kotlin」入口（点开切语言）。未保存状态仍由页签上的圆点表示。

## 塔菲逆核 v1.6.8 —— 编辑器按 Xed-Editor 骨架重排

### 编辑器：整体版式换成 Xed-Editor 骨架

这次不是「调按钮颜色」，而是照 Xed-Editor 的真实骨架重排（对照其
`MainContent.kt` / `tabs/editor/EditorTab.kt` / `search/EditorSearch.kt` 逐项实现）：

- **顶栏 = M3 TopAppBar**：左侧 ☰ 打开文件面板，右侧命令动作（48dp IconButton，
  图标或文字，开关态用主色），放不下的收进 MoreVert 溢出菜单。原来自绘的整排彩色
  pill 全部删掉 —— 那是「壳像个调试面板」的根源。
- **页签 = PrimaryScrollableTabRow**：`edgePadding = 0`、去掉自带分隔线，选中项主色 +
  中等字重 + 未保存圆点，选中页签内直接带 ×；下方一条 HorizontalDivider。
- **搜索面板 = EditorSearchPanel 版式**：展开箭头 + 输入框（MoreVert 里放区分大小写 /
  正则）+ ✕，底部一行 [上一个][下一个][替换][全部替换] + 右侧 n/m 计数，打开时自动聚焦。
- **代码区全幅**：去掉圆角卡片、外描边与 6dp 内边距，代码铺满整块（Xed 就是这样）。
- **ExtraKeys = 32×32dp / 8dp 圆角 / surfaceContainerHigh**：8dp 间距、外层 8dp 内边距，
  拆成「命令键 / 符号键」两行。
- 行列与语言切换收进一条 22dp 的极细状态行（Xed 靠 sora 自带提示，塔菲保留一条信息条）。

### 汇编：机器码列变成可切换的列开关

`地址 + 指令` 两列默认布局不变，计数行新增「机器码」开关：打开后在地址后插入 78dp 的
等宽机器码列，关闭则完全让位给指令列（默认关，patch 时才需要）。

### 伪C：纯引擎日志不再占位

`Removing unreachable block` / `Possible PIC construction` / `No calling convention`
这类分析过程日志属于引擎实现细节，除已折叠外，**当面板里只剩这类日志时整块不渲染**
（原来还会留一行「N 条引擎日志已折叠」占位置，让人以为伪C 出了问题）。

## 塔菲逆核 v1.6.7 —— 汇编不再截断、伪C 警告降噪、调用图可用、编辑器换芯

### 汇编：两列自适应，指令完整可见

旧实现是 `addr 100dp` + `bytes 140dp` + `asm 自适应` 三列塞进横向滚动：在 360dp 屏上
地址和机器码占掉 240dp，指令列只剩 100dp，`stp fp, lr, [sp, #-0x40]!` 这类指令全部被
省略号截断，必须往右滑才看得全。

现在改成两列：地址 96dp + 指令**占满剩余宽度并自动换行**（最多 2 行）。
机器码列移除 —— 那是 patch 时才偶尔需要的，不该挤占指令。

### 伪C：警告从「半屏红框」变成一行提示

rz-ghidra 会把分析过程日志也吐成 `// WARNING:`（跳过不可达块、PIC 构造改写、
没有设置调用约定…），旧面板把它们连同边界提示一起铺成 28 条红色条目，占掉正文一半。

现在：引擎过程日志折叠（只显示条数），面板默认只有一行
`⚠ 反编译提示 N 条 · M 条引擎日志已折叠`，点开才看细节；配色从 errorContainer
换成中性 surfaceContainerHigh —— 绝大多数情况下这不是错误，全屏红只会让人以为伪C 坏了。

### 调用图：完整模式不再被压成一条线

三个原因一起修：

1. **布局**：节点上千时分层布局（ELK/自研）会把图拉成一条极长的链，fit 之后 scale
   掉到 0.0x。超过 220 个节点自动改用紧凑网格布局（行列均衡）。
2. **线宽**：线宽的缩放系数下限原来是 0.5，缩放小的图视觉线宽只有 ~0.7dp，在深色底上
   几乎看不见。改成不允许缩小（下限 1.0），线宽恒 ≥ 1.2dp。
3. **箭头**：原来大图（>260 块进 simpleView）永不画箭头，看不出调用方向。现在改成
   「手势进行中不画、静止时画」（边数 ≤ 1200）。

另外完整模式上限 800 → 400（800 个块在竖屏上必然糊成一片），fit 的缩放下限从 0.02
提到 0.22 —— 宁可只显示一部分、靠拖动浏览，也不要一屏看不懂的小点。

### 编辑器：换芯到 M3

- 命令条按钮：28dp 小灰方块 → 32dp 的全圆角 pill，选中态 primaryContainer + 无衬线中等字重
- 键帽：40×32 → 38×34、9dp 圆角、surfaceContainerHighest
- 标签条：实心灰块 → M3 两态（选中 primaryContainer / 未选 subtle），34dp 高、10dp 圆角

编辑区本身（CM6 + 行号 + 圆角描边卡片）保持不动。

## 塔菲逆核 v1.6.6 —— arm64 快速包换到共享 Rizin SDK 架构，与多 ABI 包用同一套原生库

### 这次改的是「仓库里的预编译 so」，不是 Kotlin / C++ 代码

v1.6.5 的 native 优化（专用入口并入共享 RzCore、外加 `rzCommandBatch`）只对多 ABI 发行包生效：
arm64 快速包用的是仓库 `jniLibs` 里的预编译 `librz_native.so`，CI 不编 native。

回填时才暴露问题：仓库里那份是**很久以前「静态链接 rizin」** 的 60.7 MB 单文件，
而 CI 现在产出的是**共享 Rizin SDK** 架构（4 MB 的 `librz_native.so` + 一整套 `librz_*.so`）。
只替换其中任何一个文件，快速包都会在 `dlopen` 阶段直接失败（缺 `librz_core.so`）。

这次把整套换掉：

```
librz_native.so 4.0MB · librz_arch.so 45MB · librz_core.so 2.7MB · librz_bin.so 2.2MB
libcore_ghidra.so 9.7MB · libexbin_decomp.so 1.9MB · librz_util/type/io/hash/debug/…
libc++_shared.so 1.4MB（NDK 30 版，与新的 librz 匹配）
```

依赖闭合已校验：`librz_native.so` 需要 9 个 `librz_*.so`、`libcore_ghidra.so` 需要 27 个，
全部在 `jniLibs` 里（读 ELF 的 `DT_NEEDED` 逐条对过）。

### 顺带修了 CI 的回填能力

`build-multiabi.yml` 新增 `backfill_arm64` 开关：手动 dispatch 时勾上，就把本次编出的原生库
自动 strip 后提交回 `jniLibs`。两个坑都写进了注释：①未 strip 的 `librz_native.so` 有 237 MB，
超过 GitHub 100 MB 单文件限制（第一次就是这么被 `pre-receive hook` 拒掉的）；
②只能 `git add` 明确清单，不能加整个目录——同目录还有 `libfrida_server.so`(51MB) 和
4 个 `libblutter_*.so`(各 41MB)。

### 影响

- **arm64 快速包**现在跑共享 SDK 架构，与 4 个多 ABI 发行包同一套原生库 ——
  v1.6.5 的 native 收益（CFG/函数列表/交叉引用不再各自从头全量分析）在快速包上也生效了。
- **多 ABI 发行包本身功能与 v1.6.5 一致**，本次没有 Kotlin / C++ 代码改动。
- 仓库体积增长约 56 MB（60.7 MB 的单文件被 4 MB + 一整套 `librz_*.so` 替换）。

### 建议实测

换架构后建议装一次快速包确认：打开 SO → 函数列表能出 → CFG 能画 → 伪 C 能出。
任何一步出现 `RIZIN_UNAVAILABLE` 说明 `dlopen` 链没走通，`git revert e19128772` 可退回旧架构。

## 塔菲逆核 v1.6.5 —— native 层：专用入口全部并入共享 RzCore；CFG 画布把每帧的上万次 draw call 压到十几次

### native：同一份 SO 不再被分析五六遍

上版本给 `rzFunctions` / `rzCfg` / `rzXrefs` 加了 Kotlin 侧结果缓存，但**第一次**仍要从头分析。
这次把根因修掉了：这几个专用 JNI 入口以前各自 `rz_core_new` → load → `rz_core_analysis_all`，
而 `rzCommand` 早就在用共享 RzCore。现在统一走同一个共享 core（新增 `leaseReadOnly` 租借器）：

| 入口 | 之前 | 现在 |
|---|---|---|
| `rzFunctions` | 每次 3~10 秒 | 首次建 core，之后毫秒 |
| `rzCfg` | 每次 3~10 秒 | 同上 |
| `rzXrefs` | 每次 3~10 秒（内含一次 `functions()` 全量） | 同上 |
| `rzSearchBytes` / `rzScanCrypto` | 每次 load | 复用已分析的 core |
| `rzAnalyze` | 分析完立刻 `rz_core_free`（白跑） | 分析结果留在共享槽位，后续查询直接命中 |

两个刻意**不**改的：

- `rzDecompile`：它**刻意不做全量分析**（注释写明 recursive recovery 会把相邻函数合并成一个
  `RzAnalysisFunction`，Ghidra 于是把两个函数反编译成一份）。塞进已全量分析的共享 core 会让伪 C
  退化，保持独立 core。
- `rzEsilStep`：ESIL 的 `aeim` 每次建内存映射、寄存器状态逐步累积，必须用干净 core。

另外 `rzXrefs` 里的 `seedAarch64BranchXrefs` 会扫遍每个可执行段（每段最多 8 MB），
而 UI 会反复查同一地址 —— 现在共享 core 里按地址去重，只实际扫一次。

### 新增 `rzCommandBatch`：预热与查询必须原子

`aaa` + `avj`、`aac` + `agC` 这类「先分析再查询」的组合，拆成两次调用时，中间只要别的线程
把共享 core 丢了（编辑落盘 / 内存回收 / 指纹变化），预热就白跑、查询静默变空 ——
表现成「点了分析，结果还是空的」。拼成一条 `;` 命令串又分不清哪段失败。

`rzCommandBatch` 一次进入 native，在同一份 core 上串行执行 N 条命令，按段返回
`{"results":[{"command","text"}]}`；任一条属于写/文件/调试类命令时整批拒绝。

### UI：CFG 画布的每帧 draw call 从「上万」降到「十几」

拖动时手机发烫的根因不是布局，是**每帧的 draw call 数量**：

- **背景网格**：原来每个点一次 `drawCircle`，1080p 屏 16px 间距下约 1 万次调用/帧。
  改成一次 `drawPoints` 提交整个点阵，间距下限 16px → 20px。
- **小地图**：原来每帧对每个块 `drawRect` 一次（千块级图 = 在主画布之外再画一遍全部节点）。
  节点几何只跟「布局 + 小地图尺寸」有关（缩放/平移只影响视口框），现在缓存成两条 `Path`，
  每帧两次 `drawPath`。
- **主画布节点**：大图 / 手势中 / 缩放过小时不画文字，矩形按角色色合并成 6~7 条 `Path`
  （fill 一次 + stroke 一次），取代每帧 2~3 千次 `drawRoundRect`。节点不重叠，视觉等价。

### 说明

`arm64-v8a` 快速包用的是仓库里预编译的 `librz_native.so`（CI 不编 native），
所以这些 native 改动只在多 ABI 发行包里生效；快速包调用新符号时走 `runCatching` 降级，不会崩。
多 ABI APK 的四个包全部来自源码编译，改动完整生效。

## 塔菲逆核 v1.6.4 —— 重型 rizin 查询开始复用结果，CFG 入口兜底不再重复分析

### 问题在哪

`rzCommand` 有共享 RzCore（同一份 SO 只 load + 分析一次），但另外三个**专用入口**没走这条路：

| 入口 | native 实现 | 单次代价 |
|---|---|---|
| `rzFunctions` | `rz_core_new` + load + `rz_core_analysis_all` | 3~10 秒 |
| `rzCfg` | 同上 | 3~10 秒 |
| `rzXrefs` | 同上 | 3~10 秒 |

而分析页的真实操作会反复打这几个入口。最刺眼的是 CFG 的「入口兜底」：先 `rzFunctions` 取函数列表，
再拿 ELF 入口点跑一次 `rzCfg` 去验证它能不能出图 —— 一次兜底等于**两遍全量分析**。
更隐蔽的一处：`rzXrefs` 内部会调 `rizinImportStubHints`，而它自己又跑一遍
`NativeClient.functions()` 全量分析 —— 所以一次交叉引用查询实际是两遍分析。

### 改法

新增 `engine/RzQueryCache.kt`：按「全量内容指纹 + 参数」缓存这三类查询的 native JSON 结果。

- **全量指纹**：CRC32（JDK 内部实现，10 MB 约 3~5 ms）+ 长度。不用首尾采样 —— 编辑内核是
  等长原位写入，节区表/符号表都不搬，采样对中间补丁无感，会出现「补丁打了，CFG 还是旧的」。
- **按字符预算淘汰**（6M 字符 / 单条 1.5M 上限），不按条数：CFG JSON 单条可能就是几百 KB，
  按条数限制挡不住内存。
- **失效**：字节变化 → 指纹变、自动换 key；`aa/af/aac` 这类改变分析结果的命令 → 整表清空；
  关闭工作区 / 重新分析 / 编辑落盘 → 清空。

顺带把 `rizinFunctions` / `rizinImportStubHints` 的 `functions()` 调用统一收进同一个缓存 key，
所以 `rzXrefs` 现在是「1 次 xrefs 分析 + 0 次 functions 分析」。

CFG 入口兜底的顺序也换了：**函数列表第一个提前**（rizin 已识别的函数必然能出图），
只有函数列表为空时才去试 ELF 入口点。常见情况下兜底从两遍分析降到一遍。

### 单测

`RzQueryCacheTest`：put/get、清空、单条超限不入缓存、预算淘汰最旧、同 key 覆盖不重复计账、
指纹对「中间改一个字节」和「长度变化」都必须敏感。

## 塔菲逆核 v1.6.3 —— 引擎层：编辑会话的 ELF 解析不再每次都重来

### 主要收益：ELF 解析按内容缓存

`elfFor(workspaceId, editSessionId)` 原来对**编辑会话**是这样的：

```kotlin
else lief.parse(dataFor(workspaceId, editSessionId))
```

也就是**每次调用都重新解析一遍 ELF**。一个 10 MB 的 SO 用 LIEF 解析要几十到几百毫秒，
而一次工具调用里常连着读好几次（audit / report 一次能读到 3~5 次）。

现在按「长度 + 内容 hash」缓存：同一份内容只解析一次，编辑后内容变了自动重算。
没用 revision 做 key 是刻意的 —— 编辑入口很多（原地写入、undo/redo、append 截断、
回滚、build 回填），只要有一个入口漏了 `revision++`，用 revision 就会拿到过期的解析结果，
那类 bug 表现为「改完再看还是旧数据」，极难定位。内容 hash 是 O(n)（10 MB 约 5~10 ms），
仍比重新解析快一个数量级。

配套：
- 关闭工作区、以及超限淘汰工作区时清掉对应缓存（否则解析结果会跟整份 SO 副本一起驻留）；
- 三个编辑入口（`editHex` / `editAsm` / `editSymbol`）里原来的 `lief.parse(session.data)`
  也改走同一个缓存 —— 先 analyze 再 edit 的常见顺序能省掉一次完整解析。

### 其他

- MCP 服务端复用一份 `SettingsStore`（构造时要跑两次 prefs 迁移检查，服务端是长生命周期对象）。

### 关于太墟模块

`runtime/`、`harness/`、`feature/` 那 634 个文件扫了一遍（无上限读 27 处、`while(true)` 57 处、
`runBlocking` 16 处），逐条看下来都是「解析循环 / 阻塞式桥接 / 上游既有约定」，
没有既能明确修好、又不会破坏上游行为的点，所以这一版**没有动 vendored 代码**。
硬改只会让后续跟进上游变难。

## 塔菲逆核 v1.6.2 —— MCP 层：降延迟、减负载、可观测

这一版全部围绕「MCP 调用为什么慢、怎么少传点东西」。

### 延迟：路径校验不再每次都解析文件系统

工具参数里的每个路径键都会过 `WorkspacePolicy.validatePath`，而它原来**每次都**重算一遍允许根目录：
一次 `Class.forName` 反射 + 8 次 `File.canonicalPath`（要解析 `/data/data/<pkg>` →
`/data/user/0/<pkg>` 这类符号链接，部分设备单次几毫秒）+ 1 次 `EngineProvider.resolveWorkDirPath`。
一个带 2~3 个路径参数的工具，光这块就是几十毫秒。

现在：根目录列表 1 秒 TTL、单条 `canonicalPath` 10 秒 TTL。工具调用通常是突发的一串，
命中后这部分开销接近 0；改设置最多 1 秒后生效。

### 可观测：新工具 `taffy_perf`

按工具记录 **真正执行** 的时间（不含排队、限流、超时等待）：调用次数、总耗时、均值、峰值、
最近一次、错误数。三种 action：`snapshot`（默认，按总耗时降序）/ `slowest`（前 10）/
`reset`。

判读方法写进工具说明里了：totalMs 高的是真瓶颈；如果所有 avgMs 都很小但体感慢，
瓶颈在排队（HeavyGate / 线程池）或传输，不在工具本身；maxMs 远高于 avgMs 说明有长尾。

`/health` 也直接给出最慢的 3 个工具 —— 排障第一站不用再调一次工具。

### 减负：`tools/list` 再瘦一圈

- **lean 模式下描述只保留首句**（≤160 字符）。160+ 工具 × 几百字符，每次握手都要传一遍；
  完整描述仍可用 `taffy_meta_info(action=describe)` 取。
- 会走 HeavyGate 排队的工具现在带 `x-taffy-heavy: true`，客户端可以据此串行化，
  比并发打进来再收 `SERVER_BUSY` 更省事（也少一次重试）。
- 上一版加的整份 `tools/list` 缓存继续生效。

### 编辑器：行变换不再整篇重排

- `transformLines`（缩进/反缩进/注释/大小写都走它）：原来 `split('
')` 全篇再
  `joinToString`，2 MB 文件做一次「缩进 3 行」要分配几十万个 String（两份）。
  现在只替换目标行、其余原样拷贝。
- `trimTrailing`（清理行尾空白）同样改单遍扫描。

两处都用 1500 组随机样本（含空行、越界行号、空文本、非空返回值）与旧实现逐一对拍，
输出与光标位置完全一致；单测补了 2 组用例（共 25 个）。

## 塔菲逆核 v1.6.1 —— 全仓排查第一批：算法与热路径

这一版没加新功能，全部是「同一个功能更快、更不容易崩」。按模块列：

### 编辑器（纯文本算法）

- `lineOf`：原来 `substring(0, offset).count{...}` —— 2 MB 文本、光标靠后时**一次调用分配 2 MB 前缀**，
  而 `selectionLineRange` 还会连调两次。改成逐字符扫描，同样 O(offset) 但零分配。
- `selectionLineRange`：从「两次全扫」改成**一次扫描同时得到两个行号**。
- 查找（不区分大小写）：原来 `findAll(text.lowercase(), query.lowercase())` ——
  每次查找分配整篇小写副本，而且 `lowercase()` 在某些字符上会改变长度（İ → i̇），
  返回的偏移与原文对不上，跳转/替换会落错位置。改成逐字符比较的 `findAllIgnoreCase`，
  零分配且偏移始终基于原文。
- 大纲 `outlineOf`：`forEachIndexed { if (size >= 600) return@forEachIndexed }` 是
  **continue 不是 break** —— 600 项上限从来没生效过，2 MB 文件每次快照照样跑完十万行。
  改成 `for + break`；正则按语言只编译一次（原来每 250 ms 重新编译 3~8 条）。
- 行级差异标记：先挡体积（>1.5 MB 直接不标）再 split —— 原来是「先 split 出两份全量行数组，
  再判断行数上限」，大文件等于白分配几十万个 String；基线备份读盘按 (文件名, mtime, size) 缓存。

### MCP 服务端

- `tools/list`：原来每次请求都为 160+ 工具重建整套 schema JSONObject。
  改为按配置（含桥接工具清单）缓存整份数组，配置不变直接命中。

### 逆向引擎

- `OllvmDeFlat`：去平坦化逐条指令解析时现场 `new` 十来个 `Regex`（构造 = 编译 Pattern）。
  12 条全部预编译到 object 初始化，热路径只剩匹配。
- `SoDeepTools`：生成 C++ 头文件时每个类名/方法名都 `replace(Regex(...))`，提到常量。
- `StringCensus`：`URL_RE.matches(value)` 对一个串调了两次，缓存一次结果。

### 日志页

- 崩溃关键字表从「每行日志 new 一次 listOf」提到文件级常量。
- 缓冲区裁剪的丢弃计数改成批量写回（128 行一次）：`dropped` 是 Compose state，
  原来逐行 `++` 等于逐行触发一次重组，日志刷屏时很贵。

### 有界 IO / 正确性

- `BackupCrypto` v1 旧备份解密：`source.readBytes()` → 32 MB 上限（畸形备份不再能打穿内存）。
- `PermissionManager` Dhizuku 通道：root 命令的 stdout/stderr 原来 `readText()` 无上限
  （`logcat` / `cat` 大文件能直接 OOM），改 8 MB 有界读。
- `IappDecryptTool`：APK 内的 `lib.so` / `libygsiyu.so` 条目 64 MB 上限
  （`libil2cpp.so` 这类上百 MB 的包不再一次性全读进内存）。
- `BoreClient`：吞掉 `InterruptedException` 后没恢复中断标志，上层 cancel/close 会失效，
  现在补 `Thread.currentThread().interrupt()`。

### 测试

`EditorTextOpsTest` 新增 3 组用例（边界行号、大小写不敏感偏移、大偏移不抛），
`EditorDiffMarksTest` 新增体积闸门用例。另用 3000 组随机样本把
「新的一次扫描实现」与「旧的两次 lineOf」逐一对拍，结果一致。

## 塔菲逆核 v1.6.0 —— 编辑器换核：WebView + CodeMirror 6

上一版我把「代码折叠」标成做不到，是因为 sora-editor 0.24.x 根本没有折叠内核
（`FoldingRegion` 零调用方、布局层以「逻辑行号 == 视觉行号」为前提，没有隐藏行）。
你选了换 CodeMirror 6，所以这一版不是打补丁 —— **整个渲染层换掉了，sora 依赖已删除**。

### 现在真正有了

- **代码折叠**：侧栏折叠槽 + 上一块/下一块 + **折叠全部 / 展开全部 / 折叠或展开当前块**。
  规则：smali 按 `.method` / `.annotation` / `.array-data` / switch 表配对；汇编按标签分段；
  Java/C/JSON/XML/Markdown/Python 用语法树；纯文本按缩进兜底（空行不截断块）。
- **一套撤销栈**：CM 的 `history` 扩展。键盘撤销、工具条按钮、缩进/注释/格式化/AI 插入
  共用同一份历史，深度 200 步；相邻快速输入由库按时间窗合并成一步。
- **搜索替换面板**：内置面板，区分大小写 / 正则 / 全部替换都在面板里，
  不再由 Kotlin 侧全文扫描。
- **多光标、矩形选择、括号匹配、自动闭合**：库自带且都有实际使用者。
- 语法着色按语言走 Lezer / StreamLanguage：smali 的寄存器（p0/v12）与指令、汇编的
  寄存器（x0/w29/sp）与伪指令（.text/.globl）都能正确分色，注释符号也按语言区分
  （smali `#`、汇编 `;` `//` `@`）。

### 性能：打字不再触发整页重组

这是本次改动里最实质的一条。原来的路径是「每次按键 → 回传全文 → Compose 状态更新 →
整页重组 + 大纲/差异/诊断全量重算」，2 MB 文件里每键几十万次字符比较。

现在：

- JS 每次变更只回传**最小 diff**（from/to/insert），Kotlin 侧同步进影子副本，**不经 Compose state**；
- 文本派生计算（大纲、差异标记、诊断）走 **250 ms 节流快照**；
- 保存 / 切标签 / AI / 执行 / 格式化读**精确副本**，不会丢最后 250 ms 的输入；
- 程序化编辑只发最小差异，不再把 1 MB 文本抛上去改完再抛回来；
- 三档性能分级：普通全开 / >1.2 MB 关补全 / >3 MB 关语法解析与高亮行、隐藏行号槽；
- 渲染按视口虚拟化，滚动只画可见行。

### 移除

- `SoraEditorView.kt`（含 `SoraEditorHandle`）与 Gradle 依赖 `io.github.rosemoe:*`
- `EditorAnalyzer.java` / `EditorLexer.kt` 及其单测 —— 词法与折叠现在由 CM6 承担，
  留着就是两套实现互相漂移
- 自绘的 `marks` 颜色映射、`editorContentWidth` 之类的 sora 专用适配

### 顺手修

- WebView 加载 assets 的几百毫秒里盖一层同色底，不再闪白
- JS 侧异常与启动自检结果回传到控制台（以前 JS 报错只在 logcat 里，界面上是「点了没反应」）
- WebView 渲染进程崩溃不再连带应用退出（`onRenderProcessGone` 里重建）
- 关行号后折叠入口仍在：折叠槽由 CM 的行号槽承载，`setGutter` 关闭行号时一并隐藏，
  折叠操作用命令（折叠全部/展开全部/当前块）保证可达

> 说明：JS 打包产物 `assets/editor/cm.js`（约 820 KB，minified）随仓库提交，
> 源码、构建脚本与单测在 `tools/cm6/`，`npm run build` 可复现。

## 塔菲逆核 v1.5.91 —— 保存可靠性三个真 bug / 块导航 / 折叠的真实限制

### 1. 三个会影响数据安全的 bug

- **保存失败却显示「已保存」**：`writeCurrentFile` 无论写成功与否都把 `savedCode` 设成新内容 ——
  写失败时状态栏显示已保存、退出也不提示，用户以为文件写进去了，关掉就真丢了。
  现在只有原子写成功才更新 `savedCode`，失败会明确报错且保留未保存标记。
- **私有目录草稿保存不是原子的**：保存到 `editor_files/` 的分支还在用 `writeText`（先截断再写），
  同文件里另外两处已经是 `AtomicWrite`。草稿也是用户的内容，一并改成原子写。
- **流读取把「读异常」当成「读完了」**：`StreamLimits.readBytes` 用 `runCatching { read() }.getOrDefault(-1)`，
  云盘 / 网络 `content://` 中途断开时会返回**半截文本**，而编辑器拿它当文件内容 —— 保存一次就把原文件覆盖成残缺版本。
  现在异常直接返回 null，调用方会提示「读取失败」。

顺带：`AtomicWrite` 在 rename 之前补了 `fd.sync()`。rename 的原子性只保证目录项，
数据还在页缓存里时掉电，目标文件可能变成 0 字节。

### 2. 块导航（长文件按方法/对象跳）

⋮ 菜单 → 导航 → **上一块 / 下一块**：按当前语言分析出的折叠块首行跳转（smali 按 `.method`、
括号语言按 `{}`、Python 按缩进块）。几千行的 smali 里比滚屏快得多。

### 3. 代码折叠：说清楚真实限制

上一版把折叠块（`CodeBlock`）交给了库，但**sora 0.24.x 内核并没有折叠实现**：
- `CodeBlock` 只被渲染层用来画「块侧边连接线」和滚动时吸顶外层块首行；
- `FoldingRegion`（带 `setCollapsed`）在 0.24.6 与 0.24.7 里都是**没有任何调用方的预留 API**；
- 布局层（`LineBreakLayout` / `WordWrapLayout`）以「逻辑行号 == 视觉行号」为前提，
  没有隐藏行的概念，所以不给库动手术就折不了。

要做真折叠只有两条路：① fork 库改布局层（隐藏行会让所有「行号 ↔ y 坐标」换算失效，
滚动/选中/光标定位全部要重写，且以后无法跟随库升级）；② 换成 WebView + CodeMirror 6
（折叠是现成的，但编辑器等于整个重做，大文件性能也下降）。两条都不是能顺手做的事，
所以这一版先用「块导航 + 侧边块连接线 + 吸顶首行」顶上，把选择留给你。

### 4. 顺手修的小问题

- 差异行 diff 改成**内容比较**：原来用引用比较，而调用方每次重算都会产出新 map，
  等于每 400ms 触发一次全量词法分析；
- 三色差异标记的 map 用 `remember` 固定引用，不再每帧重建；
- ⋮ 菜单每组显示 8 条（原来 6 条，新加的命令会被截掉看不到）；
- 保存 / 打开文件 / 恢复上次会话之后都会刷新撤销按钮的可用状态。

## 塔菲逆核 v1.5.90 —— 代码折叠 / 撤销栈合并

上一版把「代码折叠」和「两套撤销栈」列成了遗留项，这一版都做掉了。

### 1. 代码折叠

折叠三角由编辑器库画，前提是语言分析器交出块区间。新增三类规则（全部 0 基行号，与库内部同空间）：

- **括号类**（C / Java / Kotlin / JSON / Smali）：`{` 与 `}` 配对；**字符串与注释里的括号不参与**
  —— `const char *s = "}";` 不会再把函数体提前关掉；
- **Smali**：`.method` 与 `.end method` 配对（smali 文件通常几千行，按方法折叠最实用）；
- **Python**：按缩进折叠，只认「去注释后以 `:` 结尾」的行开启块，真正成立要看下一行缩进是否变大
  —— 所以 `if x: return 1` 这种单行块不会多出一个点不动的三角。

单行块一律不产出（折一行没有意义），块总数上限 5000，未闭合的块折到文件末尾。
7 项单测覆盖嵌套、单行、行尾注释、字符串里的 `}`、多余的 `}`。

### 2. 撤销栈合并成一套

原来有两套历史：工具条按「整篇文本快照」维护 400 条，sora 自己有细粒度栈。问题有三个：
①同一次编辑在两个地方各留一笔，键盘撤销和按钮撤销会「穿越」；②整篇快照很贵 —— 1 MB 的
文件 400 条就是 400 MB，中端机直接 OOM；③程序化编辑（缩进/注释/格式化/AI 插入）走 `setText`，
会把库的栈清空，等于「格式化完就撤销不回去」。

现在只有一份历史：**sora 的 UndoManager**（它监听 Content 的 insert/delete，按 delta 记录）。

- 工具条撤销/重做、键盘 Ctrl+Z、长按撤销共用同一个栈；
- 所有程序化编辑改成 `Content.replace(start, end, text)` 差量替换 —— 撤销栈里记的是「这次操作」
  本身，一次格式化和手敲一步等价；
- 只有打开/切换/新建文件才整篇替换（库会重建 Content，历史清空，不会退到上一个文件）。
- 顺带：相邻快速输入由库按 merge time limit 合并成一步，不再需要自己写 600ms 节流。

### 3. 这一版的取舍

- 折叠三角画在行号槽右侧，所以关掉行号时看不到折叠入口（库的绘制位置就在那里，
  不改库就得自绘一个行号列，代价不值）。
- 没有「展开/折叠全部」按钮：库没暴露这个 API，只能靠点三角。硬做要遍历 `Styles` 的折叠状态，
  和库内部状态打架的风险太大。

## 塔菲逆核 v1.5.89 —— 编辑器语法着色补齐 / 差异标记回到画面上 / 汇编语言

上一版把渲染层换成 sora-editor 之后有三处能力空着：Python/Shell/Markdown 没有高亮、
行级改动标记只剩状态栏一个数字、大文件一超过 200 KB 就被切成只读列表。这一版全部补回，
并且把「换库」时留下的自绘死代码清掉（编辑器页净减 124 行）。

### 1. 自写词法着色器（带单测）

`EmptyLanguage` 的 Java 词法分析器会把 `.method`、`p0`、`#0x10` 全当普通文本 ——
塔菲的文件本来就以 smali / 汇编 / 配置 / 脚本为主。新增两层：

- `core/EditorLexer.kt`（纯 Kotlin，无 Android 依赖）：单遍状态机，按行切出
  KEYWORD / COMMENT / STRING / NUMBER / FUNC / TYPE / CONST / TAG / ATTR / DIRECTIVE / CODE，
  覆盖 Python（含三引号跨行）、Shell（`$#` 不是注释、`$VAR` 上色）、JSON、Smali、C、Java/Kotlin、
  XML、Markdown（代码栅栏跨行）、汇编；
- `EditorAnalyzer.java`：把 token 转成 sora 的 Span，颜色走 11 个自定义色槽，
  深浅两套调色板与 Compose 侧同源，换主题不用重新分析。

11 项单测覆盖「该标的标对 + 不该标的不误标」（`#` 在汇编里是立即数、`$#` 是参数个数、
三引号跨行、块注释跨行、栅栏内外、token 区间单调不重叠）。

### 2. 行级改动标记画回编辑器

以最近一次备份为基线算出的 新增/修改/删除 标记，现在通过 sora 的 `LineBackground`
铺成整行底色（低透明度，不压语法色）。计算加了 400ms 去抖 —— 原来每敲一个键都会读一次
备份文件再跑一遍全量 diff。

### 3. 不再自绘「大文件只读列表」

阈值从 200 KB 提到 2 MB，且直接交给 sora 渲染（只读）。原来的 `LazyColumn` 会把整篇
`lineSequence()` 全量拆成 List，200 KB 以上的文件就再也不能编辑了。

### 4. 换库时丢掉的两个编辑辅助补回来

`EmptyLanguage` 的自动补右括号与回车自动缩进都是空实现，现在按「光标前未闭合括号深度」
补回（Python 的 `:` 结尾也缩一级），括号/方括号/花括号/引号四组补全。

### 5. LSP 诊断铺到编辑器

原来只在控制台里列「行 3: xxx」，现在整行画波浪线（库自带的 Diagnostic 渲染），
切文件自动清空，控制台文本保留。

### 6. 新增汇编语言（.s / .asm）

反汇编导出的文件终于能被识别：词法着色（助记符/寄存器/`#0x10` 立即数/`;` 注释）、
大纲按标签与 `.globl` 提取、注释命令用 `; `。

### 7. 顺手的性能修正

- 光标行列改由 `SelectionChangeEvent` 回传，不再每次重组都从头扫一遍文本；
- 编辑器自己回传的文本用引用比较跳过二次同步，省掉一次全文比较；
- 删掉 `decorateEditorText` / `EditorGutter` / `highlightCache` / `caretLineRange` 等
  换库后已无人调用的自绘代码。

### 排查过但没改的

- 两套撤销栈：工具条撤销是「整篇快照」，sora 有自己的细粒度撤销栈。`setText` 会清空库的栈，
  所以两者目前互不干扰但也不共享；要合并得把 60+ 处程序化编辑全部改成走 Content API，
  风险大于收益，先记录。
- 代码折叠：分析器只产 Span，没有产 `CodeBlock`，所以没有折叠按钮。折叠需要行级块配对，
  下一版单独做（做错会让折叠把无关代码吞掉，不能顺手塞）。

## 塔菲逆核 v1.5.88 —— 编辑器换成 sora-editor / 节区跳转 / 缓存与内存上限

### 1. 编辑器渲染层换成 sora-editor（LGPL-2.1）

原来的编辑器是 `BasicTextField` + 自绘行号 + 自绘缩进参考线 + 自绘语法着色拼出来的：
大文件要自己窗口化、撤销栈要自己维护、自动缩进/括号配对要自己算、滚动要接两个
`ScrollState`，每一处都是自己写、每一处都可能错。

现在换成 **io.github.rosemoe:editor 0.24.6**（Xed-Editor 用的同一个库）：

- 增量语法高亮、代码折叠、括号匹配、自动缩进、undo/redo、放大镜、滚动条都由库提供；
- 塔菲只保留业务层：多标签、备份/快照、命令工具条、搜索替换、AI 补全；
- Java 词法分析器同时用于 C / Smali / JSON / XML（这几种的字符串、数字、标点与 Java 同构）；
- Python / Shell / Markdown 暂时走纯文本 —— Java 规则会把 `#` 注释当普通字符、把单引号
  当字符字面量，反而比无色更乱；下一版接 textmate 语法包补上（这里不硬塞假高亮）。

对外行为：文本变化经 `ContentChangeEvent` 回传，`code` / `tf` 仍是唯一真源，
67 处依赖选区与文本的业务代码零改动；跳行、选中整块、撤销/重做按钮都接回新句柄。
大文件（>200KB）依旧自动切「窗口化只读列表」，不进编辑器。

### 2. 地址查看器新增「节区」跳转

不用再去外部工具里算 `.text` / `.rodata` 的偏移：页内下拉直接列出节区名、类型与偏移，
点一下跳到该节区的文件偏移。节区表用随机访问读，500MB 的 SO 也只读几十 KB
（不整份进内存）。

### 3. content:// 缓存加了总量上限

上一版只限「最多 3 份」，三份 1.5GB 镜像就是 4.5GB 缓存，用户会在存储里看到一堆
来路不明的 `src_*.bin`。现在同时限总字节（1.5GB），复制过程中每 4MB 检查一次剩余空间，
快满时宁可放弃这次 dump 也不把设备塞死。

### 4. 内存紧张时自动释放共享 RzCore

共享 RzCore 常驻着一整份 SO 的解析结果（大文件几十 MB），随时可重建但不会自己让出来。
`MemoryPressure` 现在有「可丢弃缓存」注册表，`guardAllocation` 只在**本来就要拒绝**时
先自救一次（丢掉共享 core）再判断。不做无脑调用：那样每次大分配都会重建核心，
大文件每次都要重新分析 3~10 秒，等于拿性能换不存在的问题。

### 排查过但没改的

- 输入法策略：没有给 Activity 加 `adjustResize`（那会改变所有页面的 insets 行为），
  sora 自己在获得焦点时会保证光标可见，保持现状不退化。
- sora 自带输入补全：输入时会弹它自己的 identifier 补全，与「点按钮触发 AI 补全」并存，
  不冲突 —— 那是能力不是干扰，没有强行关掉。

## 塔菲逆核 v1.5.87 —— 伪C 打印器空指针崩溃修复 / 地址查看器随机访问 / 自检空间口径

这一版的主体是**一个真崩溃**的根因修复（与上游 SOMCP #38 同源），外加两处「改完整」的
边界收口。没有新页面，但下面每一条都是可感知的行为变化。

### 1. 伪C 打印器的空指针崩溃（根因）

rizin 的 `rz_core_annotated_code_print()` 是 `pdg`/`pdgo` 的最后一步，它无条件读进程级
console context；而 `rz_core_free()` → `rz_core_fini()` → `rz_cons_free()` 会把该 context
置 NULL（rizin 0.9.1 `cons.c:701-721`）。塔菲每个 JNI 入口都新建并销毁 RzCore，所以第一次
核心销毁之后，任何伪 C 打印都会解引用 NULL+0x730 —— 崩溃点不在我们自己的代码里，日志只有
「x8=0 / fault 0x730」，几乎无法归因。

修法是**守卫上下文而不是信号处理器**：

- 库加载时创建一个本桥持有的 console context（永不释放），每个 JNI 入口装上、退出还原，
  并把 errno pin 回入口值（`rz_cons_singleton()` 重建 console 时会改 errno）；
- decompile 打印前若 context 仍为空，**拒绝读文本**并回 `printBlocked`，而不是让 ghidra 的
  C++ 栈帧被 sigsetjmp 掀掉（那会在回退路径下面留下半释放的堆）；
- 打印链改为 `pdg → pdgj → pdd`：`pdgj` 不读 console context，是最安全的回落；`pdd` 保留给
  只装了 r2dec 没装 ghidra 的用户（不删能力）；
- 命令通道与反编译通道共用一个错误码 `UNSAFE_DECOMPILER_PRINT`，并**逐段**拒绝
  `pdg`/`pdgo`/`pdgd`/`pdgx`（rizin 按 `;` 与换行切段执行，整串前缀检查挡不住 `s 0x10; pdg`）；
  `pdgj` / `pdg*` / `pdgs*` 仍然开放（它们不碰该上下文）。

### 2. 地址查看器改成随机访问窗口读

以前是「整份读进内存 → 只显示 512 字节」：200 MB 的 SO 翻 10 页就读 2 GB，512 MiB 的 APK
直接 OOM，所谓「128 MiB 上限」只是把崩溃点往后推了一点。现在：

- 普通文件用 `RandomAccessFile` seek 到窗口起点，只读 `[offset, offset+length)`；
- `content://` 先走 `openFileDescriptor` 的真正随机访问（多数 provider 支持），不支持 seek 的
  provider 落地一份本地副本再按文件读，副本按 URI hash 复用、最多留 3 份；
- offset 改成 Long 并在界面按 hex 显示，**大于 2GB 的文件也能翻页**。

### 3. 环境自检的「可用空间」取三处最小值

以前只看 `cacheDir`，会报「空间充足」，然后在写备份或导出时失败。现在取 cache / files /
外部专属目录三处的**最小值**作为结论，并指出哪一处最先写满。

### 4. 编辑器打开 content:// 的有界读

8 MiB 闸门依赖 `openAssetFileDescriptor().length`，而 SAF / 云盘 provider 常返回 -1（未知
长度）→ 闸门静默失效 → `readBytes()` 整份进内存。新增 `StreamLimits` 按上限流式读，
与 length 是否可信无关。

### 核查过但不需要改的

- `HeavyGate` 的租约看门狗与 poisoned 状态、`ScriptTool` 的 heavy 闸门、`FullBackup` 的
  `stageTargetDirs`（恢复前整体挪走目标目录，已解决「备份里删掉的文件复活」）、
  `HttpCaptureServer.stop` 关闭已建连接 —— 复核确认都在前几版已修好。
- 太墟 v1.12.0 的 LazyList pending-scroll 修复：塔菲只有 `scrollToItem`（无 animate），
  模式不适用；其内置 Ubuntu rootfs 需要 proot 运行时，塔菲没有消费者，不搬。

## 塔菲逆核 v1.5.86 —— 备份流式加密 / 子代理收尾协商 / 环境自检 / 无界读清零

上一版把太墟的「文件安全三件套」搬完了；这一版把剩下的**结构性**问题一并收口，
并且都是「改完整」而不是打补丁：备份格式升级、子代理预算分段、自检页补齐通道。

### 1. 加密备份改成流式（格式 v2，兼容旧 v1）

以前导出加密备份的链路是「zip 全量读进内存 → Base64 成字符串 → 加密成一块」，
峰值内存约 3 倍包体，所以只能挂一个 **200 MB 上限**：超过就拒绝，还提示你「改用不加密备份」。

现在 `BackupCrypto` 增加了 v2 格式，直接对 zip 字节做 AES-256-GCM 流式加解密：

- 导出、恢复都只占 64 KB 缓冲，**200 MB 闸门取消**（几百 MB 的备份也能加密）；
- 认证标签仍然在流末尾，密码错/包损坏会**明确报错**，不会产出一个空文件却提示成功
  （特意没用 `CipherInputStream`——它会把认证失败吞成「读到 EOF」）；
- 旧 v1 备份照常能恢复（文件头里带版本号，内部自动分流），不需要用户做任何转换。

### 2. 「恢复前自动快照」不再无限增长

每次恢复都会先自动留一份 `pre-restore-*.zip` 用于回滚，但**从来没有清理逻辑**：
反复恢复（尤其是失败重试）会把备份目录堆到几 GB，而且这些文件对用户来说来历不明。
现在只保留最近 3 份，且只清理 `pre-restore-` 前缀的自动快照，绝不碰用户自己的备份。

### 3. 两处「选文件即 OOM」的无界读

`EdbgPage`（JADX 反编译入口）与 `RizinPage`（打开 SO）在选择文件时都是
`openInputStream(uri).readBytes()` —— 选择器可以选到任意文件，一个 1 GB 的 APK
就是直接闪退。改为有界流式落盘（512 MiB 上限），并且在「打开失败」时删掉刚写出的
临时文件（旧实现失败后会把临时文件一直留在 cacheDir 里）。

### 4. 子代理「时间预算收尾协商」

硬超时直接取消会把子代理已经查到的证据一起丢掉，结论退化成半截流式片段。
现在把节点预算拆成两段：**85% 正常取证，剩下 15% 用于收尾**——临近超时时追加一条
「停止调用工具、按已有观察输出 EVIDENCE + 结论」的请求（工具集置空、maxSteps=1）。
跑不完至少能拿到一份可用结论，而不是「timeout + 空报告」。

### 5. 未知工具名不再被反复猜

模型猜错工具名时，以前每次都只回一份 `available_tools`，模型常常接着猜。
现在同一轮内按次数升级：第 2 次明确「必须精确选择、不要自行拼写」，
第 3 次起直接要求「停止猜测、基于已有观察输出结论」，并返回 `attempt` 计数。

### 6. 工具结果按预算递减压缩

一次工具结果太长，会把后续每一步的上下文都顶满。现在 `toolResultLimit(base)` 随预算消耗收紧：
过 40% 压到 75%、过 65% 压到 50%、过 85% 压到 25%（下限 2 KB）。
越接近收尾越「少灌数据、多给结论」。

### 7. 自检页补上「能力通道」（对齐太墟 `taixu-host doctor`）

「设置 → 自检」原来只报安装包完整性 + 运行时威胁。现在多一组**能力通道**，
一眼回答「为什么这个功能没反应」：

| 检查项 | 失败时告诉你什么 |
|---|---|
| root 通道 | 动态分析 / frida-server / `/data` 读写需要 root 或 Shizuku |
| Shizuku | 未授权就去 Shizuku 里给本应用授权（免 root 提权） |
| 内置 Python | JADX 脚本、LSP 补全、扩展插件都要它 |
| 内置分析引擎（rizin） | 当前 ABI 的包没带 `librz_native.so`，装对应架构 |
| 可用空间 | 低于 50 MiB 时提示备份/反编译/产物写入会失败 |

全部只读、不申请权限；任一项探测抛异常都按「不可用 + 原因」展示，不让自检本身变成新的失败点。

### 8. sh 命令失败时提示「这是 bash 语法」

Android 的 `/system/bin/sh` 是 mksh，不是 bash。`[[ ]]`、`==`、`&>`、`source`、`function`
这类写法失败时只会报 `unexpected` / `syntax error`，不会告诉你是语法流派不对。
现在 root 通道执行失败且命中这些写法时，在 stderr 末尾补一行提示（并建议用 POSIX 写法或显式调用 bash）。

### 9. 单测

- `BackupCryptoHeaderTest`：v1/v2 文件头解析、未知版本、坏 magic、截断、`isEncryptedStream`（6 条）
- `AgentBudgetTest`：压缩阶梯 100% → 75% → 50% → 25%、2 KB 下限、0/负值透传、过期判定（5 条）

## 塔菲逆核 v1.5.85 —— 太墟 v1.12.0 能力整合 / LSP 卡死 / 重打包 OOM

这一版把上游太墟 v1.9.0 → v1.12.0 里对逆向工具有实际价值的那部分搬了进来，
并顺着上游的同类 bugfix 找到本仓库两个真问题。

### 1. 编辑器不再把二进制文件当文本打开

以前只有「8 MiB 上限」这一道闸门：体积没超就把 `readBytes().decodeToString()` 的结果
塞进输入框。打开一个 3 MiB 的 `.so`、一个 `.apk`、一个 `classes.dex`，得到的是几百万个
替换字符 —— 界面直接卡死，手一抖按保存还会把原文件写坏。

新增 `core/FileSniff`（移植自太墟 `BinaryFileSniffer`，判定更细）：

- 按魔数识别 ELF / DEX / ZIP(APK) / PE / Mach-O / PNG·JPEG·GIF / PDF / SQLite / 媒体；
- 无魔数时看 NUL 与控制字符占比，中文 UTF-8 与 BOM 文本不会被误判；
- 系统选择器与工作区两条打开路径都接上，命中就给一句能直接照做的提示：
  「ELF 二进制（.so / 可执行文件） —— 请用「分析」页打开（反汇编 / 伪 C / 节区 / 符号）」。

### 2. 崩溃报告写盘前先脱敏

崩溃栈、日志尾巴、设备信息里经常带 MCP access token、AI API key、
`Authorization: Bearer ...`、带凭据的 URL、私钥块、JWT、手机号 —— 而这份报告是要被
导出、贴进 issue、发到群里的。新增 `core/SecretRedactor`（移植自太墟 `SecretRedactor`）：

- 覆盖 `password=` / `"api_key":` / `Bearer` / `?token=` / PEM 私钥 / JWT / 手机号；
- 正则**全部预编译**（上游修过的点：原先在函数里每调用一次编译一次）；
- 对正常文本零改动（单测里拿中文代码与版本号串做了反例）。

### 3. 备份不再被符号链接带到外面

`File.isDirectory` 与 `deleteRecursively` 都会**跟随**符号链接：

- 备份：目录里只要有一个指向 `/sdcard`、`/data` 的链接，就会把外部文件一起打进包里；
- 恢复失败回滚：`deleteRecursively` 会顺着链接删到应用目录之外。

新增 `core/SafeFileIo`（移植自太墟 `BoundedStreamCopy` + `SafeFileTree`）：

- 有界流复制（超限可中断可截断，单测覆盖三种边界）；
- 不跟随链接的删除 / 复制 / 目录列举；
- 备份遍历跳过符号链接并在 `skipped` 里逐条写明原因。

### 4. Python 代码补全「一直转圈」的根因

`LspClient` 起 `jedi-language-server` 时只读 stdout，**stderr 没人读**。
服务端往 stderr 写几十 KB 启动日志后管道缓冲区满，子进程 `write` 永久阻塞 ——
LSP 再也不返回响应，界面上就是补全一直转圈、只能重启。

现在起一个守护线程持续排空 stderr（前 50 行进诊断缓冲，之后只丢弃），
并且不会因为「满了就不再读」重新把管道堵上。

### 5. 重打包大条目不再整条进堆

`ZipRepack` 里原包条目被 DEFLATED、但按规则必须转成 STORED 时（`lib/**/*.so`、
`resources.arsc`），旧实现是整条 `readBytes()` 再算 CRC —— 单个 200 MB 的
`libil2cpp.so` 就足以把重打包进程顶上 OOM。改为与 `writeFreshFile` 同样的两遍流式：
第一遍只扫 size/CRC，第二遍直接流式写入，内存占用与条目大小无关。

### 6. 上游评估后**没有**搬的部分（避免重复造）

| 上游能力 | 判断 |
|---|---|
| `McpResponseSizeLimiter`（512KB 内联 / 4MB 落盘 / 硬熔断） | 本仓库 `McpHttpServer.capResponseSize` 已有等价阈值与落盘，语义一致 |
| `ServiceRecoveryPolicy`（指数退避 + 健康检查） | `CloudflareTunnelManager` 已有连续失败 3 次才重启 + 最小间隔，接入收益低 |
| `PluginSignatureVerifier` / 远程插件库 | 本仓库插件是本地 Python 脚本，没有远程分发链路，签名验证无对象可签 |
| Android SDK 在线下载、内置 Ubuntu 24.04 rootfs | 体积与场景不匹配（前者几百 MB，后者本仓库已有 termux rootfs 通道） |
| Bot / 群聊 / 分身虚拟屏 / PiP | 与逆向工具无关 |

## 塔菲逆核 v1.5.84 —— 产物落点收口 / 三处「说成功其实没成」

### 1. 重命名产物不再单独一个 `renamed/`

`taffy_dex_rename_mapping` 的 `apply` 之前落在工作区根的 `renamed/`，其它工具早就落
`taffy-out/<功能>/`。现在统一到 `taffy-out/dex-renamed/`，工具描述里的路径也一起改了
（旧描述写着 `renamed/`，按它找会找不到）。

### 2. VIP 的 hook 脚本终于落在你看得见的地方

`taffy_vip_entry_scan` 的 `hook` / `minimal` / `report` 三个动作，产物一直写
`filesDir/vip-scan/`——那是应用私有目录，非 root 根本打不开。现在走和其它工具同一套规则：

- 输入是缓存里的临时副本（选文件后复制出来的那种）→ `工作区/taffy-out/vip-scan/`；
- 输入是你自己的工作区文件 → 就写在它旁边。

`filesDir` 只作为「没配工作区」时的兜底。

### 3. `taffy-out/` 自带说明与忽略规则

- 根目录放一份 `README.md`：哪个子目录是哪个工具生成的，一眼对上；
- 根目录 `.gitignore`（`*` + 白名单）：工作区常常同时是 Git 仓库，`git add -A` 不会把几百 MB
  产物一起提交；
- 明确一件事：**这个目录不会自动删你的产物**。APK、dex 是用户要的东西，删掉比占几 MB
  严重得多——只有 `vip-scan/` 里的 hook 脚本 / 报告（可再生成）按份数回收。

### 4. 三处「rename 失败但报成功」

`File.renameTo()` 失败只返回 `false`，不看返回值就是静默丢弃：

| 位置 | 原来的表现 | 现在 |
|---|---|---|
| `taffy_file` 的 `batch_rename` | 跨分区/权限不足时仍标 `done`，用户以为全改完 | 标 `failed` 并把原因写进 `errors` |
| `BinaryManager` 下载二进制 | 落盘失败仍返回 `ok=true`（随后 `execve` 报找不到文件） | 换下一个镜像重试，全失败才报错 |
| 多智能体断点历史 | 先删旧文件再 rename，一旦失败**旧历史也没了** | 不删旧文件（同卷 rename 本就原子覆盖），失败只记日志 |

### 5. `OutputPaths` 的判定终于有单测管着

原来 4 条单测全打在 `resolveDir` 上——而生产代码根本不走它（`productDir` 自己重写了一遍判定）。
现在拆成 `isInsideCache` / `productRoot` 两个纯函数，`productDir` 直接复用，6 条单测覆盖：
缓存内、缓存子目录、`cache-extra` 这种同名前缀的兄弟目录、无父目录、有/无工作区。

### 6. 可点文本补足触摸区

`labelSmall`（11sp）只有 15dp 高，点起来很费劲。这几处包成最小 32/36dp 的点击区：
VIP 候选的「打开」与调用者名、MCP 客户端的工具名、帮助页的「复制 Skill」与「导出工具契约」。

## 塔菲逆核 v1.5.83 —— 产物不再落进缓存 / 扫描产物能看见了

### 1. 写类工具的产物落点统一了（新增 `core/OutputPaths`）

v1.5.82 修掉了 VIP hook 脚本落缓存的问题，但同类问题还在别处：**签名后的 APK、解出来的 dex、
重编出来的 dex** 默认都写在「输入文件旁边」。而输入常常是 cacheDir 里的临时副本（选文件 → 复制到
cache → 交给引擎），于是产物躺在 cache 里——缓存一回收就没了。

`OutputPaths.productDir()` 的落点优先级：

1. 输入不在 cache 里 → **就近**放（用户自己选的工作区文件，产物就该在旁边）；
2. 输入在 cache 里 → 放到用户**能拿到**的地方：先工作区 `taffy-out/<feature>/`，
   没配工作区才退到应用私有 `filesDir/<feature>/`（私有目录非 root 看不见，只作兜底）。

接入的工具：

| 工具 | feature |
|---|---|
| `taffy_apk_editor`（签名产物） | `apk-sign` |
| `taffy_apk_build` | `apk-sign` |
| `taffy_dex_aes`（解密出的 dex 目录） | `aes-dex` |
| `taffy_dex_xor_scan`（还原的 dex / 目录） | `dex-recovered` |
| `taffy_dex_compile`（重编 dex） | `dex-out` |

就地改名、`.bak` 备份、`createTempFile` 这类**必须同目录**的操作没有动——它们靠同文件系统保证
原子替换，挪走反而会出问题。

### 2. 辅助产物按数量限额

`filesDir/vip-scan/` 里每次扫描都会生成 hook 脚本与报告，同名覆盖但不同 APK 会累积。
新增 `TempFiles.pruneProducts(dir, suffix, keepRecent)`：按后缀保留最新 20 份。

**只用于可再生成的辅助产物**（脚本、报告）——用户产物（APK / dex）绝不能走这里，删掉用户要的
东西比占几 MB 严重得多。

### 3. VIP 页的产物路径也常驻了

`hookPath` / `reportPath` 之前是 `remember`，切页回来命令区就消失了（得重新生成才看得到）。
现在挂到 `BrowseMemory`，进页面时校验文件是否还在（可能被限额回收）——不在了就不显示成可用命令。

### 4. 顺手清掉泄漏的补丁临时文件

`taffy_apk_patch_bytes` 用 `createTempFile("patch_", ".apk", 目标目录)` 做原子替换，正常与失败
路径都删，但**中途抛异常**会留下一个和 APK 等大的临时文件。现在每次操作前清掉一小时前的
`patch_*.apk`（只清旧的，避免误删并发中的那份）。

### 5. 可测性

- `OutputPaths.resolveDir()` 是纯函数（4 条单测：cache 内 / 工作区 / 无父目录 / 「cache-extra」
  不算 cache 内——前缀判断不能用裸 `startsWith("cache")`）；
- `TempFiles.cacheDirOf()` 把「取 cacheDir」与「清理策略」分层，策略全在纯函数 `sweepDir` 里；
- `pruneProducts` 2 条单测（按后缀保最新 / 低于限额不动）。

## 塔菲逆核 v1.5.82 —— 扫描页也记住目标 / 列插入支持指定列 / 两个会被悄悄搞错的小地方

### 1. VIP 与加密 DEX 扫描页：目标文件也常驻了

前两版把 DEX 浏览器、APK 编辑器、Git 页的「浏览上下文」挂到了进程内常驻。这两页还是
`rememberSaveable`——而设置页是 `when(dest)` 直接切换，离开组合就丢，于是每次切回来都要重新选一次
APK。现在：

- VIP 页：目标文件 + 包名常驻（包名也常驻，是因为它常常是手填的）；
- 加密 DEX 扫描页：目标文件常驻；
- 两页都加了「清除」入口，与 DEX 浏览器 / APK 编辑器一致。

### 2. `BrowseMemory` 有了统一清理入口

之前「清除当前文件」是在页面里手写一串赋值（`path = ""; selected = null; …`），新增字段时很容易
漏清。现在收敛成 `BrowseMemory.clearDexBrowse() / clearApkEdit() / clearVip() / clearDexScan()`，
以后加字段只改一处。

（没有改成 data class：页面里已经写着 `var path by BrowseMemory.dexPath`，收成 data class 要把
每个引用都改一遍，改动面大且容易漏——用「一个函数管一组字段」达到同样目的。）

### 3. 列插入支持「指定列」

`EditorTextOps.insertAtColumn` 一直支持 `column >= 0`（按绝对列插入，短行补空格），但弹窗只给了
「对齐缩进后 / 行尾」。现在加了第三个落点「指定列」+ 列号输入框（数字键盘），三项都会记忆。
需要「几行在同一视觉列对齐」时用它。

### 4. 两个会被悄悄搞错的地方

- **换文件不清包名**：VIP 页的包名是常驻的，换了一个 APK 之后包名还留着上一个——生成的
  `frida -U -f <pkg>` 会指向**另一个应用**。现在选新文件时清空包名，让工具重新从 Manifest 猜。
- **失效校验会清掉用户手输的内容**：`takeExistingPath` 原来是「文件不存在就清空」，但用户可能手输
  的是 `content://` 之类并不是文件系统路径。现在只对**本地绝对路径**（以 `/` 开头）做校验，
  其它形态原样保留，让各工具自己报「不支持」。

### 5. hook 脚本与报告不再落在临时目录

`taffy_vip_entry_scan` 的产物原本默认写在**输入文件旁边**——而输入通常是 cacheDir 里的 `vip_*`
临时副本，于是生成的 hook 脚本、报告也躺在 cache 里：缓存一回收就没了，用户也不容易找到。

现在默认落到 `filesDir/vip-scan/`（应用私有持久目录），与输入同名；显式传 `outPath` 仍然优先。

### 6. `TempFiles` 补 3 条边界单测

覆盖 `sweepCache` 实际会走到的边界：根路径是个普通文件、空前缀列表、`keepRecent` 传负数。

## 塔菲逆核 v1.5.81 —— 清理不再误伤正在用的文件 / 常驻上下文有了退出方式

### 1. `TempFiles` 补两个保护条件

上一版的回收是「按前缀 + 每类留最新 1 份」，有两个隐患：

- **正在用的副本可能被误删**：DEX 浏览器选单个 `.dex` 时，传进来的路径本身就是 cacheDir 里的
  `dexx_input_<ts>_<name>`；按「留最新 1 份」规则它未必是最新。现在加了 `keepNames`
  ——调用方明确指定「这个别动」，并把这段逻辑抽成 `sweepCopies(root, prefix, keep)` 以便单测。
- **太新的副本可能被误删**：启动清理时如果有文件是几秒前刚写的（比如上次进程崩溃前正在导入），
  删掉会让「恢复上次工作」拿不到东西。加了 10 分钟保护窗（`minAgeMs`，只有 `sweepCache`
  这个生产入口带，纯函数 `sweepDir` 默认 0，单测不用等时间）。

新增 3 条单测（keepNames 保护 / 年轻文件保护 / `sweepCopies` 只留指定文件）。

### 2. 常驻上下文可以显式退出了

「浏览上下文跨页保留」用了两版之后暴露出一个问题：**没有办法主动清掉**，只能靠「选另一个文件」
覆盖。DEX 浏览器与 APK 编辑器各加了一个「清除当前文件」，一次把路径、选中类、Manifest 信息
全部退回空态。

### 3. 修掉两处「切页回来会自相矛盾」的状态

常驻的是「路径 / 选中项」，而列表类状态（members、Manifest 详情）是 `remember`，切页回来就空了，
于是页面会同时说两件互相打脸的话：

- **DEX 浏览器**：「已选中 `com.x.Y`」+「该类无字段/方法」（其实只是成员列表没重新加载）；
- **APK 编辑器**：「已选中某 APK」+「选择 APK 后图形化编辑 Manifest」（其实 Manifest 只是没读）。

两处都补了「补齐派生状态」：DEX 页在补解析时把选中的类一起 re-open；APK 页在 path 恢复但
Manifest 为空时自动重读（用 `loadedForPath` 标记避免和「刚选完正在解析」重复触发）。

### 4. 构建：把动态版本的规矩写下来

项目自身的 90 个直接依赖已全部是固定版本，动态范围只可能来自传递依赖。在 `force(guava)` 那段
注释里写明：「以后新增库若带 `[x,)` / `+`，在这里补一行 force，不要让解析期去 pivot」。


## 塔菲逆核 v1.5.80 —— 失效路径自动退场 / Blutter 残留回收 / 构建不再被动态版本拖累

### 1. 常驻路径失效就自动退场

上一版把「浏览上下文」挂到了进程内常驻状态（切页回来接着看）。副作用是：**cacheDir 会被系统
回收、用户也会移走文件**，那个常驻路径很容易变成一个「文件不存在」。

三个页面进入时各做一次校验，失效直接退回空态（各页本来就有空态提示）：

- DEX / APK 浏览器 → 文件校验；
- APK 编辑器 → 文件校验；
- Git 页 → **目录**校验，失效后自动回退到默认工作目录。

### 2. Git 页可以一键「跟随工作目录」

仓库路径常驻之后，用户在「设置 → 服务」里换了工作目录，Git 页不会自动跟过去（自动跟会覆盖
手填的路径）。加一个显式的「跟随工作目录」按钮，点一下就把仓库目录切成当前工作目录并刷新状态。

### 3. Blutter 的 scratch 残留

`cacheDir/flutter-inspect/<UUID>/` 是 Blutter 抽 `libapp.so` / `libflutter.so` 的临时目录：
正常路径有 `finally` 清理，但**进程被杀 / 被系统回收时 finally 不会跑**，这些目录会一直留着
（每个目录下是两份几十 MB 的 so）。

已确认另一条「内存字节输入」的路径（`extractLibraries(bytes, …)`）**不落盘**，所以残留只来自
崩溃场景。`flutter-inspect` 已加入 `TempFiles` 的回收名单——启动时不可能有 Blutter 任务在跑，
回收是安全的。

### 4. 构建：钉住动态版本

`APKEditor` 的传递依赖写成 `com.google.guava:guava:[15.0,)`（动态范围）。Gradle 每次构建都要向
每个仓库做一次「版本列表」查询（pivot）——既慢，又容易撞上镜像抖动：**v1.5.79 的 package job
就是因为这一步拉不到依赖而整体失败**。

`configurations.configureEach { resolutionStrategy { force(...) } }` 钉到 `31.1-jre`（dexlib2 3.0.x
的参考版本），构建期不再做 pivot 查询。

### 5. 修掉一个「自己删自己」的 bug

v1.5.78 给 DEX 浏览器加的 `dexx_*` 清理会**无差别删除**——而「选单个 .dex 文件」时传进来的路径
本身就是 `cacheDir/dexx_input_<ts>_<name>`：先复制进去、再在 `load()` 里被自己删掉，紧接着
`dexFilesOf` 就报「文件不存在」。分析单个 dex 必现失败。

现在清理时跳过当前这份文件。

### 6. 深色代码区配色收敛

Python 页与帮助页各自写了一份同样的 `0xFF0B0F14` / `0xFFD6E2F0` / `0xFF1E2A36`。统一走
`TerminalColors`（新增 `border`），以后调深色代码底色只改一处。


## 塔菲逆核 v1.5.79 —— cache 不再无限长 / 切页回来接着看 / 定位到那个重载

### 1. cacheDir 终于会自己回收了（`core/TempFiles`）

所有「选文件 → 复制到 cacheDir → 交给引擎」的路径，副本名都带 `currentTimeMillis()` / `nanoTime()`
/ `UUID`（避免互相覆盖），于是**每选一次文件就多一份**，从不删除。多 dex APK、APK 里的 `.so`
动辄几十上百 MB，用一段时间 cache 就能堆到 GB 级——而系统只在「存储不足」时才清，那时用户
已经看到写入失败或分析直接失败了。

新增 `TempFiles`：按前缀清理，**每个前缀保留最新 1 份**（正在被已打开工作区引用的通常就是最后一份）。
覆盖 `picked_` / `apk_so_` / `dexindex_src_` / `dexedit_` / `rz_open_` / `apk_edit_` / `dexx_` /
`dexinspect_` / `taffy_cmd_` / `restore-` / `vip_` 等 16 类前缀，启动时在后台线程跑一次（不阻塞启动，
日志里有「cache 清理: N 份临时副本, X MB」）。

**刻意不列入** `dexindex` / `dexidx` / `edbg_decompile_input` / `unidbg` / `flutter-inspect`：
它们都是固定名的一份副本、不会堆积，写进名单反而会在启动时把「当前打开工作区正在引用的那份」
按 keepRecent 删掉。

`tunnel_creds.json` / `updates/` / `unidbg` / `flutter-inspect` 这些可能被运行中的服务或未完成的
任务持有，**不在名单里**。附带 4 条单测（纯文件系统版本 `sweepDir`，用临时目录跑）。

### 2. 切页回来不再一片空白（浏览上下文常驻）

这一版纠正了上一版的判断：`rememberSaveable` **解决不了**「设置页之间切换」的状态丢失——它只在
Activity 重建 / 进程恢复时收集值，而设置页是 `when(dest)` 直接切换，旧子树离开组合时状态就没了
（没有 `SaveableStateHolder` 包裹）。

改成进程内 `BrowseMemory` 持有真正的浏览上下文：

- **DEX / APK 浏览器**：文件路径、选中类、搜索词；
- **APK 编辑器**：选中的 APK；
- **Git 页**：仓库路径（第一次进来才用工作目录做默认值）。

从会员入口跳过去看完，切去别的设置页再回来，仍然是原来那个文件、那个类。

### 3. 同名重载定位到「那一个」

会员入口跳 DEX 浏览器时，桥里传的成员从「方法名」改成**完整签名**（`z(I)V` 这种）。DEX 浏览器
定位时优先按完整签名精确匹配，找不到才退化成按方法名匹配——同名重载不会再落到第一个上。

### 4. 多行同列插入记住上次输入

批量加同一个注解 / 修饰符往往是「连做几次」，每次都要重新打一遍同一个字符串。现在插入内容与
「对齐缩进后 / 行尾」的选择会写进 `taffy_editor_prefs`，下次打开弹窗直接可用。

### 5. 顺手修掉的两个假可点

更新页的「版本 tag 徽章」与「频道徽章（BETA）」是 `AssistChip(onClick = {})` 且没关掉点击——
按下去有水波纹、什么都不发生。改成 `enabled = false` 并显式指回原配色（不变灰）。


## 塔菲逆核 v1.5.78 —— DEX 浏览器：解压缓存 / 不堆垃圾 / 切页不丢

这一版只改 DEX / APK 浏览器一个页面，但都是「用久了才显形」的问题。

### 1. 打开一个类不再把所有 dex 重新解一遍

dexlib2 只吃文件，所以 APK 里的 `classes*.dex` 每次都要解到 `cacheDir`。旧实现每次调用
`dexFilesOf` 都无条件重新解压——**打开一个类就触发一次全量解压**，几百 MB 的多 dex 包要等好几秒。

现在按「条目大小 + 源 APK 的 mtime」判断可复用，命中就直接用缓存。

### 2. 缓存名带来源指纹（这是个正确性问题，不只是性能）

只按 entry 名 + 大小判断复用是错的：**两个不同 APK 的 `classes.dex` 大小完全可能相同**，
那样会把 A 的字节当成 B 的 dex 打开——看到的是别人的类，而且不报错。

缓存名改成 `dexx_<源指纹>_<entry>`，指纹 = 路径 + 文件大小 + mtime。

### 3. 换文件时释放上一份副本

`dexx_*` 以前从不清理，多 dex 包每个几十 MB，用几次就能把 `cacheDir` 堆满。现在 `load(新文件)`
会先清掉旧副本——缓存名不带头信息，无法按来源保留，宁可重建。

### 4. 切页回来不再「点了文件却看到空页面」

`path` / 选中类 / 搜索词改成 `rememberSaveable`；并新增「已解析路径」标记（刻意不 saveable，
必须随重组一起丢），在「路径恢复了但类列表丢了」时补一次解析。

之前从会员入口跳到 DEX 浏览器看完，切去别的页面再回来，路径、类列表、选中方法全没了，
只能重新选文件。


## 塔菲逆核 v1.5.77 —— 调用者直达代码 / 列编辑 / 用量清零

### 1. 会员入口：从「看到可疑」到「看到代码」只差一次点击

扫描结果原来只能「点一下复制签名」——复制之后还得自己记类名、切页、重新选文件、再搜索。
这版把下一步直接接上：

- **候选行的「打开」**：跳到 DEX / APK 浏览器，自动打开该类、滚动定位到那个方法；
- **调用者逐个可点**：`← MainActivity.onCreate, H5PayActivity.onResume …` 每一段都是独立点击区，
  点谁就落到谁重写的方法上（`isVip()` 被谁调用，是命名之外唯一的硬证据）；
- 顶部会显示一行「从会员入口跳转：com.x.Y#z」，并给「回会员入口」的入口，不至于回不去。

### 2. 候选区支持分类折叠

平铺一列看不出分布（「支付组 3 条 / 权限组 12 条」）。新增「平铺 / 分组」切换：分组视图按类别
折叠成卡片，组头显示条数与最高分，展开看该组条目（每组前 40 条，可切回平铺或用导出报告看全部）。
折叠状态会被记住。

### 3. 编辑器：多行同列插入（列编辑）

`BasicTextField` 只有一个光标，真多光标要自绘布局并每帧重建 `OffsetMapping`——代价极高，而实际
场景里 90% 的需求是「这几行同一位置各插一段同样的东西」（批量加属性、批量加修饰符、批量加前缀）。

新增命令 **`多行同列插入`**（行操作组，命令面板可加到工具条）：

- 弹窗输入要插入的文本，选「对齐缩进后」或「行尾」；
- 空行自动跳过（否则会留下一排孤儿符号）；
- 底层是纯函数 `EditorTextOps.insertAtColumn`，支持固定列（短行补空格），带 4 条单测。

### 4. 暴露面：网关用量可以清零了

网关计数只增不减，「这次改动到底省了多少 token」没法回答。暴露面页的按通道用量卡底部新增
**清零计数**（内存计数，不写盘），并给出回执。这页因此不再是纯只读，页头文案同步改成
「配置只读，唯一能改的是清空网关用量计数」。

### 5. 修复与加固

- **「最小验证」没有入口**：`action=minimal` 上版只加了工具侧，页面只有 scan / hook / report 三个按钮，
  而且 `minimal` 的响应会掉进 `else` 分支被当成扫描结果（候选区显示 0 条）。现在补上按钮、独立文案，
  并把结果直接落到 hook 脚本区。
- **工作区策略又有 7 个键漏网**：`PATH_KEYS` 只校验登记过的键名，工具里那些「旧名兼容回退」
  （`apk` / `file` / `so`）与新增的输出参数（`output` / `outDir` / `path2` / `signOutput`）都没登记，
  等于**这些工具整体绕过工作区策略**——传 `/sdcard/...` 之外任意路径都能读写。已全部补齐，
  按「工具 schema 声明的键 vs PATH_KEYS」对账扫出，注释里写明每个键的来源。
- 会员入口的按钮行改成可横向滚动（4 个 chip 在窄屏会被压成省略号）。


## 塔菲逆核 v1.5.76 —— 最小验证脚本 / 当前块卡片 / 网关用量看板

### 1. VIP 最小验证脚本（`action=minimal`）

`action=hook` 会一次挂最多 40 个候选——适合「方向已定、要看全貌」，但多数时候第一步只是想验证
「这个判断到底是不是会员入口」。新增 `action=minimal`：

- **只 hook 分数最高的 1 个方法**，逐重载挂上；
- 每次调用打印 **参数、返回值、完整调用栈**（`Log.getStackTraceString`），
  一眼看到「谁在什么场景调它、它返回了什么」；
- 脚本落盘 `<name>.vip_min.js`，返回可直接复制的 frida 命令与目标签名。

选错方向时日志不会被几十个方法淹没；确认后再用 `action=hook` 出全量脚本。

### 2. 当前块卡片（折叠的第三种形态）

命令面板 → 导航 → **当前块卡片**：弹出只读卡片，显示

- 块标题：`L12-30 · 19 行`
- 内容：**块首 3 行 + `⋯ N 行` + 块尾 3 行**
- 三个动作：跳到块首 / 跳到块尾 / 选中整块

这是「折叠」的第三种形态：既不改写文档（真折叠会破坏 `BasicTextField` 的 `OffsetMapping`），
也不像大纲那样只给一行符号——它把「这块多大、头尾长什么样」直接摆出来。

### 3. 网关按通道用量看板

暴露面页新增一张卡：每个通道一行，**按 token 占比画条形** + 请求次数。

数据来自 `AiGatewayServer.snapshot().channels`（上一版已按通道 id 分桶，重名通道不合并）。
重启网关后计数清零，卡片里写明了这一点。

### 4. 修复

| 问题 | 根因 | 修法 |
|---|---|---|
| 改了 MCP 端口后，页面显示「当前运行在新端口」，但服务其实还在旧端口监听 | 「应用」只写 `settings.port`，没有重绑 socket；状态文案用的是输入框的值 | `McpForegroundService.restart()`：先 stop，等拆除线程释放端口（最多 3 秒）再 start；改端口且服务在跑时自动重启并 Toast 提示 |
| `SettingsSurfacePage` 编译失败 | 新加的条形用了 `Box` 但没 import | 补 import |

### 5. 一处更正

上一版我在「下一轮」里列了「加密 DEX 扫描页接一键脱壳链」，实际**早就接好了**：
页面上有「跑完整链」（`action=auto`）、「再试 AES」开关，结果区已经逐段渲染
`dump / list / scan / recover / fix / verify` 六段状态 + 产物列表 + `failures` + `passes`。
是我列清单时没核对，不该作为待办。

### 6. 测试

单测 572 条（新增 `buildMinimalHookScript` 2 条：只取最高分方法与空结果安全）。

## 塔菲逆核 v1.5.75 —— 块导航（大纲区间 / 参考线块高亮）/ 替换数量预览 / 会员 hook 一键复制

这一版没加新概念，都是把上一版留下的「知道但没做」补上，顺带修一个串数据的缺陷。

### 1. 「折叠」用导航来实现

真折叠要改写显示文本，而 `BasicTextField` 的 `OffsetMapping` 必须等长——一旦折叠期间编辑，
光标与选区会全部错位，最坏情况是保存时把折叠占位当成内容写回文件（丢代码）。
这个代价对逆向工具不可接受，所以折叠的**使用价值**（跳过不关心的代码、知道每块多大）
用两个只读能力实现：

- **大纲显示块区间**：每个符号一行，右侧显示 `L12-30`（到下一个同类符号前一行）。
  点一下跳过去，长块一眼可见。
- **参考线当前块高亮**：光标所在括号块内的缩进参考线用主色画，其余保持灰。
  改一个函数时，块的左右边界直接看出来。

### 2. 替换：先看数量，替换后回显

- 「全部」按钮上直接带数量：`全部 7`——点之前就知道会影响多少处。
- 替换完成后控制台回显 `[已替换 7 处]`，而不是静默改完（静默替换最难发现改错）。

### 3. 横向位置可见

不折行模式下长行靠 `⇤`/`⇥` 移动，但之前不知道滑到哪了。符号键行补一个 `↔42%` 指示，
软换行时显示 `↔0%` 且不可点。

### 4. 会员 hook：命令一键复制 + frida-server 状态

生成 hook 脚本后，下面那行命令现在可以点击复制，并显示本机 frida-server 状态
（未 root / 未运行 / 运行中 + 端口）。

没做「在 App 里直接跑这个脚本」：`FridaBridge` 的 agent 是**固定 RPC 集合**
（hookFunction / callFunction / readMemory …），加载任意 JS 要重做 DBus 脚本层
（`Script.load` + 消息通道），而「复制命令到电脑上跑」本来就是逆向里更常见的做法。

### 5. 排查与修复

| 问题 | 根因 | 修法 |
|---|---|---|
| 切换工作区后仍显示上一个多智能体 run 的状态，且「中止」按钮作用在旧 run 上 | `runId`/`statusJson` 用 `rememberSaveable` 但没按 `workspaceId` 分桶 | 加 `rememberSaveable(workspaceId)` |
| 上一版 `EditorXmlFormatTest` 一条失败（`b="x > y"` 被改成 `x> y`） | 「规整标签」对整串做 `replace(" >", ">")` | 见 v1.5.74：先拆属性，属性值原样保留 |

排查方式（这轮扫了 `app/src/main/java` 下 353 个 `.kt`）：

- **Compose 串数据**：找「`@Composable` 函数签名含 `ws/workspaceId/path/pkg/funcVa/target` 等 key 参数，
  但函数体内 `var x by remember { mutableStateOf(...) }` 无 key 持有结果」的写法 → 8 个候选，
  逐个核对后只有 `AgentRunView` 是真问题（其余是 `remember(ws, funcVa)` 或纯 UI 瞬态）。
- **资源配对**：`ZipFile` 53 处全部 `.use {}`；`registerReceiver` 4 处都有对应 `unregisterReceiver`；
  `WakeLock` 有 `setReferenceCounted(false)` + `updateWakeLock(false)` 释放；`contentResolver.query` 2 处都在 `use` 内。

### 6. 测试

单测 570 条不变（这版没有新增纯函数，改动集中在 UI 接线与状态分桶）。

## 塔菲逆核 v1.5.74 —— 缩进参考线 / XML 属性拆行 / 会员扫描页可选文件

### 1. 缩进参考线（编辑器）

不折行模式下按「每行自身的缩进深度」画竖线（Tab 折 4 空格，等宽字体按字符宽定位），
一眼能看出块边界。默认**关**——它会多画几千条短线，不该默认吃掉帧预算；命令面板 →
视图 → 缩进参考线 打开。

两个边界：软换行时自动不画（折行后竖线与文字不再逐行对应），打开时会提示；
绘制总量封顶 4000 条（2000 行 × 每行多层缩进的最坏情况能到几万条）。

### 2. XML 长标签属性拆行（APK manifest 友好）

上一版把标签内空白压成一行，对 APK 里解出的 manifest 反而更难读（它的属性原本一行一个）。
现在：**属性多或原本跨行的标签**，每个属性一行、续行缩进一级；短标签保持单行。

```
<manifest
  xmlns:android="http://schemas.android.com/apk/res/android"
  package="com.x.app"
  android:versionCode="3">
  <application/>
</manifest>
```

判据是「标签名 + 属性总长 > 60 字符」或原标签内含换行，自闭合标签以 `/>` 收尾。

### 3. 会员入口扫描页：能选文件了

之前只能手填绝对路径。现在有「选择文件」按钮（系统文件选择器）：

- 选完复制一份到 `cacheDir` 再交给扫描器（dexlib2 需要真实路径，`content://` 喂不进去）。
- 导入前**清掉上次的副本**（APK 动辄几百 MB，反复选文件会把 cache 撑爆）。
- 超过 2GB 直接拒绝并给出实际大小（dexlib2 也扫不动）。
- 候选行：**点一下复制 smali 签名，长按复制类名**，复制后在列表上方回显「已复制：…」。

### 4. 横向滚动键

不折行后长行要靠横滑，而 `BasicTextField` 会优先把拖动当成选文字。符号键行新增 `⇤` / `⇥`
（按住连发，每次 320px），切回自动换行时自动把横向位置归零（否则内容停在右侧，
看起来像文件开头丢了）。

### 5. 排查与修复

| 问题 | 根因 | 修法 |
|---|---|---|
| 属性值里含 `>` 时 XML 被截断 | 找标签结束用的 `indexOf('>')`，引号内的 `>` 也算 | 新增 `findTagEnd`：跳过引号内容；**格式化与语法诊断都改用它** |
| 属性值里的空白被压平 | 「规整标签」对整串做 `replace(" >", ">")` | 先拆属性，只规整属性名与分隔，属性值原样保留 |
| 参考线可能一帧画几万条 | 2000 行 × 每行多级缩进无上限 | 总量封顶 4000 条，用 `for` + `break` 而非 `forEach` 跳过 |
| `⇤/⇥` 编译失败 | `ScrollState.scrollBy` 是 `androidx.compose.foundation.gestures` 的扩展，忘了 import | 补 import |
| VIP 页导入的临时副本无限增长 | 只写不清理 | 导入前清 `vip_*` |

### 6. 测试

单测 570 条（新增：长标签拆行、短标签不拆、自闭合收尾、引号内空格保留、`>` 在属性值内不被截断、
属性值内多空格不被压平、诊断对同款输入的零误报）。

## 塔菲逆核 v1.5.73 —— XML 格式化 / 编辑器不折行（修行号错位）/ 会员候选可筛可复制

把上一版遗留的三件「说了但没做」补齐，并顺手修掉三处会让用户直接踩到的错。

### 1. XML / HTML 格式化（`EditorTextOps.formatXml`）

命令面板的「格式化」以前只认 JSON，XML 落进 else 分支只是清理行尾空白。现在按语言分派：

| 语言 | 行为 |
|---|---|
| JSON | 原有美化；无效时提示且不写回 |
| XML / HTML | 新增缩进格式化（标签按层级缩进，注释 / CDATA / 处理指令 / DOCTYPE 整体保留，标签内多余空白压成单空格，自闭合不增加层级） |
| 其它 | 清理行尾空白 |

一条硬规则：**结构不完整（标签未闭合、注释或 CDATA 未闭合）时返回 null，不写回**。
把半截缩进结果写回文件比不格式化更糟——它会让原本只是少一个 `</a>` 的文件看起来更难修。
8 条单测覆盖嵌套、自闭合、注释/CDATA、声明行、文本节点、空白压缩与幂等。

### 2. 编辑器：不折行（修掉一个一直存在的错位）

自动换行默认**关**。原因不是审美，是逻辑缺陷：软换行让一条长语句占多个可视行，
而行号 gutter 只能按逻辑行画——一个长 smali 字符串就能让行号与代码差出十几行。
关掉折行后正文按「最长行的实测宽度」定宽、自己做横向滚动，行号从此与代码一一对应。

- 宽度按等宽字体量一个字符再乘最长行字符数（Tab 按 4 空格折算，留 8 字符余量），
  整个文件只量一次。
- 实现上踩了个坑并修掉：`BasicTextField(TextFieldValue)` 这个重载**没有** `softWrap` 参数
  （只有 `String` 重载有），传了会让编译器去尝试 String 重载并抛一堆「None of the following
  candidates is applicable」。所以不折行是靠宽度约束实现的，不是靠参数。
- 想恢复折行：命令面板 → 视图 → 自动换行（状态持久化）。

### 3. 会员入口候选页重做（可筛 / 可看调用者 / 可复制）

原来是一坨 `Text` 逐行打印，三条真实需求都满足不了：

- **按类别筛**：顶部 chip 行（全部 / 六组），点一下只看该类，再点取消。
- **看调用者**：每条显示 `← 类名.方法`（上一版后端已产出，UI 没展示）。
- **一键复制**：点任意一条复制其 smali 签名——这是逆向里最常做的下一步（拿去搜、拿去贴脚本）。
- 调用者分析超时（`callersPartial`）会在列表上方单独提示，而不是让用户以为「这个函数没人调用」。

### 4. 修复

| 问题 | 根因 | 修法 |
|---|---|---|
| 全选后输入 `(` 把整个文件包进一对括号 | 「选区包裹」对任意选区生效 | 加 2000 字符 / 20 行上限，超出按默认行为（替换选区） |
| Shizuku 服务销毁时卡住（看起来像「点了没反应」） | `destroy()` 在 binder 线程 `join()` 一个可能正在跑长命令的协程，无超时 | 3 秒兜底，之后直接销毁进程 |
| 编辑器长行导致行号错位 | 软换行 + 按逻辑行画 gutter | 见上，默认不折行 |

### 5. 测试

单测 578 条（新增 `EditorXmlFormatTest` 8 条、`EditorCodeIntelTest` 补 2 条选区上限用例）。
架构门禁、16 KiB 页对齐门禁通过。

## 塔菲逆核 v1.5.72 —— 编辑器打字手感与结构诊断 / 会员入口补调用者 / 暴露面只读汇总

这一版把 `Sora-editor Demo` 里真正影响「用起来顺不顺手」的那部分行为吸收进现有编辑器，
以及给上一版的两个功能补上缺的那一半：会员扫描现在会告诉你「谁在用它」，服务入口有了
一页能一眼看完的暴露面。

### 1. 编辑器：打字手感（`EditorCodeIntel`，纯 Kotlin，20 条单测）

没有引入 sora-editor 本体。它是一整套自绘 View（渲染、布局、IME、tree-sitter 绑定与 native .so），
换掉等于把现有编辑器（多标签、快照、差异标记、命令系统、扩展注入）全部重写；而用户真正感知到的
差异集中在「打字」和「看错」这两件事上，所以只吸收行为：

| 行为 | 表现 |
|---|---|
| 自动配对 | 输入 `(` `[` `{` `"` `'` 自动补右括号，光标停中间 |
| 选区包裹 | 选中文本后输入开括号 → 直接把选区包起来（`call x` → `call (x)`） |
| 跳过闭合符 | 已有 `()`，光标在中间再输 `)` → 只移动光标，不会变成 `())` |
| 不打断表达式 | 后面紧跟标识符时不补（`(a+b)` 里输入 `(` 不会变成 `(()a+b)`） |
| 回车继承缩进 | 保留当前行缩进；行尾是 `{ [ ( :` 时再多一级 |
| 空块展开 | `{|}` 中间回车 → 直接变成两行，闭合符留在原缩进 |
| 闭括号回退 | 整行只有空白时输入 `}` → 先退一级再插入 |

两个开关（自动配对 / 自动缩进）在命令面板里，状态持久化在 `taffy_editor_prefs`。
**只处理「恰好插入 1 个字符」**：输入法整段提交与粘贴一律走默认行为，否则粘贴一段代码会被逐字符改写。

### 2. 编辑器：看得见的错（括号匹配 / 当前行 / 结构诊断）

- **括号匹配**：光标紧邻的括号与其配对括号加底色加粗（`f(a, [1, 2])` 里按位置取对）。
- **当前行**：整行淡底（0.06 alpha），有选区时不画——那时注意力在选区上。
- **结构诊断**：JSON 查字符串未闭合 / 括号不匹配 / 多余的闭合符；XML 查标签不匹配 / 未闭合 /
  注释与 CDATA 未闭合；其它语言查 `(){}[]` 平衡。出错那一行整行浅红底 + 下划线
  （Compose 的 SpanStyle 没有波浪线，等宽代码里「底色 + 下划线」同样一眼能看见）。
- 键行新增：`A-` / `A+`（字号 10–24，持久化）、`()`（跳到配对括号）、`⚠`（跳到第一个问题）。

两处性能约束：文本超过 200k 字符不跑诊断与括号匹配（那种体量下每次按键全篇扫描会让光标发涩），
语法高亮结果按文本缓存且缓存放在 visualTransformation 之外——光标移动只重做少量样式叠加，
不重新高亮。

### 3. 会员入口分析：谁在用它（`taffy_vip_entry_scan` v2）

上一版只能给「这个名字像会员判断」，这一版补上**调用者**：`isVip()` 若被 `MainActivity.onCreate`
调用过，基本就是真入口；只出现在单元测试里的不是。

- 结果、`action=hook` 生成的脚本注释、`action=report` 的表格都带「被谁调用」（每个命中最多 4 个）。
- 重新遍历全量指令是分钟级操作，因此**给了 15s 时间预算**：超时保留已找到的部分并标记
  `callersPartial=true`，而不是让 MCP 客户端对着一个不返回的请求干等。
- 可选关闭（`callers=false`），关掉省一次全量遍历。

顺带修掉扫描主循环的一个低效：达到 `maxFindings` 后只跳出单个 dex 的类循环，外层 dex 循环仍会跑完
（多 dex 大 APK 白跑几百毫秒），现在整体收工。

### 4. 设置 → 诊断 → 暴露面（`SettingsSurfacePage`）

MCP 服务、本地 AI 网关、隧道、重型工具许可四件事分散在四个设置页，每页只说自己的开关，
没人回答那个真正的问题——**「我现在到底暴露了多少」**。

这一页只读汇总：端口 / 绑定 / 鉴权 / 隧道状态 / 在飞重型任务 / 泄漏与中毒标记，
风险按「正常 / 注意 / 明确风险」三档着色，结尾给三条收紧建议（改回环、开鉴权、关隧道）。
数据全部来自现成实现（`SettingsStore`、`AiGatewayServer.snapshot()`、`HeavyGate.stats()`、
`WorkspacePolicy.isTunnelActive()`），不重复实现任何探测。

典型判据：绑定 `0.0.0.0` 且未开鉴权 = 明确风险（同网段任何设备可无凭证调用全部工具）；
开了鉴权 = 注意；只绑回环 = 正常。

### 5. 排查与修复

| 问题 | 根因 | 修法 |
|---|---|---|
| 地址查看器打开大文件直接崩 | `readBytes()` 之后才判 128MiB，2GB 的 SO 在读取阶段就 OOM，错误提示永远走不到 | 新增 `core/HexSourceReader`：普通文件先 `length()` 预检，`content://` 走流式受限读取，超限返回结构化错误 |
| 大文件编辑撤销栈撑爆内存 | 撤销栈存整篇文本副本，只按 400 条限制，400 × 1MB = 400MB | 文本超 200k 字符时条数上限压到 20 |
| 网关流式 usage 偶尔丢计数 | 8KB 切点用 UTF-8 解码，多字节字符被切成两半；`usage` 正好落在切点附近就解析失败 | 尾部缓冲按 ISO-8859-1 落字节（只用来捞 ASCII 数字），不做 UTF-8 解码 |
| 重名 AI 通道计数合并 | 分桶 key 用通道名 | 改通道 id，展示名另存 |
| 暴露面页并发上限写死 `8` | 文案与 `MAX_CONCURRENT` 可能脱节 | 暴露 `AiGatewayServer.concurrencyLimit()` |

### 6. 测试

单测 570 条（新增 `EditorCodeIntelTest` 20 条：自动配对、跳过闭合、选区包裹、回车缩进、
空块展开、闭括号回退、括号匹配、JSON/XML 诊断、块范围；`VipEntryTest` 补 2 条调用者输出）。
架构门禁与 16 KiB 页对齐门禁通过。

## 塔菲逆核 v1.5.71 —— 会员/VIP 入口分析 / 网关分通道记账 / 通道连通性测试

### 1. 会员 / VIP 入口分析（新工具 `taffy_vip_entry_scan`）

解决的是"知道该看会员判断，但不知道从哪下手"：不用自己想关键词，按六组会员业务词扫 dex。

| 组 | 例子 | 权重 |
|---|---|---|
| 会员标记 | vip / isVip / premium / membership / entitlement | 3 |
| 购买支付 | purchase / billing / paywall / inapp / sku | 3 |
| 期限试用 | expire / deadline / validUntil / daysLeft / trial | 2 |
| 凭证 | receipt / license / serial / redeem / coupon | 3 |
| 权限判断 | privilege / checkVip / canUse / quota / upgrade | 2 |
| 免费限制 | adfree / noAds / limit / free / guest | 1 |

三条实现要点：

- **token 化而不是裸 contains**：`payload` 不会命中 `pay`，`displayMode` 不会命中任何词，
  而 `isVipExpired` 会同时命中 `vip` 与 `expired`（camelCase / 下划线 / 美元符都拆）。
- **跨组命中加权**：一条名字同时蹭到"会员标记"和"期限"，通常就是真实入口，分数比单组高。
  `is/has/can/check/get` 前缀再加 2（判断入口的典型命名），`native` 加 1。
- **系统/库包跳过**：`android/**`、`java/**`、`kotlin/**`、`com/google/**` 里的 `isFree`/`limit`
  与业务无关，不跳会淹没真命中。

三种输出：

- `scan`：候选列表（类型 / 所在类 / smali 签名 / Java 签名 / 命中词 / 分数）；
- `hook`：把方法类命中生成 Frida 脚本并落盘，自带重载解析（`C[name].overload(...)`），
  直接 `frida -U -f <pkg> -l <脚本> --no-pause`；
- `report`：markdown 报告，按类别分组带分数，末尾固定写明"分数只是候选排序"。

UI 在「设置 → 逆向分析 → 会员入口」页签：路径 + 包名 + 扫描/生成 hook/导出报告，结果按分数排序展示。

**分数不是结论**：真伪要靠交叉引用与运行时 hook 验证，页面和报告里都写死了这句。

### 2. 网关按通道分桶记账

分流之后只有一个总量说明不了什么。现在 `stats` 增加 `channels`：每条通道的请求数、prompt/completion/total tokens，
`/health` 能直接看出"中转站 A 用了多少"。清零同时清空分桶。

### 3. 通道连通性测试

AI 设置页通道卡片新增「测试当前通道」：发一条 `max_tokens = 1` 的真实对话请求，回报延迟与错误。

为什么不用 `/models` 测：很多中转站的模型列表接口免鉴权或有缓存，测出来"通"，但实际对话仍会
401（key 错）/ 404（模型名错）/ 429（欠费限流）。错误信息会带上 HTTP 码与上游 message，并按码给一句人话提示。

### 4. 验证

新增 11 条单测：token 拆分、`payload` 不误命中 `pay`、跨组命中、smali 类型转换（对象/原始类型/数组/多维）、
hook 脚本（含目标、无模板残留、只取方法、遵守上限）、报告（分组、免责声明）。测试总数 536。

---

> 本文件只保留最近 6 个版本的说明（GitHub Release 正文有 125000 字符上限）；
> 更早版本的完整记录见 Releases 历史。
