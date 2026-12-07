## 塔菲逆核 v1.8.15 —— 三个真 bug、任务记忆、会话管理、全仓规范清理

### 修掉三个「写了但没接线」的真 bug

- **设置里禁用的工具从来没生效**：`disabledTools` 只在设置页读写，MCP 服务端从不过滤。
  现在 `tools/list` 不再广告被禁工具、`callTool` 直接拒绝（`TOOL_DISABLED`），
  工具缓存 key 也带上禁用清单（改了立刻失效，不用重启服务）。客户端缓存旧列表也绕不过。
- **Bore 隧道的「连接总超时」从未启动**：`startConnectTimeoutChecker` 定义完整但没有任何调用点，
  TCP 连上而服务器不回 Hello 时只能靠 10s 握手超时兜底。现在 connect 时启动（60s 总超时）、
  握手成功/停止时取消，重复 connect 先取消上一轮。
- **换文件后「根展开」静默出空图**：调用图的根函数名是 `rememberSaveable`（不按工作区分桶），
  切到新 SO 后仍拿旧函数名去解析。现在按 workspaceId 分桶。

### 任务：记住上次停在哪，一处可复制路径

- `TaskRecord.lastView`：进分析页切视图时记录（只在变化时写盘，不频繁 IO），
  「继续分析」直接回到上次的视图，不用每次从头点导航。
- 任务卡新增「上次 函数/伪C/CFG…」标签（复用导航短名，中英一致）。
- 任务卡新增「复制主文件路径」按钮——「继续」打不开时第一件事就是核对记录的路径。

### AI 对话：会话重命名 / 置顶 / 删除

- 每个会话行右侧 ⋯ 菜单：置顶（列表最前，不受时间影响）、重命名（对话框，80 字上限）、删除。
- 会话模型新增 `pinned` 字段（落盘兼容旧文件，缺省 false）；列表排序 = 置顶优先 → 更新时间。

### MCP 最近调用：看得到参数，也看得到错误全文

- 记录里新增「参数摘要」：`键=值` 一行，值截断 60 字，`key/token/secret/password/auth/cookie`
  等键一律打码（新增 `ArgSummary`，纯逻辑 + 6 条单测）。
- 统计页最近调用点任意一行 → 详情对话框：时间、耗时、结果、完整参数、完整错误，并可一键复制成
  可粘贴的排障文本。
- 口径修正：列表实际是「新 → 旧」，标题原来写成「旧 → 新」；「工具 N」改为「调用过的工具」
  （原来容易被读成工具总数）。

### 搜索：地址直达、去重、上限说明

- 搜索结果本身是地址时，点击直接进「地址查看器」（原来会当成函数名打开，必然为空）。
- 关键词形如地址（`0x…` 或含 a-f 的 hex）时，结果区上方给一条「去地址查看器」直达按钮。
- 「全部」搜索合并结果按 key 去重（symtab/dynsym 同名符号会重复）。
- 口径：每个类型只扫描前 3000 条，触顶时明确提示「结果可能不完整，可改用具体类型」，
  不让「搜不到」被误解成「不存在」。

### 空态统一

- `EmptyState` 支持自定义内容（`content` 槽）：AI 对话空态保留建议卡片、换成统一图形+标题+说明。
- 任务页空态从手绘 📭 改成 `EmptyState`（带「去分析页选文件」主操作）。
- 分析页「结果」空态从一行居中文字改成 `AnalysisEmptyState`。

### 代码规范（低风险项全量清理）

- 清理 **64 个文件、253 条未使用 import**（AnalyzeTab 31 条、MainActivity 45 条最多，
  都是历史重构后遗留的）。
- 删除 **12 个零引用私有函数**（ElfAudit.u16/u64、NativeProfile.cstr/sectionBytes、
  ArchiveTools.formatName/readZipEntryCapped、ElfOverviewBuilder.recommendItem 等）
  与 2 个死 API（`ApkMcpBridge.addStateListener/notifyStateListeners`、`McpHttpServer.sseHello`）。
- 消除同名歧义：AnalysisWorkspace 的 `copyToClipboard(context, text, zh)` 与
  GraphicKit 的 `copyToClipboard(context, text, label)` 同名不同义，前者改名 `copyWithToast`（65 处调用）。
- 24 个文件剔除行尾空白、补齐文件末尾换行；统计页 import 按字母序整理。
- 空态指引口径统一：中文从「点顶部『选文件』按钮」（实际在侧栏）改为「点左上角 ≡ 打开侧栏，点『选文件』」，
  英文统一 "Open the ≡ rail (top-left) and tap Pick file"。
- 沙箱看门狗轮询从 `Thread.sleep` 改 `delay`（不再占用 Dispatchers.IO 线程）。

### 新增单测

- `ArgSummaryTest`：敏感键打码、大小写、长值截断、换行压平、总长上限。
- `AnalysisDescribeTest`：概览中英文字段、可选字段省略、`describeJson` 路由、`fieldLabelCh` 映射。

### 最近调用可跨重启追溯

- `toolstats.json` 现在连同最近 20 条调用一起落盘（工具名、耗时、参数摘要、错误），
  进程重启后统计页仍能回答「昨天那次为什么失败」；聚合统计口径不变（`/health` 与
  `taffy_meta_info(action=stats)` 的输出结构不动）。

### 再清 300 行死代码

- `AnalyzeController.kt` 删 4 个零引用入口（354 → 204 行）：
  `launchSoScan` / `launchBasicAnalysis` / `launchBasicAnalysisFromApk` / `openSoAndAnalyze`。
- `AnalyzeDataAdapter.kt` 删 5 个（336 → 188 行）：
  `restoreDeepReport` / `analyzeApkForUi` / `copyUriToCacheFile` / `extractSoFromApkEntry` /
  私有 `readApkBytes`（后三者的调用链只通向前两者）。删除前已核对这些符号在 UI 与单测里均零引用。

## 塔菲逆核 v1.8.14 —— 分析页拆分 / 搜索「全部」/ 最近调用记录 / 任务一键清理

### 分析页拆出 400 行纯逻辑，解除行数瓶颈

AnalysisWorkspace 长期贴着架构门禁的 13823 行上限（余量只剩 6 行），任何新功能都塞不进去。
本轮把「JSON → 人话」描述器（`describeJson` / `describeOverview` / `overviewExtrasText` /
`fieldLabelCh` / `fmtBytes` 等约 400 行纯字符串处理）迁到 **AnalysisDescribe.kt**，
主文件降到 13480 行左右，余量恢复到 300+ 行。

### 搜索：新增「全部」

原来必须先把搜索类型选对（代码 / 符号名 / 立即数 / 类名 / 引用字符串 / 引用常量 /
引用全局变量 / 引用函数），选错就是 0 结果。现在多了 **「全部」**：一次并行搜
函数名 / 符号名 / 字符串内容，结果按来源打标（函数 · 符号 · 字符串），点进去直接跳到对应位置。

### 设置 → 运行统计：最近调用记录

聚合统计只能回答「哪个工具慢」，回答不了「我刚才那次为什么失败」。`ToolStats` 现在带
**40 条环形缓冲**，记录时间、工具名、耗时、参数键、错误信息；统计页展示最近 12 条（✓/✗ 分色）。

### 任务：一键清理历史

任务页顶栏新增「清理历史」：只删已完成任务的记录，进行中的保留、原文件不动。
清理时同步清掉指向已删记录的 `currentTaskId`（否则「继续」会指到不存在的记录）。

### 列表长按复制

符号 / 导入 / 字符串 / 重定位 / 依赖库（共用 `AnalysisCardList`）支持长按直接复制「地址 + 名称/内容」，
不用点进详情页。

### 一个「假按钮」修复

AI 对话空态的建议卡片一直只画了样子、没有点击（看着像按钮，点了没反应）。现在点一下直接发出该问题。

## 塔菲逆核 v1.8.13 —— 工具页「常用」区 / AI 上下文预算 / 导出真的落文件

### 工具清单：先告诉用户「该点哪个」

167 个工具按分类铺开，新用户第一屏看到的是分类顺序，不是优先级。现在顶部多一行
**「常用」横滑 chip**（打开文件 / ELF 分析 / 反编译 / 字符串 / 交叉引用 / 一键脱壳 / APK 签名 / 日志），
点一下直接进工具详情；按分类筛选时不重复出现（避免同类工具出现两遍）。

### AI 对话：按字符预算截上下文，且不再从 assistant 中间截断

原来只带「最近 30 条」：30 条长消息照样能上万 token，而且可能恰好从 assistant 消息开头截断——
部分上游（Anthropic）要求首条必须是 user，整轮直接 400。现在：

- 按 **24k 字符**预算从最近往前取（约 6~8k token）；
- 向前**对齐到轮次开头**，保证第一条是 user；
- 被省略时在列表顶部提示「已省略较早的 N 条对话（上下文预算）」，模型"没看到"这件事不再隐形。

### 函数列表：导出真的落文件，长按直接复制

导出按钮图标是 Save，行为却是复制到剪贴板——列表一大就截断，和图标语义也不符。
现在写入导出目录并 Toast 文件名。列表行支持**长按复制「地址 + 名称」**，不必点进详情页再复制。

### 空态基座

新增统一 `EmptyState`（图形 + 标题 + 说明 + 可选主操作），工具列表的「无匹配」处率先接入。
组件默认只占满宽度（整屏空态由调用方传 `fillMaxSize`），避免放进 `LazyColumn` 时踩「无界高度」。

### 两处核对结论，本轮未改动

- 工具分类图标与配色（`mcpCategoryIcon` / `mcpCategoryTint`）上一版已具备，核对后没有重复实现；
- `settingsIndex` 搜索索引已在上版补到 44/44。

## 塔菲逆核 v1.8.12 —— 死代码清算 + 可达性审计：三个「有功能没入口」补上

本版做的是「把已经写好、但用户点不到的东西接回界面」，以及一次全量的入口/状态审计。

### 服务配置页：三种客户端接入方式（原来只有一种）

「访问入口」卡里此前只展示 NPX 配置，而 `clientConfigUvx()`（uvx + mcp-proxy）与
`clientConfigDirect()`（直连 HTTP + Bearer）早就写好、**从没被调用过**。现在：

- 一行 **NPX / UVX / 直连** 三个可选方式，切换即换下方完整 JSON；
- 右侧复制按钮直接复制当前方式（含 token 的处理与端到端一致）；
- 新增「导出 stdio 桥脚本」：只支持 stdio 的桌面宿主（Claude Desktop 等）拿到
  `stdio_bridge.py` 的落地路径，不用再去翻应用目录（该导出函数同样是写了没接线的）。

### 两个页面「有渲染、有标题、有图标，就是没有入口」

- **加密 DEX 扫描**（一键脱壳链 dump → 解密 → 修头 → 校验，以及 XOR 扫描）：补进「逆向分析」组；
- **MCP 客户端**（管理外部 MCP 端点、列出并调用它的工具）：补进「服务与连接」组。

顺带把设置搜索索引从 40 项补到 **44/44 全覆盖**：此前「开发环境」「隧道稳定性」
「加密 DEX 扫描」「MCP 客户端」搜不到（索引是手写列表，新增页面时容易漏）。

### 首页「最近」：点一下就继续

原来点最近卡片只是跳到任务页，还要再点一次「继续」。现在点卡片直接恢复工作区并进分析页；
恢复期间卡片显示「打开中…」并禁用连点（避免排队打开多个工作区）；「全部任务」仍在标题右侧。
继续任务的逻辑在任务页与首页共用一份，失败（文件没了 / URI 授权过期）照旧弹窗说明。

### 状态残留：换目标后还显示上一个对象的弹窗/搜索词

- 尾跳调用点弹窗：换函数或换工作区时 `open` / `loading` 不重置，会对着新目标的空列表弹旧对话框；
- 调用图节点 CFG 弹窗与画布内搜索词：换工作区后残留，弹窗还会拿「新 ws + 旧 VA」去请求（结果恒为空）。

### 死代码清算

按「顶层符号零引用」全量扫描后删除（每处都先确认文件内没有其它符号引用）：

- 两个整文件：`DexIndexView.kt`（旧 DEX 索引页，实际入口早已换成 `DexWorkbenchView`）、
  `SettingsPythonPage.kt`（编辑器独立后废弃）；
- 9 处函数：`rzInvalidateCommandCache`（功能被 `releaseRizinSharedAnalysis` 完整覆盖）、
  `SettingsToggleRow`、`IndexedBadge`、`ItemEntry`、`MonoScreen`、`permChars`、
  `typedSingleChar`（CM6 编辑器后输入事件在 JS 侧）、`parsePdfjInsns`、`isKeepAliveReady`、
  `appleLightColors` / `appleSuccess` / `appleError` / `appleWarning`。

（`isRzReadOnlyCommand` / `mutatesRzAnalysis` 扫描时看似无调用，实际被 `RzCommandClassTest`
单测引用，已保留；这里也记一笔：零引用扫描必须连 `app/src/test` 一起扫，否则会把被测 API 误判成死代码。）

（`AnalyzeController` / `AnalyzeDataAdapter` 里还有一组约 300 行的「上一代基础分析流程」无引用，
但它与 `openSoForUi` / `analyzeWorkspaceForUi` 连锁，先单独列出待确认是「恢复入口」还是「删除」，
本版不动，避免删掉将来要用的能力。）

## 塔菲逆核 v1.8.11 —— 界面骨架第二批：设置可折叠 / 底栏 6→5 / 深色描边

### 设置根页：分组可折叠

根页 7 组（服务与连接 / 逆向分析 / 编辑与产物 / 开发环境 / 权限与应用 / 诊断 / 关于）现在可以按组收起：
默认全展开（折叠是「主动收起」的能力，不隐藏信息），点分组标题右端的箭头切换，状态按分组标题
存活（滚动回收后仍保持）。搜索入口本来就在最上面，未改动。

### 底栏 6 → 5：任务并入首页

M3 的底部导航建议 3–5 项。原先「首页」和「任务」两个 tab 信息高度重叠（任务就是「围绕主文件的分析记录」），
现在：

- 「任务」不再是独立 tab，改为首页「最近」列表的展开页；
- 进任务页时底栏/宽屏侧栏高亮「首页」，不会出现「没有任何一项选中」的空档；
- 任务页顶栏给返回，**返回目标跟随来源**：从首页进回首页，从分析页的「任务」小条进回分析页
  （原来一律回首页，会把分析现场一起丢掉）；系统返回键同样处理。

### 深色主题：1dp 描边看得见了

这套界面的骨架是 1dp 描边（卡片/输入框/分割线全靠它分界），但深色下描边对背景只有 1.55~1.70。

- `outlineVariant` 对背景：深色 1.55~1.70 → **2.00~2.29**；浅色同步加深；
- `outline` 对 `surfaceVariant`：深色 1.90 → **2.42**；
- 顺带修一个配置 bug：**高对比度开关原来对 `outlineVariant` 完全不生效**（直接抄普通值），
  开关只改了文字色。现在高对比度下描边整体加强。

### 分析页外壳（核对结论，未改动）

分析页顶栏与侧栏此前已对齐：顶栏自绘但尺寸严格是 M3 TopAppBar 的 64dp + titleMedium 16sp 常规字重，
侧栏就是 M3 `NavigationRail` + `NavigationRailItem`（默认 secondaryContainer 选中态，与底栏一致）。
换成组件容器要连带改 25 处缩进、且撞文件行数基线，收益为零，因此保持原样。

### 同步上游

SOMCP 仍为 v1.0.23（无代码变更）；太墟 12-04 的两个提交仍是 Bot 群聊/赛博工作室界面，塔菲没有对应模块。

## 塔菲逆核 v1.8.10 —— 界面骨架：首页「主操作优先」+ 顶栏/导航统一

### 首页信息架构重排

原来首页从上到下是：大状态卡（~110dp）→ 8 个 2 列大卡（~300dp）→ 服务卡 → 最后才是
「进入分析台 / AI 对话」。**主操作在首屏最底部**，要滑过 600dp 以上才看得到。

现在是：

1. 顶栏（统一 `ScreenHeader`，56dp）：标题 + **引擎状态压成一行副标题**（运行中 · 端口 / 未启动）；
2. **两张操作卡并排**：分析文件（primaryContainer 软底，主任务）/ AI 对话（中性底 + tertiary 图标）；
3. 引擎卡（端点复制、工作目录、启停）；
4. **「最近」横滑**：最近 6 条任务（状态点 + 名称 + 相对时间），点击进任务页 —— 首页原来没有任何
   「接着上次」的入口，只能先去任务页找；
5. 工具宫格；
6. 服务（隧道 / 工作目录 / APK 桥接 / 后台保活）。

### 工具入口：2 列大卡 → 4 列图标宫格

8 个入口曾经为了「每个入口更有分量」从宫格改成 2 列大卡，代价是吃掉 300dp+。
现在主次由首屏分区解决（主操作在最上），工具宫格退回 4 列，高度从 2×72dp 起，省约 170dp。

### 顶栏与导航统一

- 首页原来自己写了一份 `TopAppBar`，和任务页/对话页字号、副标题位置都不一致 —— 统一走 `ScreenHeader`；
- **任务页**：页内 22sp 大标题 + 计数胶囊 → `ScreenHeader`（副标题 + trailing 计数），标题吸顶不随列表滚走；
- 宽屏（横屏 / 平板）**左侧导航栏漏了「AI 对话」** —— 手机底栏有、侧栏没有，只能绕回首页进入；
  补齐条目，并把选中态与底栏统一（`secondaryContainer` 指示器）。

### 本轮附带修的两个「点了没反应」缺陷

- **首页「最近」点了没反应**：`onNavigate` 原本是 if/else 链，只写了「分析 / AI / 首页 / 设置」四个分支，
  任务与编辑器落到「什么都不做」。改成 `when`：Home 走工具清单/日志的特殊逻辑，其余 tab 直接切。
- **「隧道稳定性」页面永远点不到**：它有渲染分支、标题、图标，但全仓没有任何一处把 `settingsDest` 指过去。
  隧道页新增入口行（连接成功率 · 重连次数 · 最近下线原因），由设置 hub 传入 `onOpenStats`。

### 同步上游

SOMCP 仍为 v1.0.23（无代码变更）；太墟 12-04 的两个提交仍是 Bot 群聊/赛博工作室界面，塔菲没有对应模块。

## 塔菲逆核 v1.8.9 —— 剔掉误打包的 39 MB iOS sysroot

v1.8.8 把依赖解析改成「镜像优先」后，unidbg 那套坐标里多出一个带 **iOS sysroot** 的传递 artifact，
`ios/7.1/**`、`ios/override/**` 共 270 个文件（约 39 MB）被原样打进 APK：
arm64 包从 237 MB 涨到 277 MB，其余三个 ABI 同幅增长，而塔菲只做 Android 侧模拟，这些 dylib/icu 数据永远用不到。

- `packaging.resources.excludes` 新增 `ios/**`；
- 四个 ABI 的 APK 体积回到 v1.8.7 水平，功能不受影响。

## 塔菲逆核 v1.8.8 —— 性能与负载专项：渲染热路径、常驻轮询、崩溃通知

同步上游：SOMCP 仍停在 v1.0.23（其后只有 README / ktlint 门 / license 头）；太墟 12-04 的两个提交
（`bc3bbf59` 精简 Bot 顶栏 / `f58e9bfd` 2.5D 赛博工作室与连接器中心）都是塔菲没有的 Bot 模块，本轮无可搬内容。

### 渲染热路径：正则只编译一次

反汇编与伪 C 的逐行/逐 token 分色里，原来每个 token 都现场 `Regex("...")`：一屏 200 条指令 × 每行 8 个
token，等于每帧上千次正则构造（每次都要分配 Pattern、走一遍解析）。现在统一收进 `CodeRe`
常量集合（25 条正则，逐条与原内联字面量做过字符级比对）：

- 指令分色（助记符 / 寄存器 / 立即数 / 地址）、`DisasmLine` 与 `disasmInstrAnnotated` 两处
- hexdump 行三段切分与偏移判定、地址前缀剥离、`0x1234: insn` 拆分、字节列识别
- 伪 C 逐行分色的长 token 正则（字符串/字符字面量/0x 常量/数字/标识符）
- 操作数说明（w/x 通用寄存器、wzr/xzr、lr、fp、pc、SIMD、寄存器列表、十进制常量）
- CFG 节点 body 地址清理、`label_xxxx:` 块标签、`sub_xxxx` 符号剥离判定

### 常驻轮询：后台与息屏不再空转

- **日志页**：`while(true){delay(200)}` 的 5Hz 常驻定时器换成「写入去抖」——没有新日志就零唤醒，
  200ms 内的连续写入合并成一帧；应用退到后台不再刷新列表，回前台自动补一帧。
- **隧道页**：状态 3s 轮询、运行日志 1s 轮询都加前台门控（隧道本身由前台服务维持，界面在后台读它没有意义）。
- **启动完整性校验**：3s 轮询加前台门控（结果只用于启动态与常驻警示）。

### bug 修复

- **日志按级别过滤**：改字符级解析（`AppLog` 提供公共 `appLogLevelChar`，Logcat 页删掉私有实现）。
  旧实现用 `" E " in line` 判定，消息正文里恰好出现「 E 」的行会被当成错误级；同时 F（assert）级被漏掉。
  按 `split(" ")[2]` 取到 tag 首字母的老坑也一并由单测固化（新增 `AppLogLineTest`，6 个用例）。
- **崩溃通知刷屏**：崩溃循环时几秒内会匹配到几十行，旧实现每行都用 `now % 100000` 当通知 id
  并重新建一次通知渠道 —— 通知栏被「检测到崩溃」刷爆、横幅反复打断。改为固定 id（覆盖不堆积）
  + 15s 节流 + 渠道只建一次，同时复用顶层 `CRASH_KEYS` 不再每行现拼列表。
- **AI 对话**：新增「上次会话」记忆 —— 进程被杀后重进直接接着看上次那条对话；
  切到历史会话 / 新建对话时同步指针（原来切了历史、重启会回到旧会话；新建后重启会换成上一条）。
- **AI 对话**：流式生成时自动跟随改用「最后一条消息的实际字符数」做 key
  （原来用 parts 个数，纯文本流式时永远不变，长回复不会跟随）。

### 构建可靠性

GitHub runner 直连 `repo.maven.apache.org` 会 DNS/连接失败（本轮连续两轮在「运行单元测试」
下载 kotlin-build-statistics 时整次构建判死）。依赖解析改为**镜像优先、官方兜底**
（jitpack 仍最前，`com.github.*` 只有它有）；插件解析保持官方优先（镜像会让 KSP 的插件标记解析失败）。
镜像优先后又暴露出 `com.github.zhkl0228.unidbg:*` 与本地 patched jar 的重复类问题，
已按真实组坐标全局 exclude（api / android / unicorn2 / unidbg）。

## 塔菲逆核 v1.8.7 —— 新增「AI 对话」页：底部导航直达，不依赖 MCP 服务

同步上游：SOMCP 仍是 v1.0.23（之后只有 README / ktlint 门 / license 头）；太墟 12-04 的两个提交
（`bc3bbf59` / `f58e9bfd`）都是 Bot 群聊与 2.5D 赛博工作室界面，塔菲没有对应模块，本轮无可搬内容。

### 新能力：AI 对话页

之前塔菲的 AI 只有「针对某个文件的深度分析」——要先进分析台、选中 SO、还要先开 MCP 服务，
**没有一个能直接打字聊天的页面**。这一版补上：

- **入口**：底部导航新增「AI」页签；首页也放了一张「AI 对话」卡片直达（底部 tab 只有两个字，
  首页卡片更容易被找到）。
- **多会话**：对话自动落盘到 `filesDir/ai-chats/`（最多 80 条、单文件 8 MB 上限、原子写），
  历史列表可打开 / 删除 / 清空全部，标题按首条消息推导（不再全是「新对话」）。
- **底层复用同一个引擎**：`RikkaAgentEngine` 的 OpenAI / Anthropic / Gemini 三种流式协议、
  多通道故障转移、自定义请求头与自定义 body 全部生效；这一页是「单轮、不带工具」的普通聊天。
- **不依赖 MCP 服务**：只要在「设置 → AI 深度分析」里配好端点 / API Key / 模型就能聊。
  要带工具的分析仍然走深度分析页（那套必须开 MCP）。
- **流式输出 60 ms 合批**：每条 SSE delta 都写一次 Compose state 会让长回复越写越卡；
  现在按帧合并，停止按钮直接取消协程、保留已生成的部分。
- **切走不中断**：对话状态放在进程内 `ChatMemory`，切到别的 tab 再回来，正在生成的回复还在继续。
- **系统提示词分场景**：用户在设置里改过 `aiSystemPrompt` 就原样使用；没改过（还是「深度分析、
  必须调用 MCP 工具」那条默认 prompt）时改用聊天专用提示词 —— 否则普通对话里模型会输出
  它根本没有的 tool_call。

### 架构

- AI 引擎工厂下沉到 `core/AiEngineFactory`（OkHttp client / 自定义头 / 自定义 body / 故障转移探测），
  `AgentKernel.engine()` 改为委托它。UI 层不再 import `mcp.agent`，否则
  `com.soreverse.mcp -> mcp.agent -> core -> com.soreverse.mcp` 会成环，架构门禁直接判 ERROR。

### 单测

- `AiChatStore.deriveTitle`：首行推导、超长截断、全空白回落。

## 塔菲逆核 v1.8.6 —— 后台不再空转：轮询门控 / 内存紧张回收 / 统计移出主线程

同步上游：SOMCP 仍是 v1.0.23（其后只有 README、ktlint 门、license 头）；太墟 v1.16.0 之后新增的
`bc3bbf59` / `f58e9bfd` 全部是 Bot 群聊与 2.5D 赛博工作室的界面，塔菲没有对应模块，本轮无可搬内容。

### 背景耗电与内存

- **后台轮询门控**：「隧道统计」页的 2 秒轮询原来没有前台判定 —— 按 Home 键进后台、锁屏后组合不会
  销毁，于是它一直在摸隧道状态与 SharedPreferences。现在和首页一样用宿主 Lifecycle 判定，
  `ON_STOP` 立即停、回前台立刻刷一次。判断函数从首页私有提升到 `UiComponents` 共用，避免各写一份。
- **系统说内存不够时主动让出缓存**：`Application.onTrimMemory` 在收到 `TRIM_MEMORY_BACKGROUND`
  及以上（进程已进后台且系统吃紧）时，释放可重建的分析缓存（共享 RzCore、命令缓存、整份 SO 的
  解析数据）。这类数据在后台没有任何用处，却占着几十 MB —— 低端机上就是被 LMK 杀掉的导火索。
  三点约束：前台操作中途不碰（否则下次点击要等重建）、MCP 前台服务在跑时不碰（它还在对外提供工具）、
  30 秒内只做一次（系统会连着投 40/60/80 三档）。

### 主线程

- **临时工作区页不再在组合里 walk 整个目录**：占用统计要遍历 `jadx-out` / `apkeditor-out`
  这类动辄几万文件的目录，旧实现写在组合里同步执行，临时目录一大，打开页面就是一次明显卡顿。
  现在改到 IO 线程算、页面显示「正在统计占用…」，顺带把 `<1 MB` 的显示从 `0 MB` 修正为 `KB`。
- **Python 补全一次取全文**：`liveText()` 是 `editor.text.toString()`，每调一次就是一份完整拷贝。
  补全路径（每次打字停顿都跑）原来连取 4 次，现在取一次复用；发给 LSP / jedi 的也是同一份文本。

### 修复

- **应用日志「按级别过滤」取错 token**：`AppLog` 的行格式是 `HH:mm:ss.SSS L tag: msg`（时间只占一个
  token），级别在**第 2 个** token；旧实现取 `split(" ")[2]`，那是 tag 的首字符 —— 勾掉 `I`
  会隐藏所有 tag 以 `I` 开头的日志。修好后按级别过滤才真的按级别过滤。

## 塔菲逆核 v1.8.5 —— 同步太墟 v1.16.0：流式脱敏 / 网络封锁监视 / 日志热路径降载

同步上游：SOMCP 最新仍是 v1.0.23，之后 main 只有 README、ktlint 门与 license 头改动，无代码可同步；
太墟 v1.16.0 的 83 个文件改动几乎全在 `harness/*`（Anthropic / OpenAI Responses / ProviderTransport
等后端），与塔菲的引擎结构不同族，整体不搬。本轮只取 `core/common` 的净室工具类，并且每一件都接上了真实调用点。

### 新增能力

- **控制台输出与日志落盘脱敏**：新增 `core/common` 的 `StreamingSecretLineRedactor`（剥离 ANSI 控制序列、
  跟踪跨行 PEM 私钥块，最多 128 行防止畸形未闭合块吞掉诊断输出，含单测）与适配层
  `core/StreamingRedaction`。编辑器控制台、Logcat 保存的 `.log` 都会过一遍：`cat` 到 key 文件、
  日志里带 MCP access token / AI key 时，不再原样留在界面、截图与分享文件里。
- **`SecretRedactor` 拆出「仅凭据」档**：逐行输出不能套手机号规则——反汇编、hex dump、JSON 里到处是
  11 位数字串，会被误打成 `[PHONE_REDACTED]`。`redactCredentials` 只抹 PEM / Authorization / `key=value` /
  已知 key 前缀（`sk-`、`ghp_`、`AIza` 等）/ URL 凭据 / JWT；整段文本仍走原 `redact`（含手机号与家目录）。
- **网络封锁监视**（`core/NetworkPolicyMonitor`）：国产 ROM 在后台用 UID 防火墙掐掉本应用数据连接时，
  MCP 服务、AI 通道、隧道表现成「服务在跑、端口能连、一律超时」，日志里什么都看不到。现在启动时写一行
  策略快照（电池优化豁免 / 省流量状态 / 通知开关），之后只在封锁状态翻转时写日志
  （`onBlockedStatusChanged` 是 API 29 起的回调，低版本只在 Q+ 才注册，不做无意义的空转）。

### 大幅减少负载

- **`AppLog` 派发合批**：非主线程日志原来每条一次 `handler.post`——native 引擎、MCP 请求、工作区扫描
  这类重日志等于成百上千次跨线程调度，每条都要回主线程跑监听者（通常还写 Compose state 触发重组）。
  现在先攒批、一次 post 派发一批；没有监听者时的包级广播兜底也节流到 500 ms 一条（完整历史仍可用
  `snapshot()` 取），不再每条日志过一次 ActivityManager。
- **Logcat 页过滤倒序限量**：可见日志原来「过滤全部 2000 行 → 生成整表 → `takeLast(300)`」，
  现在从尾部倒扫、凑够 300 条即停；应用日志同理（最多 500 条）。无过滤时的工作量降到原来的 1/7。
- **Logcat 页去掉三处逐行分配**：`isCrashStart` 原来每行 `uppercase()` 复制整行（2000 行 = 2000 份副本），
  改为关键字表 + `ignoreCase`；应用日志的级别判断原来每行 `split(" ")`（2000 行 ≈ 1.2 万个临时字符串），
  改成字符级扫描；应用日志缓冲区溢出时不再逐行计 state。
- **编辑器控制台输出**：`appendOut` 原来是 `(output + s).takeLast(20000)`——shell 输出可达数 MiB，
  每条输出两次大拷贝。现在先截断再拼接，单次 ≤2 万字符分配；脱敏加了一层关键字粗筛，避免对每块
  REPL 输出跑十几条正则；Python REPL 的输出泵统一走同一个入口（顺带获得截断与脱敏）。

### 说明

- 太墟 `core/common` 的 `ArrivalCopySlots` / `AttachmentSelectionBudget`（聊天附件落盘槽位与选择预算）
  依赖塔菲没有的附件选择流程、`StorageManager` 大改依赖太墟运行时（RuntimePathManager / PRoot / Koin），
  `QuickNewChatTileService` 是桌面快捷方式入口——本轮都没有消费者，不做「搬进来放着」的空移植。

## 塔菲逆核 v1.8.4 —— 性能与负载（AI 流式 / 编排 / 故障转移 / 编辑器补全）

这一版只做「更快、更省」和几处真 bug，没有新功能。

### 大幅降低负载

- **AI 流式输出不再越写越卡**：原来每来一条 SSE delta 就把整段已生成文本重新拼一遍——
  20 KB 的报告等于上千次全量字符串拷贝（O(n²)），下游还要每帧 join 全文、写 StateFlow、
  触发 Compose 重组。现在按 100 ms 合批、批内先把同类型增量折叠再并入累积文本，
  回调与重组次数降一个数量级；一轮结束时强制补最后一帧，界面照旧「逐字」出现。
- **多智能体编排的节点正文改 StringBuilder 缓冲**：原来每条 TextDelta 都
  `put("text", optString("text") + delta)`，同样是一次全量拷贝。现在只在 status 轮询与
  终态落盘时刷一次快照；取消/失败落盘的记录也照样带上已产出的正文。
- **故障转移不再白探**：只有一条通道时直接跳过探测——没有可切换的目标，探测纯属每 5 分钟
  多一次网络请求。重试时会强制重新挑通道（忽略成功缓存），429/5xx 之后有机会自动换线。
- **日志级别缓存**：`AppLog` 原来每条日志都 new 一次 `SettingsStore`（构造里还跑两项迁移检查）
  再读 prefs；现在级别只在变化时失效重读，日志量大时（native 引擎 / MCP 请求）省掉一大截。
- **SettingsStore 迁移进程内只跑一次**：全仓近百处 `new SettingsStore(...)` 不再重复读迁移标记。
- **主页轮询按前后台启停**：1 秒 / 2 秒的状态轮询在切后台、锁屏时停止空转，回前台立刻刷新。
- **崩溃分组正则预编译**：原来每个候选行现场编译 3 条正则，日志流每来一批就重算。
- **编辑器补全不再复制全文**：取词改为从光标向左逐字符扫描（旧实现每次 `substring(0, caret)`
  + 正则回溯，2 MB 文件就是每键一次 2 MB 分配）；JSON 键候选与标识符表一样只在文档变化时重算。

### 修复

- **探测异常路径漏连接**：`AiProbe` 的 `disconnect()` 原来只在成功路径执行，超时 / 连接被拒
  等异常路径会漏掉连接回收；通道挂掉后每次探测都留一条未释放的连接。改为 finally 释放。
- **保存 key 后不清故障转移缓存**：用户把 key 修好后，下一次请求仍可能按「上次自动切走的
  通道」继续用，最长 5 分钟不回自己选的通道。
- AI 设置页「通道故障转移」开关改用 prefs 作为唯一事实来源（rememberSaveable 会把旧值带回来显示），
  说明文案补上「多通道生效」。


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
