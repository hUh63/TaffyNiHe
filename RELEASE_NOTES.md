## 塔菲逆核 v1.8.75 —— Rust 第十二批（编辑器行级 diff）+ 虚拟屏第五轮审计 7 处 + MCP/核心层第二轮 11 处修复

### Rust 重构第十二批：`EditorDiffMarks.diff` → Rust `linediff`
- 新增 `rust/taffy_core/src/linediff.rs`：前缀/后缀裁剪 + 中段配对的启发式行级 diff（零分配切行，只产出命中行），
  +12 项 cargo test（共 **73** 项）；JNI `nativeLineDiff`（RustCore 共 **24** 个 native 符号，`VERSION = 7`）。
- 返回扁平 `[行号(1-based), 标记]` 对（0=新增 1=修改 2=删除，行号升序）；行数超过 `MAX_LINES` 返回 null → 走原 Kotlin 实现（结果同为空）。
  `EditorDiffMarks.diff` 优先走 Rust，原实现保留为 `diffSlow` fallback；编辑器每 400ms 调一次，旧实现每次 `split('\n')` 出两份上万元素
  的 `String` 数组（6000 行 ≈ 上万次对象分配）。
- 实测（x86_64）：5950 行（218 KiB）中段改 10 行 **0.16 ms**（同算法 JVM/Kotlin 0.69 ms，≈4.3×）；首尾各改一处、中段覆盖整篇的最坏情况 0.44 ms。
  400 组随机输入（改行/增行/删行/整段替换 + 行数上限）与 Kotlin 实现逐条一致。

### 虚拟屏第五轮审计：7 处修复
1. **`keepGoing` 轮间等待期状态仍是 `failed`（高）**：`attemptOnce` 单步失败即写 `status="failed"`，`NEXT_AFTER_FAIL` 时没复位 →
   轮间等待（默认 30s，最长 3600s）里 `running()==false`：`start()` 互斥闸门失效（可并发第二个脚本、旧脚本再也停不掉）、
   `isRunning()` 让 logcat 监听抢占触发、UI/`jobrun` 以为已结束。修复：进入轮间等待前复位 `status="running"`；`start()` 互斥改为看 `current != null`。
2. **`pruneRuns` 把 `.meta.json` 也当一次运行计数（中）**：每个 run 有 `.json`/`.md`/`.meta.json` 三份，`.meta.json` 也以 `.json` 结尾 →
   保留量砍半，且给它算 base 得到 `run-x.meta`、原 run 三个文件都删不掉。抽纯函数 `pruneBases(entries, max)` + 单测。
3. **`VirtualDisplayStream.cleanup()` 非原子（中）**：读线程 `finally` 的 `cleanup(true, sock)` 不在 `startLock` 内，身份判定通过与新 `start()`
   插队之间有空窗 → 旧流收尾把刚建立的新流整个清掉。整个函数进 `synchronized(startLock)`。
4. **页面与小窗回落共用 `"live"` md5 空间 + 固定 `live.png.tmp`（中）**：两者抢同一 `last-<d>-live.md5` → 随机丢帧；临时文件并发写互相截断。
   `liveFrame(..., md5Key)` 命名空间隔离（页面 `live` / 小窗 `livef`），落盘 `live-<key>.png`、临时文件名唯一。
5. **`repeat.count` 越界静默（中低）**：`coerceIn(0, 50)` 把 `-3` 变 0 步、`10000` 变 50 份且仍报 done → 改为越界即 `overflow=true`（`0` 仍允许）。
6. **失败现场截图复用默认 md5 空间（低）**：`withCrashShot` 用 `force=1` 刷 `last-<d>.md5` → 脚本下一步 `shot` / MCP `shot` 恒回 `UNCHANGED`。改 `md5Key="crash"`。
7. **设备侧 `wait`/`waitact`/`waitstable`/`record` 数字参数无非数字兜底（低）**：补 `case ''|*[!0-9]*)` 默认值；`record` 的 `BR` 加 500000 下限、`TL` 加 1 下限。

### MCP / 核心层第二轮审计：11 处修复
1. **工具线程池自死锁（高）**：`callToolWithPolicy` 的 worker 内又调它自己（`taffy_unified` / `taffy_meta_info action=batch`）→
   向同一池 `submit` 再 `future.get()`；池只保 core 线程（8）→ 8 个并发嵌套就让所有 core 线程阻塞在自己的嵌套任务上、整机卡到超时。
   已在工具 worker 线程上时直接同步执行（许可/统计语义一致）。
2. **本地 AI 网关缺 Host/Origin 闸门（中高）**：只绑 127.0.0.1 挡不住 DNS rebinding（浏览器同源 fetch 可读响应、烧用户自己的上游 key）。
   三条路由统一过 `hostTrusted`：Host 必须是 IP 字面量或 localhost，带 Origin/Referer 时必须同源，否则 403。
3. **`blockDestructiveTools` 被 action 网关绕过（中高）**：`ToolSafety` 只看工具名（`taffy_file` / `taffy_archive` 不含提示词）→
   `taffy_file(action=delete/write/...)` 全部放行。新增 `isDestructive(name, args)`（写语义 action 直接拦），`WRITE_HINTS` 补 `create/build/extract/pack`。
4. **`tools/list` 统一工具描述缓存撕裂（中）**：`unifiedCacheKey/Value` 两个 `@Volatile` 分开写 → 合并成 `Pair` 原子发布。
5. **`AgentRuntime.list()` 无锁读正在被写的 JSONObject（中）**：改为在 `synchronized(s)` 内克隆后再取值排序。
6. **`AgentOrchestrator.persistCancelled` 落盘的是全角色 plan（中）**：`roles=["code"]` 启动后取消 → resume 会把从未请求过的角色全跑一遍。
   `persistCancelled` 接受 `roles` / `plannedNodes`（start 传 roles，resume 传已解码的 plan）。
7. **`AgentOrchestrator` 的 `CONCURRENCY` 声明未生效（中低）**：同层就绪节点整批并发 → 用 `Channel(CONCURRENCY)` 许可池限流。
8. **`SubAgentRunner` 的 `TimeoutCancellationException` catch 不可达（低）**：它是 `CancellationException` 子类，排在其后 → 两处调换顺序。
9. **`String.take` 切开代理对（低）**：新增 `core/SafeTake.kt`（`safeTake`），`ArgSummary`（每次工具调用热路径）/ `AgentKernel` / `AgentOrchestrator` / `SubAgentRunner` / `McpHttpServer` 统一。
10. **JSON-RPC 通知判定 + 会话表（低）**：`isNotification` 改为只看 `!req.has("id")`（带 id 的 `notifications/*` 按规范必须回包）；
    只对 `initialize` 请求或已登记会话续期/回写 `Mcp-Session-Id`（旧实现每个 POST 都登记 → 512 条伪造 key 即可把真实 SSE 会话挤掉）。
11. **`taffy_script` 超时后 worker 仍在调用工具（低）**：`JsToolFunction.call` 与 `invokeTool` 入口检查 interrupt / deadline，到点抛 `ScriptTimeout`（不可被 JS catch）。
- 已核实非 bug：`taffy_so_open action=open_url` 的 `outputName` 在 `EngineRuntime.openUrl` 已做 basename 消毒（`substringAfterLast('/')` + `.so` 后缀），未加入 `PATH_KEYS`（避免无工作目录时误拦）。

### 测试与文档
- 新增 `SafeTakeTest`、`VirtualDisplayJobPruneTest`、`ToolSafetyTest`；扩充 `EditorDiffMarksTest`（删首行/尾随换行/多增行/emoji）、
  `VirtualDisplayScriptTest`（`count` 越界）、`AiGatewayTest`（Host/Origin 闸门 6 组）、`RustCoreTest`（`lineDiff` 回落契约）。
- `docs/rust-core.md`（19 个热路径 + linediff bench 行）、`docs/virtual-display.md`（v1.8.75 第五轮）、`rust/README.md`；
  `RELEASE_NOTES.md` 裁剪历史（保留最近 14 个版本，避免 release 正文超过 125k 上限）。

## 塔菲逆核 v1.8.74 —— Rust 第十一批（hex dump）+ 虚拟屏第四轮审计 11 处修复 + MCP/核心层安全与并发修复

### Rust 重构第十一批：`AnalysisWorkspace.hexDumpBytes` → `core/HexDump` + Rust `hexdump`
- 新增 `hexdump::format(bytes, base)`（+5 项 cargo test，共 **61** 项）+ JNI `nativeHexdump`（RustCore 共 **23** 个 native 符号，`VERSION = 6`）：
  `%08x` 偏移 + 16 字节 hex（第 8 字节后多空格）+ ASCII 列，与旧 Kotlin 输出逐字一致；空数组返回空串。
- 旧实现每字节一次 `String.format("%02x ")` + 每行一次 `"%08x".format`（4 KiB 就是 4000+ 次 Formatter 解析）。
  实测 64 KiB → 307 KiB 文本 **0.38 ms（798 MiB/s 输出）**。
- `hexDumpBytes` 从 `AnalysisWorkspace.kt` 挪到新文件 `core/HexDump.kt`（`internal object HexDump.text`，库不可用回落原实现），
  主文件 13761 → 13739 行（arch-baseline 更宽松）。

### 虚拟屏第四轮审计：11 处修复
1. **设备侧 png 兜底把旧帧当新帧无限重发（中高）**：`tryPng` 不清旧文件、不查 `screencap` 退出码 → 截屏失败时仍解出上一帧 PNG，`fails` 归零、
   以 maxFps 重发同一张过期画面（流看着健康实际冻结）。改为每轮先删旧文件、`exit == 0` 才解码。
2. **md5 去重缺「本进程首帧强制」（中）**：`last-<d>-<key>.md5` 跨进程保留，App 重启后页面（`ui` / `live`）首张若与上次末帧相同会恒回
   `UNCHANGED` → 页面永久空白。`shotSeen` 改为按命名空间的已见集合（`""` / `"ui"` / `"live"` 各自本进程第一次强制取图）。
3. **`ui_dump_disp` 兜底不校验屏归属（中）**：`--windows` 输出非 `<displays>` 包裹、或老系统回落主屏 dump 时，可能拿主屏 bounds 去点虚拟屏。
   现在只有 XML 自证 `<display id="$UD"` 才接受，否则 `UI_ERR=dump_unsupported`（工具报 `UI_DUMP_FAILED` + cause）。
4. **`readRemote` 的 `&& rm -f` 依据错误管道退出码（中）**：sh 管道取最后一个命令（base64 恒 0）→ dd 失败也照样删文件。
   改为全部块解码成功后再单独 `rm -f`。
5. **悬浮小窗暂停态仍注入点击（中低）**：`ScreenTouchListener.onTouch` 开头 `if (paused.get()) return false`。
6. **暂停态不检测虚拟屏已停（低）**：每 1.5s 看一次 `VirtualDisplay.status().running`，为 false 时 `stopSelf()`。
7. **`toggleMaximize` 还原无条件 `userResized=false`（低）**：改为记录 `userResizedBeforeMax`，还原时恢复（不再丢掉手动尺寸）。
8. **握手长度字符/字节口径不一致（低）**：设备侧 `take(200)` 是字符数（中文 3 字节 → 600B），App 侧按字节 256 判 `bad handshake` 直接断流。
   设备侧改按 UTF-8 字节截 ≤180（清竖线/换行），App 侧上限放宽到 1024。
9. **背压抖动漏回收位图（低）**：`latest.set` 被替换的未消费帧从不 recycle（≈2.6MB/帧）；改 `getAndSet` 后回收旧图。
10. **`VirtualDisplayStream.start()` 无条件 `stop()` 的 owner TOCTOU（低）**：持 `startLock` 复核当前 owner，别人在推流时返回 false（`owned_by_other`）走回落。
11. **`waittext` 的 NTH 未 clamp 到 ≥1（低）**：`nth=0` 让 `ui_find` 恒空、白跑满超时；补 `[ "$NTH" -lt 1 ] && NTH=1`。

### MCP 服务端 + 核心层审计修复
1. **子代理工具调用绕过 `ToolPolicy` 与 `HeavyGate`（高）**：`AgentKernel.catalogTools` 直接 `handler.handle` —— 禁用工具/破坏性拦截/限频/`SelfArtifactGuard`/
   `WorkspacePolicy` 全部不生效，heavy 工具也不排队。现改为先 `ToolPolicy.precheck(..., "agent")`，再对 `ToolCatalog.heavyNames` 走 `HeavyGate.acquire/release`。
2. **工作区路径策略两类绕过（高）**：`validateContainer` 只校验字符串、不校验数组里的字符串元素；`PATH_KEYS` 缺 `leftDir/rightDir/baseDir/files`。
   已补（数组型路径键逐元素校验；四个键登记）。
3. **batch 响应超限被 `take(cap)` 截成非法 JSON（中）**：`capResponseSize` 对 JSON 数组逐项换成落盘摘要信封（保持数组形状），不再截断原文。
4. **JSON-RPC batch 无条数上限（中）**：`MAX_BATCH_ENTRIES = 64`，超出回 `-32600`。
5. **`HeavyGate` 换闸与 `tryAcquire` 竞态导致许可膨胀（中）**：取许可 + 登记租约进同一把锁；`acquire` 改为循环核对闸实例（换过就归还旧许可重试）；
   `release` 与看门狗回收同锁内更新并 `applyPendingPermitsLocked`。
6. **`tools/list` 缓存双 volatile 撕裂（中）**：`toolsCacheKey/Value` 合并为单个 `@Volatile Pair` 原子发布。
7. **`AgentRuntime.jobs` 写入竞态（中）**：协程秒失败时 `finally` 已 remove，随后 `jobs[runId] = job` 又把已完成 Job 写回 → 永久「进行中」。
   写入后 `if (job.isCompleted) jobs.remove(runId, job)`（start / resume 两处）。
8. **`toolResultLimit` 默认 0 让压缩失效（中）**：`toolResultMaxChars` 默认 0 时回退到内置默认 **60 000** 字符，再按预算比例收紧。
9. **截断点切出孤立代理对（低）**：新增 `safeTake`，预览与兜底截断统一使用。
10. **`fullToolCount` 与 `tools/list` 口径不一致（低）**：`advertisesFullCatalog()` 计入「虚拟屏总开关关闭时 taffy_vdisplay 被额外隐藏」。
11. **`loadRun` runId 可 `..` 越界（低）**：runId 白名单（字母数字与 `-`/`_`）+ canonical 前缀校验。

### 测试
- Rust：`hexdump` 5 项 → cargo test **61** 项；bench 新增 hexdump 行。
- Kotlin：新增 `HexDumpTest`（4 条，与 Rust 期望值逐字一致）；`RustCoreTest` 补 `hexdump` 回落契约；
  `WorkspacePolicyPathKeysTest` 补 4 个新键；`AgentBudgetTest` 改为 `zeroOrNegativeBaseFallsBackToDefaultLimit`（默认 60_000 × 预算比例）。

## 塔菲逆核 v1.8.73 —— Rust 第十批（JSON 校验+美化）+ 虚拟屏第三轮审计 8 处修复

### Rust 重构第十批：`EditorTextOps.formatJson` 的 JSON 校验 + 美化下沉 Rust
- 新增 `jsonfmt::pretty(input)`（+7 项 cargo test，共 **56** 项）+ JNI `nativeFormatJson`（RustCore 共 **22** 个 native 符号，库版本 `VERSION = 5`）：
  递归下降校验 + 2 空格缩进美化，深度上限 128、`{}`/`[]` 空容器保持单行、字符串原样拷贝（转义不解码）、数字只认 ASCII（严格 JSON）。
- 实测：0.52 MiB 压缩 JSON → 0.94 MiB（**0.98 ms，535 MiB/s 输入**）。旧 Kotlin `JsonPretty` 每层 `"  ".repeat(depth)` + 逐字符 `StringBuilder.append`。
- `RustCore.formatJson(text)`：库不可用 / 异常 / 含代理对（非 BMP）或 NUL / 非法 JSON → 返回 null 回落原 Kotlin `JsonPretty`
  （非法 JSON 两边都是 null，语义一致）。

### 虚拟屏第三轮审计：8 处修复
1. **`action=tasks` 把失败粉饰成成功（中）**：屏没起来 / 特权通道没授权时 `call()` 的 `ERROR=no_display` / `no_privileged_channel` 被 `tasksFrom` 丢掉，
   tool 层又用 `ok(...)` 强包 → 返回 `ok=true, count=0`（脚本的 expect 通过、模型得出「虚拟屏上没有任务」）。
   新增 `VirtualDisplay.tasksResult(ctx)` 保留 ERROR（`ok=false + error=<code>`），tool 改走 `reply(...)`。
2. **`rounds` 传负数 = 无限轮（中）**：`rounds=-1` 被 `coerceAtLeast(0)` + `rounds <= 0 → Int.MAX_VALUE` 解释成「每 intervalSec 轮一次直到 maxSec 超时」（默认 600s ≈ 120 轮连点）。
   tool 层 `rounds < 0` 直接 `INVALID_ARGUMENT`；`VirtualDisplayJob.start` 兜底把负数按 1 处理（0 才是显式不限轮）。
3. **`autoStop=true` 与周期运行打架（中）**：旧实现把 `{"action":"stop"}` 追加到 steps 末尾 —— 每一轮都从第 1 步重跑，
   第 1 轮末就把虚拟屏销毁，第 2 轮第一步 `no_display`（即使 launch 自愈，也会反复改用户系统设置）。
   改为 `Run.autoStop` + `execute` 的 `finally` 在所有轮次结束后统一补一步 stop。
4. **报告表格 action 列没转义（中）**：`jobsave` 不校验 action 取值，带 `|` / 换行会让报告该行多一列、后面整张表错列。action 与 msg 同样转义。
5. **进程重启后 `jobstatus(runId)` 周期信息丢失（低）**：`.meta.json` 只写 8 个字段，缺 `index/round/rounds/intervalSec`
   → 历史周期运行被显示成「单次、进度 0/N」。`writeMeta` 补全。
6. **占位符插值二次展开（低）**：`interpolate`（Kotlin fallback 与 Rust 版都按 key 顺序逐个 replace）在变量值含 `{{x}}` 时会被再展开一次，
   结果依赖 map 迭代顺序（`{{last}}` 带上一步 UI 文案最容易撞）。两处都改成**单遍扫描**（替换结果不再参与匹配，未定义原样保留）。
7. **截图失败残留临时 PNG（低）**：`shot` / `wait` / `waitstable` 失败分支漏 `rm`，`/data/local/tmp/.vs` 堆积半截 png。三处补齐。
8. **触控尺寸仍在读「停流即清零」的静态量（中）**：`VirtualDisplayStream.start` 的 `onFrame` 仍是 `(Bitmap) -> Unit`，
   页面/悬浮小窗在回调里现读 `deviceWidth/Height` —— 流被 stop 时 `cleanup()` 已把它们清零 → 换算退回位图尺寸 → 点击偏到左上。
   `onFrame` 改为 `(Bitmap, Int, Int) -> Unit`，握手尺寸作为局部快照**随帧带上**（0 = 未知），页面与悬浮小窗只用入参。

### 测试
- Rust：`jsonfmt` 7 项（基础/非法/转义与 Unicode/深度 128 边界/非 ASCII 数字拒绝）+ `vscript` 单遍插值 1 项 → cargo test **56** 项。
- Kotlin：`EditorTextOpsTest` 深度 128/129 与代理对回落；`RustCoreTest` formatJson 回落契约 + 库在时拦截代理对/NUL；
  `VirtualDisplayScriptTest.interpolateIsSinglePass`；`VirtualDisplayReportTest.markdownEscapesPipeAndNewlineInAction`。

## 塔菲逆核 v1.8.72 —— Rust 第九批（多关键字计数）+ ELF 解析零分配 + 虚拟屏第二轮审计 8 处修复

### Rust 重构第九批：`GuardSignatures.scanBytes` 的多关键字计数下沉 Rust
- 新增 `needles::count_needles(haystack, blob, count)`（+5 项 cargo test，共 **48** 项）+ JNI `nativeCountNeedles`
  （RustCore 共 **21** 个 native 符号，库版本 `VERSION = 4`）。
- 旧实现 `scanBytes` 先 `String(bytes, ISO_8859_1)` 造一份与输入等长的副本（`GuardScanTool` 的 SO 抽样上限 **32 MiB**，
  每扫一份 SO 就多一份 32 MiB 分配），再对每个 needle 做一次整段 `indexOf`（36+ 个加固/反调试特征 = 36+ 次全量扫描）。
  Rust 版对原始字节**一次遍历**：首字节桶 + 前两字节 65536 项掩码预筛（随机数据上把内层比较降到万分之几），
  不重叠计数 + 上限 999 与 Kotlin `countOf` 逐字同语义；命中列表的遍历顺序/`found>=3` 截断/`hitLimit` 规则在 Kotlin 侧照旧。
- 实测：32 MiB × 36 个特征 **36.7 ms（872 MiB/s）**；`null`（库不可用 / needle 含 NUL 或 >0xFF 字符）自动回落 Kotlin 原实现。
- 顺手把两处已有能力接上 Rust：`DexFixer.findDexHeaders` 找 `dex\n` 改走 `RustCore.findBytes`（100MB 级 dump 不再逐字节扫），
  `IappCrypto.cyclicXor` 改走 `RustCore.xorApply`（已有按 key 循环 XOR）。

### ELF 解析：每字段一次 ByteBuffer 分配 → 零分配位运算
- `ElfParser.Reader` 的 `u16/u32/s32/u64/s64` 原来是 `ByteBuffer.wrap(bytes, o, n).order(order).int` —— **每读一个字段就 new 一个 HeapByteBuffer**
  （10 万符号 × 6 次读取 + 数万重定位 = 十万级短命对象）；改为直接按字节拼位运算（little/big 两个分支），零分配；
  `ElfGnuVersions.Reader` 同样问题一并改掉。
- `ElfParser.extractStrings` 的 Rust 路径：`scan_utf8_strings` 已保证严格 UTF-8 合法 → 直接 `String(bytes, start, len, UTF_8)` 解码，
  不再对每个候选 `copyOfRange` + new `CharsetDecoder`（一个 SO 上万个字符串 → 上万个解码器与临时数组）。

### 虚拟屏第二轮审计：8 处修复
1. **停流后点击坐标缩小一半（高）**：`deviceWidth/Height` 是进程级静态量、停流即清零，但页面/悬浮小窗仍显示停流前的下采样帧（≤540 宽）；
   触控换算退回位图尺寸（rx 从 2 变 1）→ 点哪都落在左上 1/4。改为 **帧尺寸跟帧走**：页面 `frameDw/frameDh`、小窗 `frameDw/frameDh`
   与位图同步更新（流帧记握手尺寸，全尺寸帧/截图记 0）。
2. **录制状态 `remember` 丢失（高）**：页面组合销毁（切设置子页）或 App 重启后 `recording=false`，设备侧 screenrecord 还在录 →
   再点「录制」起第二个、`rec.pid` 被覆盖、旧进程成孤儿。状态挪到 `VirtualDisplayRecord`（进程级）+ 进页用 `record state` 与设备侧对齐；
   设备侧 `record start` 已有录制时拒绝（`already_recording`）。
3. **`record stop` 拿旧录像冒充本次（中高）**：兜底 `ls -t rec-*.mp4 | head -1` 会命中上一轮遗留文件。改为 `record start` 写 `rec.path`、`stop` 只认它。
4. **`park` / `parktask` / `takeover` 假成功（高）**：`move-stack` 后不复核，失败也 `OK=true` 并写错 `.restore`。
   新增 `task_on <id> <display>`（dumpsys 复核），没搬动回 `move_failed`。
5. **`stop` 恢复系统设置排最后（中）**：任务清理可能顶到 App 超时（25s）被杀 → `screen_off_timeout=2147483647` / 动画缩放=0 永久留在用户手机。
   恢复块（stayon / screen_off_timeout / 动画缩放）**前移到清任务之前**，App 侧 stop 超时 25s → 45s。
6. **`setkv`/`delkv` 读-改-写无锁（中）**：并发写丢键（丢 `display=` → 全部输入命令 `no_display`）。加 `mkdir "$S.lock"` 互斥锁（3s 超时强拆防死锁）。
7. **`recordStop` 早退分支不删设备侧 mp4（中）**：空文件 / 超限返回时不删文件 → 永久留在 `/data/local/tmp/.vs`；补 `rm -f`（超限提示注明已删）。
8. **页面在 `liveMode="other"` 时仍可触摸（中）**：悬浮小窗推流时本页画面定格旧帧但点击照样注入 → 忽略触摸。

### 测试
- `RustCoreTest` fallback 契约 +1（`countNeedles`）+1（不可编码 needle）；
- `AbuseInputTest` +1：`scanBytes` 重复计数 / 封顶 999 / `hitLimit` / 二进制垃圾（含高位字节与 NUL）不崩。

## 塔菲逆核 v1.8.71 —— Rust 第八批（字符串解密候选排序 / 大写空格 hex / 差异区间）+ 虚拟屏 5 处 bug + 暴力输入回归

### Rust 重构第八批：`StringDecryptor.recover` 候选排序 / `PatchByteUtils.hexBytes` / `byteDiffRanges` 下沉
- 新增 `strdecrypt::rank_single_byte`（+6 项 cargo test，共 **43** 项）、`hex::encode_hex_upper_spaced`、`bytesops::diff_ranges`；
  JNI 新增 `nativeStrDecryptRank` / `nativeHexBytes` / `nativeDiffRanges`（RustCore 共 **20** 个 native 符号，库版本 `VERSION = 3`）。
- `engine/StringDecryptor.recover`：1280 个单字节候选（256 key × xor/add/sub/rol/ror）的评分、闸门（`textualRatio ≥ 0.70 && printableRatio ≥ 0.75`）与稳定排序一次在 Rust 侧算完，只把通过闸门的 `(algo, key)` 交回 Kotlin 构造 JSONObject —— 旧实现 1280 个候选**每个**都建一个 JSONObject（`asText`/`escaped` 字符串 + 两次 entropy 遍历）。
  五种变换各一个专用循环 + 256 项查表（4 KiB 样本 14.5 ms → **2.47 ms**）；排序用稳定排序、插入顺序与 Kotlin sweep 完全一致（逐字等价，含 tie 的顺序）；`nativeStrDecryptRank` 返回 `null`（库不可用 / 异常）时回落原全量 Kotlin 扫描。
- `engine/PatchByteUtils.hexBytes` 改走 Rust（大写、空格分隔；旧实现逐字节 `"%02X".format` 每次一个 Formatter）；`byteDiffRanges` 的区间扫描走 `nativeDiffRanges`（切片与 JSON 组装留在 Kotlin，fallback 原逻辑保留）。
  1 MiB 1.75 ms（1717 MiB/s 输出）；补丁记录 / 差异报告 / 字符串解密候选的 keyHex 等所有调用点受益。
- `RustCoreTest` fallback 契约补 3 条；`examples/bench.rs` 增 hexbytes 与 strdecrypt 两项基线（CI 每轮日志留档）。

### 虚拟屏：审计出的 5 处 bug（全部修）
1. `taffy-vd.sh` 的 `wait` 分支漏了 `mkdir -p "$SHOT_DIR"`（shot / waitstable / taptext / waittext / waitgone / uilist / ui / record 都有）：新装或清过 `/data/local/tmp` 之后，第一条命令若是 `wait` / `until=change` 必然 `shot_failed`，工具层把它报成「等待失败：显示器未运行或截图不可用」——显示器其实好好的，且后续不换动作不会自愈。
2. `VirtualDisplayWatch` 取 logcat 从 `-v brief` 改为 `-v threadtime`：`brief` 没有时间戳，同一 pid 反复打印一字不差的日志行时 `hit == lastLine` 永远成立 → 新事件再也不会触发（`cooldownSec` 形同虚设，崩溃循环 / 心跳类周期性日志的监听完全失效）。
3. `VirtualDisplay.swipe` 缺坐标校验：漏传坐标时把 `-1 -1 -1 -1` 交给 `input swipe`（它照单全收并退出 0）→ 一步什么都没滑的操作被报成 `ok=true`；与 `tap` 一致改为 `invalid_coordinates`。
4. `VirtualDisplayStream.cleanup` 补复位 `deviceWidth/deviceHeight/mode/note/lastFrameAt`：残留上一次帧流握手的尺寸会让 `toDevice` 的 `rx = dw/bw ≠ 1`（停流后帧源回到全尺寸截图），点击/滑动整体缩放偏位；`action=stream` 在流停止后也不再回旧的「镜像运行中」读数。
5. `VirtualDisplayScript.expandChecked`：3 层嵌套 `repeat` 原来原样留在步骤里（运行期才 `UNKNOWN_ACTION` 跑到一半失败）、缺 `steps` 的 `repeat` 只 `return true` 什么都不 emit（整段循环无声消失）—— 两者都改为 `overflow = true`，`jobrun` 明确报 `JOB_TOO_LONG` 拒绝执行（与「超上限截断」同一条错误路径）。

### 同类错误收口（暴力 / 反常输入）
- `EditorTextOps.formatJson` 的 `JsonPretty` 递归下降没有深度上限：`"[".repeat(100000)` 直接 StackOverflowError（编辑器点「格式化」闪退），且 `indent(depth)` 每层 `"  ".repeat(depth)` 是 O(depth) → 总代价 O(depth²)。加 `MAX_DEPTH = 128`（超深按「不是合法 JSON」返回 null，三个调用点本来就有 null 处理）。
- `VirtualDisplayAutomation`「新建脚本」的模板原来是字符串插值把包名拼进 JSON（包名含 `"` 或 `\` 直接生成非法 JSON → 用户只看到「不是合法的 JSON 数组」），改为 `JSONArray`/`JSONObject` 结构化拼装。
- 新增 `core/AbuseInputTest`（9 条）：空 / 全空白 / 超长（120 万字符）/ 非法 hex / 全角数字 / 溢出 / 负值 / 10 万层嵌套 JSON / 负 count / 缺 steps / 超深 repeat / 越界光标 / 空 query 查找 / 容差越界 等异常输入回归。

## 塔菲逆核 v1.8.70 —— Rust 第七批（hex 编解码）+ 日期格式化收口（10 文件）+ 虚拟屏取帧快路径

### Rust 重构第七批：`HexCodec` 编解码下沉 Rust
- 新增 `hex::encode_hex` / `hex::decode_hex`（+5 项 cargo test，共 **35** 项）+ JNI `nativeHexEncode` / `nativeHexDecode`（RustCore 共 **17** 个 native 符号，库版本 `VERSION = 2`）。
- 接入 `core/HexCodec.hex` / `hex`→`bytes`：脏输入（空格/换行/制表/逗号）清洗与逐对解析在 Rust 侧一遍完成，pin 输入零拷贝；**必须保留 fallback**：`nativeHexDecode` 返回 `null` = 本层不处理（空串 / 含非 ASCII —— Kotlin 的 `Character.digit` 会把 Unicode 数字也算 0..15），返回空数组 = 无效 hex（对应 `HexCodec.bytes` 的 `null`）。补丁/快照/hexdump 等所有 hex 往返都走这里。
- 实测（x86_64 主机 bench）：hex 编码 1 MiB **1.52 ms（1318 MiB/s 输出）**；hex 解码 2 MiB **10.39 ms（193 MiB/s 输入）**；旧 Kotlin 需先 `filterNot` 造一份中间 `String` 再 `ByteArray(n) { init }` 逐对 `Character.digit`。
- `rust/build-android.sh <abi> --test` 在 `cargo test` 之后追加跑 `cargo run --release --example bench`（只打印、失败不阻断），**每轮 CI 日志都留一份算法收益基线**，退化一眼可见。
- `HexCodecTest` 补 2 条（空白/0x 前缀/奇数长度拒绝、hex↔bytes 往返），`RustCoreTest` fallback 契约补 `hexEncode`/`hexDecode`。

### 同类错误收口：`SimpleDateFormat` 全面清零（10 处 → `TimeFmt`）
- 继上一轮 10 文件之后，剩余全部 `SimpleDateFormat` 调用点收口到 `core/TimeFmt`（不可变 `DateTimeFormatter` 按 `pattern|locale` 缓存，线程安全零分配）：
  - `SettingsSnapshotsPage`（原来是 `remember { SimpleDateFormat }`，Compose 列表逐行渲染时每次重组都会新建 `Calendar` 并为每个时间戳分配 `Date`）；
  - `core/VirtualDisplayReport`（脚本每步 `{{date}}` 都要格式化 + 每次写报告每个时间戳都格式化，原来是 `ThreadLocal<SimpleDateFormat>`）、`core/CloudflareTunnelManager`（隧道事件日志）、`core/CrashReporter`（每次写崩溃报告）、`core/FullBackup`（导出文件名与 ISO 时间）、`core/IntegrityGuard`、`core/ProcessExitDiagnostics`（逐条记录格式化）、`mcp/CaptureTools`、`mcp/DeviceTools`、`mcp/agent/AgentOrchestrator`（runId 时间戳）。
- 顺带删掉 6 个文件里已成死引用的 `import java.text.SimpleDateFormat`。全仓 `SimpleDateFormat` 只剩 `TimeFmt` 自述注释。

### 虚拟屏：取帧快路径 + 排查
- `VirtualDisplay.readRemote` 每块（384KB = 512KB base64）原先把输出整串扫一遍再拷一份去空白（`b64Compact`）才交给 `Base64.decode`；改为**先直接解码原串**（`Base64.DEFAULT` 解码器本身跳过换行/空白），只有解码失败才回落 `b64Compact` 过滤路径 —— 实时帧路径每帧少一次 512KB 字符串分配与拷贝，行为不变。
- 复核：`VirtualDisplayWatch`（`SoReverseApplication.onCreate` 已拉起 + 开关门控）、`joblog` 增量/`waitact`/`pixel` 断言、`readRemote` 块不满即失败、`VirtualDisplayReport` 时间格式化（本轮换 `TimeFmt`）均正常，无新 bug。

## 塔菲逆核 v1.8.69 —— Rust 第六批（UTF-16LE 串扫描）+ 同类错误收口（吞取消 2 处）

### Rust 重构第六批：`StringCensus.utf16LeStrings` 下沉 Rust
- 新增 `strscan::scan_utf16le_runs(data, from, to, min_len)` + JNI `nativeScanUtf16LeRuns`（共 **15** 个 RustCore native 符号）：在 alloc 非 exec 节区里扫描「UTF-16LE 可打印 ASCII + 高字节 0」的连续 run，**命中 i+=2 / 未命中 i+=1** 与旧实现逐字节一致，返回扁平 `[off, len, ...]`。
- 接入 `engine/StringCensus.utf16LeStrings`：Rust 返回候选区间，Kotlin 只做 `String(data, rs, rl, UTF_16LE)` + `Triple` 构造（并沿用 `limit` 提前结束）；`RustCore.scanUtf16LeRuns` 返回 null 时回退原循环。
- 实测（`cargo run --release --example bench`，x86 主机）：UTF-16LE 串扫描 10 MiB **9.02 ms（1109 MiB/s，34.9 万条）**。
- 测试：`cargo test` 增至 **30 项**（新增 utf16le 3 项：对齐 run / 未对齐错位 / 截断尾字节）；Kotlin `RustCoreTest` 补 `scanUtf16LeRuns` fallback 契约。

### 同类错误收口：又 2 处 `runCatching` 吞取消
- `AnalysisWorkspace.kt` 函数签名批量还原（`withContext(IO) { targets.forEachIndexed { runCatching { callMcpTool(...) } } }`，`callMcpTool` 是 suspend）。
- `core/McpAiBridge.buildToolsInner`（`withContext(IO) { runCatching { buildForEndpoint(ep) } }`，`buildForEndpoint` 是 suspend）。
- 两处改 `runCatchingCancellable`，页面销毁/切走时 IO 能真正取消。

## 塔菲逆核 v1.8.68 —— Rust 第五批（子串查找 / 首异字节 / key XOR）+ 日期格式化缓存

### Rust 重构第五批（3 个字节算子）
- 新增 `bytesearch::find_bytes`（首字节预筛精确子串查找）与 `rust/taffy_core/src/bytesops.rs`（`first_diff` 首异字节、`xor_key` key 循环 XOR）；JNI 新增 `nativeFindBytes` / `nativeFirstDiff` / `nativeXorApply`（共 **14** 个 RustCore native 符号）。
- 接入 3 处：
  - `engine/CryptoFingerprint.indexOf` → `nativeFindBytes`（原朴素 O(n*m) 双重循环）；
  - `engine/SoDiff.firstDiffOffset` → `nativeFirstDiff`（每个同名函数区间逐字节比对）；
  - `core/XorDexScanner.extract` → `nativeXorApply`（按 key 循环 XOR 还原整份 dex，几十 MB 逐字节）。
- 三处均保留原 Kotlin fallback（`RustCore.*` 返回 null 时走原循环），结果逐条一致。
- 实测（`cargo run --release --example bench`，x86 主机）：精确子串查找 10 MiB **3.17 ms（3159 MiB/s）**；key 循环 XOR 10 MiB **8.55 ms（1170 MiB/s）**。
- 测试：`cargo test` 增至 **29 项**（find_bytes 边界、first_diff 区间/越界/相同、xor_key 往返与空 key）；Kotlin `RustCoreTest` 补 3 个 fallback 契约断言。

### 显示/渲染响应：日期格式化缓存
- 新增 `core/TimeFmt`（`DateTimeFormatter` 按 `pattern|locale` 缓存，线程安全、不可变；`java.time` 在 minSdk 29 原生可用）。
- 替换 10 个文件里每次调用都 `new SimpleDateFormat(...)` 的热点：`ChatPage`、`LogcatViewerPage`(4)、`LogsTab`、`SettingsStatsPages`(4)、`VirtualDisplayAutomation`、`TasksPage`、`DeviceTools`(3)、`LogcatTools`、`BoreClient`（Compose 重组/列表逐行渲染不再反复分配 `SimpleDateFormat` + `Calendar`）。

## 塔菲逆核 v1.8.67 —— Rust 第四批（XOR-DEX 候选扫描）/ 消除每字节 112B 临时分配

### Rust 重构第四批：加密 DEX 扫描下沉 Rust（去掉每字节一次 112 字节分配）
- 新增 `rust/taffy_core/src/xordex.rs`（+ JNI `nativeXorDexCandidates`）：按 `XorDexScanner.scan` 的语义在 `data` 上扫 plain / xor1（单字节 key，跳过 key=0）/ xorn（2..4 字节 key，全同跳过、首个命中的 n 即 break），逐偏移只做**无分配**的廉价头部校验（`dex\n` → `03x` → header_size=0x70 → endian_tag → file_size 范围）。
- 接入 `core/XorDexScanner.scan`：Rust 返回候选 `[off, mode, keyLen, k0..k3]`，**adler32/sha1 双校验与 `Found` 构造仍走原 `evaluate`**（结果与旧实现逐条一致）；`RustCore.xorDexCandidates` 返回 null 时回退原循环。
- 性能：旧 Kotlin 对 data 的**每个偏移**都调 `evaluate()`——先 `ByteArray(112)` 再逐字节 xor 满 112 字节后才检查 magic/版本；10 MiB 数据 = 约千万次分配 + 十亿次字节运算。Rust 10 MiB 三模式全开 **61.6 ms（162 MiB/s）**（`cargo run --release --example bench`）。
- 测试：`cargo test` 增至 **26 项**（xordex 4 项：plain/xor1/xorN(2字节 key) 命中、坏版本/坏 endian/file_size 超限/短数据/maxHits=0 拒绝）；Kotlin `RustCoreTest` 补 `xorDexCandidates` fallback 契约。

## 塔菲逆核 v1.8.66 —— Rust 第三批（ELF 熵统计）/ 性能收益实测

### Rust 重构第三批：ELF 总览熵统计下沉 Rust
- 新增 `rust/taffy_core/src/entropy.rs`（+ JNI `nativeEntropy` / `nativeEntropyBuckets`）：Shannon 熵（bits/byte）与 64 段分段熵，公式与 Kotlin 完全一致（`p * ln(p) * (1/ln2)`，不用 `log2`，避免末尾浮点差）。
- 接入 `engine/ElfOverviewBuilder`：`entropyHead`（前 64KB）与 `entropyBuckets`（整份 64 段）优先走 Rust；库不可用 / 非法区间（返回 NaN / null）自动回退原 `calcEntropy` / `calcEntropyBuckets`。
- 实测（`cargo run --release --example bench`，x86 主机）：**熵 10 MiB × 64 段 3.09 ms（3238 MiB/s）**；UTF-8 C 串扫描 6.11 ms（1637 MiB/s）；CRC32 5.10 ms；掩码搜索 4.37 ms。
- `cargo test` 增至 **22 项**（新增 entropy 4 项：空前缀/常量串为 0、均匀二元 1 bit、全字节 8 bit、分段覆盖与尾段 0）；Kotlin `RustCoreTest` 补 entropy/entropyBuckets 的 fallback 契约。
- JNI 新增 `NewDoubleArray`(182) / `SetDoubleArrayRegion`(214) 手写绑定（jni_min.rs，索引已用 gcc 对 jni.h 实测核对）。

## 塔菲逆核 v1.8.65 —— Rust 第二批（.rodata 字符串扫描）/ 虚拟屏监听共享 logcat / 字符串扫描提速

### Rust 重构第二批：`.rodata` 字符串抽取下沉 Rust
- 新增 `rust/taffy_core/src/strscan.rs`（+ JNI `nativeScanUtf8Strings`）：在 `data[from, to)` 内按 NUL 分段，只收录「长度 ≥ minLen 且严格合法 UTF-8」的片段，返回扁平 `[off, len, ...]`。原 Kotlin 是逐字节 `while` 循环 + 每个候选 `copyOfRange` + `CharsetDecoder.REPORT` 解码（10 MiB `.rodata` 会产生几十万个短命对象）；Rust 一次 pin 住输入零拷贝扫完。
- 接入 `engine/LiefEngine.extractUtf8Strings`（解析主路径，每次打开 SO 都跑）与 `engine/ElfParser.extractStrings`（无 LIEF 兜底）；打分(`confidence`)/`clean`/去重仍走原 `emit*Candidate`，**结果与旧实现逐条一致**；`RustCore.scanUtf8Strings` 返回 `null` 时自动回退原循环。
- 实测（`cargo run --release --example bench`）：10 MiB `.rodata` 扫描 **11.23 ms（890 MiB/s，43.7 万个候选）**；CRC32 5.10 ms（1961 MiB/s）、掩码字节搜索 4.41 ms（2266 MiB/s）；`cargo test` 增至 **18 项**（新增 strscan 4 项：NUL 分段/边界/非法 UTF-8/多字节中文）。
- Kotlin 单测 `RustCoreTest` 补 `scanUtf8Strings` 的 fallback 契约（库不可用 / 越界 → null）。

### 虚拟屏
- **监听线程多条 watch 共享一次 logcat**：`VirtualDisplayWatch.loop` 同一跳里每条到点的监听原来各跑一次特权 `logcat -d -t 150`（N 条 watch = N 次 shell 往返）。改为每次循环共享一份 `readTail` 结果（懒加载，没人用就不取），N 条监听降为 1 次 exec。
- 其余虚拟屏项在 v1.8.63（`joblog` 增量丢行 / `waitact` 超时漂移 / 像素断言内存 / ui 断言错分类）与 v1.8.64（`VirtualDisplayAutomation` / `VirtualDisplayPage` 的 `runCatching` 吞取消）已修完。

## 塔菲逆核 v1.8.64 —— Rust 核心库首批（CRC32 / 掩码字节搜索 / 工具名纠错 / 虚拟屏脚本决策）+ 取消语义收口

### Rust 重构第一批（新目录 `rust/`，零外部依赖）
- **新增 Rust 核心库 `rust/taffy_core`** → 编译产物 `libtaffy_core.so`，JNI 导出给 `com.soreverse.mcp.core.RustCore`。**不删任何功能**：每个函数在 Kotlin 侧都保留同语义 fallback，库没打进包 / JNI 异常 / 输入含非 BMP 字符时自动回落原实现。
- **零 crates.io 依赖**：手写最小 JNI 绑定（`jni_min.rs`，表索引由 `jni.h` 的 `offsetof` 用 gcc 实测核对），CI 只依赖 rustc，不需要访问 crates.io（历史上依赖解析抖动多次卡死 CI）。
- **大数组零拷贝**：`GetPrimitiveArrayCritical` pin 住 Java byte[] 直接读，避免「JNI 先拷 10MB 再算」把收益吃掉。
- **panic 不跨 FFI**：所有导出函数 `catch_unwind` 包裹，失败返回 0 / null / -1 让 Kotlin 走 fallback。
- 首批迁移 4 个热路径：
  - `RzQueryCache.rzContentStamp` → Rust **CRC32**（slicing-by-8，10 MiB 实测 5.45 ms / 1834 MiB/s）；
  - `EngineRuntimeBackendRizin.fallbackByteSearch` → Rust **掩码字节搜索**（首字节预筛，10 MiB 3 字节模式 6.18 ms / 1619 MiB/s）；
  - `ToolNameSuggestion.suggest` → Rust **工具名纠错**（归一化 + Levenshtein + 前缀/包含，200 候选 × 2000 次 206 ms）；
  - `VirtualDisplayScript` → Rust **虚拟屏脚本决策**（`{{var}}` 插值 / 日志尾部命中 / 周期巡检走向）。
- **测试**：`cargo test --release` 14 项（CRC32 标准向量 + 逐字节对拍、掩码/边界/非重叠、编辑距离/建议、插值/命中/周期矩阵）；`examples/bench.rs` 基准；Kotlin 新增 `RustCoreTest` 6 条（fallback 契约 + CRC32 与 JDK 一致 + RoundPlan 枚举顺序）。CI 在 `build-apk.yml`（arm64）与 `build-multiabi.yml`（4 ABI）新增 `bash rust/build-android.sh`，arm64 跑 `--test` 质量门；链接带 `-Wl,-z,max-page-size=16384` 过 16 KiB 页门禁。
- 文档：`docs/rust-core.md`、`rust/README.md`。

### 同类错误收口：`withContext(IO) { runCatching { } }` 吞取消（14 处）
- `ChatPage`(2)、`CommandHub`、`SettingsDexScanPage`、`SettingsFridaKitPage`、`SettingsMcpClientPage`、`SettingsVipScanPage`(2)、`SoDiffViews`(2)、`VirtualDisplayAutomation`、`VirtualDisplayPage`、`AiGatewayServer`(2) 全部改为 `runCatchingCancellable`（`return@runCatching` 标签同步改），页面切走/LaunchedEffect 重启时 IO 能真正取消，不再继续调 native / 写已销毁状态。

## 塔菲逆核 v1.8.63 —— 虚拟屏排查（增量日志丢行 / waitact 超时漂移 / 像素断言内存 / ui 断言错分类）+ 杂项

### 虚拟屏
- **`joblog` 增量拉取丢行**：`VirtualDisplayJob.logs` 在 `sinceSeq > 0` 时旧实现固定取「最后 limit 条」——一次新日志超过 limit（重试/周期轮里连续多步）时前面那截被永久跳过（`seq` 已推进到末尾），UI 日志缺行。改为 `sinceSeq > 0` 取 `sinceSeq` 之后**最早**的 limit 条；`sinceSeq = 0` 仍取最近 limit 条。
- **`waitact` 超时漂移**：设备侧循环只 `EL += 400`，漏掉每轮 `dumpsys` 的 30~100ms；`timeoutSec=15` 实际会等 17 秒多。改为取「累计睡眠」与「墙钟」的较大值，既不低估也不被 `date +%s` 的 1s 粒度拖长。
- **`assert type=pixel` 内存**：原来为读一个像素把整张截图解成 ARGB（1080x2400 ≈ 10MB）。改用 `BitmapRegionDecoder` 只解 1×1 区域（几十字节），区域解码不可用/越界时回落整图解码。
- **`assert type=ui` 错分类**：`no_display` / `no_privileged_channel` 原来一律报 `UI_DUMP_FAILED`（像是 ROM 不支持 uiautomator）。现在只有 `dump_failed` / `dump_empty` 才是 `UI_DUMP_FAILED`，其余按真实错误码返回（`NO_DISPLAY` 等）并给出中文说明。

### 核心 / MCP
- 扩展安装的 `plugin.py` 复制改 `AtomicWrite.copyFrom`（复制中断不再留下半截插件，与上一批原子写收口同口径）。

## 塔菲逆核 v1.8.62 —— 虚拟屏排查（读帧空转/监听缓存/部署重推/模板替换）+ 原子写第二批 + 内存

### 虚拟屏
- **`materialize` 结构化替换**：模板占位符原来是在 **JSON 文本**上 `replace("{{pkg}}", pkg)` —— 包名（或带引号/反斜杠的入参）会把 JSON 弄坏，`materialize` 返回 null，调用方误报 `TEMPLATE_NOT_FOUND`。改为走 `VirtualDisplayScript.substitute` 逐层替换字符串值（新增单测 `materializeHandlesQuoteInPkg`）。
- **监听列表同一秒写入不刷新**：`VirtualDisplayWatch` 的 loop 只按 `watches.json` 的 mtime 判断要不要重读缓存；同一秒内 `add` / `toggle` / `touch` 紧挨着发生时 mtime 相同 → 新加的监听不生效、刚停用的还在触发。新增写入世代号 `saveGen`，loop 用 `mtime + gen` 双判定。
- **镜像抓帧失败空转**：`VdStreamMain` 的 mirror 循环在读帧返回 null 时原地 `continue`（既没 pace 也没 sleep）→ `acquire → 失败 → acquire` 把助手进程一个核跑满。改为连续失败计数 + 4ms 退避，超过 30 帧收工让客户端重连/回落。
- **部署冷启动不重推**：`deploy()` 的指纹只在进程内缓存，重启 App 后首次调用会把 44KB 脚本 + jar 整份重推（5~7 次特权 exec）。现在指纹落到 `vd_prefs/deploy_stamp`，同指纹只要 **1 次** `test -s` 校验设备上还在就直接 CACHED。
- **页面 `askAi` busy 泄漏**：`busy="ai"` 只在正常路径复位（`screenPrompt`/`onOpenChat` 抛异常即永久卡死、之后所有操作被挡）。改 `try/finally`；`launchRun` 同样补 `finally` 并把 `jobrun` 放 IO 线程。
- **取帧内存 + 截断安全**：`readRemote` 改为预分配整块按偏移填充（原来 `ByteArrayOutputStream(size)` + `toByteArray()` 双份，48MB 录制峰值 96MB）；base64 去换行改为单遍过滤；块读不满**立刻失败**（旧代码按 `take` 推进偏移、下一块 `skip` 错位，把坏数据静默交出去）。

### 核心 / MCP（同类错误：原子写第二批）
- 导出/产物/配置写盘统一 `AtomicWrite`：伪 C 导出（`AnalysisWorkspace`）、日志存盘（`LogcatViewerPage`）、工具契约导出（`SettingsHelpPage`）、伪 C 合并落盘（`SoDeepTools`）、dex 重命名输出（`DexRenameTool` / `DexRenameEngine`）、iapp 解密输出（`IappDecryptTool`）、归档解包条目（`ArchiveTools`）、会员入口 hook/报告（`VipEntryTool`）、扩展 meta/plugin/README（`SettingsExtensionsPage`）。
- `RikkaAgentEngine.unknownToolAttempts` 加上界（256 条满则清），模型持续换名猜工具时表不再无限增长。

### 内存
- 见上：`readRemote` 峰值减半、`b64Compact` 少两次整串拷贝、`materialize` 不再整段 JSON 文本拷贝。

## 塔菲逆核 v1.8.61 —— 原子写全量收口（smali/APK 编辑/加固）+ until=gone + 恢复发布说明历史

### 核心 / MCP
- **原子写全量收口（同类错误补全）**：`ApkEditTools`（manifest 改包名/权限/组件/debuggable/exported/meta 共 7 处）、`ApkFridaTool`（gadget 配置 / 脚本 / 入口 smali 注入）、`ApkSignKillTool`（去签名校验改 smali）、`SmaliEditTools`（smali 写入 + 反编译改写）、`SmaliBatchTool`（批量 smali、manifest、单 dex 包回写）统一改 `AtomicWrite`（临时文件 + fsync + rename）。原来直接 `writeText` 先截断：写一半失败/被杀进程会把工作区里的 smali / manifest / APK 写残，回编时才在最后一步报莫名的 smali 错。

### 虚拟屏
- **`until=gone`**：条件等待补上「等某段文字消失」——`taffy_vdisplay action=until until=gone value=加载中 [timeoutSec=8] [pkg=…]`（与 `action=waitgone` 同一实现 `VirtualDisplay.waitGone`，返回 `gone` / `found` / `waitedMs`；`value` 也可写 `contains`）。`until` 现在四态：`change` / `stable` / `activity` / `gone`。

### 发布说明
- 恢复 `RELEASE_NOTES.md` 历史：v1.8.60 推送时误把文件整体覆盖成单段（而不是前插），历史段落丢失；已从 git 历史取回 v1.8.59 及更早的全部内容，重新拼回 v1.8.60 段。

---

> 更早版本（v1.8.60 及以前）的发版说明已在仓库历史中归档，不再随 release 正文发布。
