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

## 塔菲逆核 v1.8.60 —— 原子写补全（replace/备份/快照）+ waitgone 接入 expect + 报告表格修复

### 核心 / MCP
- **`taffy_file_replace` 改原子写**：与 `taffy_file_write` 对齐（临时文件 + fsync + rename）。原来 `file.writeText` 会先把目标截断成 0 字节再写，写到一半被杀进程 / 存储写满 = 原文件没了、只剩半截；`.bak` 备份同样改为原子拷贝（新增 `AtomicWrite.copyFrom`，流式写临时文件 + fsync + rename，不整块进内存）。
- **`EditSnapshotService` 的 `meta.json` 改 `AtomicWrite.text`**：半截 meta = 快照存在但不可回滚（orig 还在却「找不到」）。
- **`taffy_file_search` 热路径**：`ignoreCase` 纯文本分支改 `line.contains(query, ignoreCase = true)`，去掉每行 `lowercase()` 的临时字符串分配（大日志/大源码搜索少一堆 GC）。
- **测试**：`AtomicWriteTest` 增加 `copyFrom` 两例（成功无残留临时文件、源不存在返回 false 且不建目标）。

### 虚拟屏
- **`waitgone` 接入脚本断言**：`waitgone` 结果同时回 `found`（= `gone`）——脚本 `expect(want=found/notfound)` 判的是上一步 `found` 布尔，此前对 `waitgone` 恒为 false，`expect want=found` 永远失败。现在可直接断言「文字确实消失了」。
- **脚本报告 Markdown 表格**：`msg` 里的 `\r`/`\n` 压成空格（错误文案带换行会把表格行截断、后面整张表错列）。

## 塔菲逆核 v1.8.59 —— 虚拟屏 waitgone / 并发与状态修复 + 脚本 schema 修正 + 原子写清理

### 虚拟屏
- **新能力 `waitgone`（等文字消失）**：`taffy_vdisplay action=waitgone text=加载中 [timeoutSec=8] [pkg=…]`。与 `waittext` 成对：设备侧 `taffy-vd.sh` 新增 `waitgone <needle> <timeoutSec> [pkg]`，轮询无障碍层级直到目标文字不再出现（`GONE=1`）；超时仍可见回 `gone=false`（不是错误）；全程 dump 失败回 `dump_failed`（不能假装文字已消失）。等「加载中」遮罩退场 / 等弹窗关掉，不再靠固定 sleep 或 `until stable` 猜。
- **同屏并发等待串帧**：`wait` / `waitstable` 的临时帧文件原为固定名 `w-<d>-a.png` / `s-<d>-a.png`，两路等待（页面实时 + 脚本）同屏并发会互相覆盖前后帧 → 误报变化/稳定。文件名加 `$$`（每进程独立）。
- **`state_dump` 与 `running()` 判定统一**：原来 `status/snapshot` 只看 `kill -0`，state 跨重启保留 + PID 被复用时会报 `STATE=RUNNING`（而 `start` 内部 `running()` 已校验 cmdline）。抽出 `pid_ok()`（存活 + `/proc/<pid>/cmdline` 含 `vd.VdMain`），两处共用。
- **`record stop` 等录屏收尾**：`kill -INT` 后原来固定 `sleep 1` —— screenrecord 写 moov 索引慢于 1s 时拿到的 mp4 可能损坏，且删掉 pidfile 后仍可能留下未退出的录制进程。改为轮询等进程退出（最多 4s），未退再 `kill -9`。
- **`ui` 支持 `pkg`**：设备侧 `ui <needle> [pkg]` 按包定位所在屏；`VirtualDisplay.uiContains(ctx, needle, pkg)`；工具 `action=ui` 与 `assert type=ui` 均透传 `pkg`（此前忽略）。
- **`locate` 兼容只给 `ResumedActivity:` 的 ROM**：`waitact <pkg>` 原来只认 `topResumedActivity=`，部分 ROM 下会一直等到超时。
- **`WAIT_SHOT_FAILED` 覆盖 `wait` / `until=change`**：`waitFrame` 在设备侧已判定变化但取图失败时带 `reason`，不再报成「画面没有变化」。

### MCP / 核心
- **`taffy_script` schema 修正**：`timeoutMs` / `maxToolCalls` 由 `str` 改为 `int`（与实际读取语义一致，客户端按 schema 填数字不再被误导）。
- **`AtomicWrite` 失败路径清临时文件**：写失败或 move 失败时残留的 `.名字.tmp<n>` 会在 finally 里删除（备份大文件反复失败不再攒垃圾文件）；新增 `AtomicWriteTest`。

## 塔菲逆核 v1.8.58 —— 虚拟屏去重/推送/状态 8 项 + MCP heavy 死锁/大响应/热路径 + 日志面板冻结

### 虚拟屏
- **截图 md5 去重串用**：设备侧只有一份 `last-<display>.md5`，页面实时轮询/自动刷新一刷新就把它写成当前画面 → 之后 MCP/脚本的 `shot(force=false)` 恒回 `UNCHANGED` 且没有图。`shot` 增加 md5 命名空间 `$4`（`last-<d>-<key>.md5`），`VirtualDisplay.shot(..., md5Key=...)`：页面刷新用 `live`、页面手动截图用 `ui`，MCP/脚本默认空间互不干扰；`liveFrame` 不再改 `shotSeen`。
- **部署资产 E2BIG**：`push()` 把整份 base64 塞进单个 `printf '%s'` 参数（Linux 单参数上限 128KB），资产一涨部署就永久失败。改为 48KB 分块（4 的倍数，逐块 `base64 -d >> .tmp`）再 chmod+mv，失败清 tmp 回明确错误。
- **状态文件并发丢键**：`setkv`/`delkv` 共用 `$S.tmp`，两路并发写互相覆盖整段键丢失 → 临时文件带 `$$`。
- **`repeat` 静默截断 / `count=0`**：新增 `expandChecked` 返回是否截断，`VirtualDisplayJob.start` 截断时直接 `JOB_TOO_LONG`（不再少跑一半步骤却显示 done）；`count` 允许 0（不再 0→1 静默改写）。
- **无障碍按 display 精确匹配**：`ui_dump_disp` 前缀匹配会把 `id="10"` 命中成 `id="1"` → 带宽引号精确比对。
- **`until stable` 失败原因**：`Frame` 加 `reason`；设备侧已稳定但取图回传失败报 `WAIT_SHOT_FAILED`，不再混成「画面一直在变」。
- **报告截图目录**：按 `VirtualDisplay.shotDir(ctx)` 实际路径写（配工作区时是 `<工作区>/taffy-out/vdisplay`）。
- **`start=` 与 PID 复用**：`start=` 由 `start` 写（起屏时长），`launch` 不再重置；`running()` 校验 `/proc/<pid>/cmdline` 含 `vd.VdMain`，避免跨重启残留 + PID 复用误判 ALREADY。

### MCP / 服务端
- **`taffy_script` heavy 死锁**：`taffy_script` 自身标 `heavy=true`，外层调用方在整段脚本期间占住 HeavyGate 唯一许可，脚本内 `tool()` 调重型工具再 acquire 必然等满 60s 报排队超时。去掉 `taffy_script` 的 heavy 标记，许可由内层真正干活的工具各自获取。
- **`taffy_file` base64 OOM**：上限 100MB（→133MB 字符串）降到 8MB，新增 `offsetBytes` 分块读 + `nextOffsetBytes`，hex 同步支持偏移。
- **重复 SelfArtifactGuard 泄漏 heavy 许可**：`callToolWithPolicy` 中 heavy acquire 之后那段与 `ToolPolicy.precheck` 完全重复，命中会 return 漏 release → 删除。
- **会话表热路径**：满 512 时「超 1 条就 sortedBy 全表删 1 条 + 每 POST removeIf 扫过期」→ 一次淘汰一批（超出量 + 32），每 64 个 POST 才清过期。
- **参数校验**：负 cursor / 非法 filter / 非法 encoding / 非法正则 / 非法 base64 全部回 `INVALID_ARGUMENT`/`INVALID_PATTERN`（原来抛异常变 TOOL_ERROR）；通配转正则改为全元字符转义。
- **`JSONObject.str(name, default)`**：显式 JSON null 不再返回字面量 `"null"`。
- `BatchExecution` 每步现编正则提常量。

### UI / 编辑器
- **应用日志面板冻结**：`appLogVisible` 的 `remember` 只用 `size` 当 key，满 2000 行后恒定 → 新日志看不到；补首尾元素进 key，自动滚动同理。
- **虚拟屏页 `busy` 卡死**：`takeShot`/`perform` 的 `busy` 改 try/finally，shot 走 `runCatchingCancellable`（异常后不再整页按钮失效）。
- **查找面板主线程重活**：`matchCount` 改基于节流快照 `code` + 400k 扫描闸门（超大文本显示「文本过大」，跳转/替换按钮仍走实时匹配）；`regexErr` 只做编译校验；跳转/替换不再拿快照偏移当缓存。
- **分析页重复解析**：汇编行 split、`TextSummary`/`StructuredJsonView` 的 `JSONObject(text)`、嵌套 `toString(2)`、`scanJson` 解析全部 `remember(key)`。

## 塔菲逆核 v1.8.57 —— 虚拟屏 scroll/activity + 失败截图进报告 + safeLaunch 漏网同类修复

### 虚拟屏
- **`scroll`（免坐标滚动）**：`taffy_vdisplay action=scroll dir=up|down|left|right`（`amount` 0.05~0.9 默认 0.5，`times` 1~10，`durationMs` 默认 300）。
  起止点按虚拟屏尺寸比例现算（起止坐标由 `VirtualDisplay.scrollEndpoints` 纯函数产出，可单测），模型/脚本不必记分辨率；
  `up` = 手指上滑（看下面的内容）。页面遥控条新增「上滑 / 下滑」两个键，录制同样记成 `scroll` 步骤；`scroll` 属于纯输入动作，不触发 snapshot。
- **`activity`（当前前台组件）**：一次 dumpsys 返回虚拟屏上当前前台的 `pkg/activity`（`{found, component, package, activity, displayId}`）——
  「刚才点进了哪个页面」一次调用就能问，不用再 `until=activity` 干等 20 秒。设备侧抽出公共 `top_on_display()`，`waitact` 复用同一段解析。
- **失败现场截图进日志/报告**：步骤失败时 `withCrashShot` 挂上的 `shot` 原来没人引用（`errText` 只看 error），
  现在把截图名写进该步日志（`… shot cap-xxx.png`），报告「## 截图」段不再对失败步骤为空。
- **重试 / 周期运行重置 failedAt**：`attemptOnce` 每次开始清零 `failedAt`。原来只在失败时写、从不重置：
  重试成功或下一轮成功后，status / 报告里仍挂着上一遍的失败步号（done 却显示「失败于第 N 步」）。
- **虚拟屏尺寸优先 Override**：`main_size()` 改取 `wm size` 的 `Override size:`（用户在开发者选项里改过分辨率/显示大小的机器上 Physical 是错的），
  density 同理；单次 `wm` 调用。
- **原子写**：脚本定义（含 lastStatus）、每次 run 记录、报告 md、run 元信息、日志监听 `watches.json` 全部改走 `AtomicWrite`（fsync + rename）。
- **时间格式化**：`VirtualDisplayReport.nowText()/fmt()` 复用 ThreadLocal `SimpleDateFormat`（`{{date}}` 每个脚本步骤都会调一次）。
- `assert type=size`：文件不存在时明确报「文件不存在」而不是「0B < N B」。

### 稳定性 · safeLaunch 漏网（同类错误一并修）
- 「把所有 `scope.launch` 换成 `safeLaunch`」那一轮没匹配到自定义变量名：`VirtualDisplayAutomation` 的 `bg.launch`（12 处）、
  `AnalysisWorkspace` 的 `treeScope.launch`、`MainActivity` 的 `appScope.launch`、`ShizukuUserService` 的 `serviceScope.launch`（2 处）
  仍然是无异常处理器的裸协程 —— 块里漏一个 catch 就打到线程未捕获处理器（闪退）。全部换 `safeLaunch`。
- 任务页「继续」的协程补 try/finally：`resumeTaskWorkspace` 抛异常也会清掉 `resumingTaskId`，转圈态不会永久卡住。

### 热路径 / 小项
- `EditorTabs.safeFileBase` 的消毒正则提为常量（编辑器差异标记每 400ms 调一次，原来每次现编 `Regex`）。
- 日志页退出时「转后台采集」的一次性线程改 daemon。
- `taffy_vdisplay` schema 补声明 `watchtoggle` 的 `enabled`（原来只有实现读 `args.enabled`、schema 没声明，按 schema 传参的客户端用不了）。
- 单测 `VirtualDisplayScrollTest`：滚动起止坐标（四方向）、amount 上下限钳制、NaN 兜底、未知方向原地不动。

## 塔菲逆核 v1.8.56 —— 虚拟屏脚本 sleep 步骤 + 输入动作省一次 snapshot + 统计/任务/编辑器状态原子写

### 虚拟屏
- **脚本 `sleep` 步骤**：`taffy_vdisplay` 的脚本编排层（`jobrun` / `flow`）新增固定等待步骤 `{"action":"sleep","ms":800}`（或 `sec`，默认 1 秒，上限 60 秒）。
  与 `wait`/`until` 不同，它不依赖任何设备侧条件，用于「点完等动画」这类固定间隔；job 路径按 200ms 切片轮询 stop，`jobstop` 能立刻打断；`flow` 路径同样支持。
- **纯输入动作跳过状态快照**：页面上点图/滑动/按键/输入文字/按文字点击/等待之后不再跑 `snapshot`（只改画面、不改运行态/包名/任务栈），每次操作少一次特权 shell exec，遥控手感更快。

### 稳定性 · 原子写（同类问题一并修）
- `WorkspaceState`（`analysis-tasks.json` 任务历史）、`EditorCheckpoint`（快照正文 + 索引）、编辑器自动保存 `autosave.json`、`ToolStats`（`toolstats.json`）全部改走 `AtomicWrite`（同目录临时文件 + fsync + rename）。
  旧写法 `writeText` 先截断再写，写一半被系统杀进程会留下半截 JSON —— 任务历史/未保存编辑器内容/统计整份读不出来。
- `ToolStats.maybePersist` 的落盘线程改 **daemon**（不阻止进程退出）并加 **单飞**（`AtomicBoolean`，同一时刻只有一个 flush）。

### 热路径
- 日志页搜索正则加 `SearchRegexMemo` 缓存：日志流刷新时 `remember` 块随每条新日志重跑，旧写法每次都重新编译 `Regex(kw)`；录制文件名清洗正则提为顶层常量。

## 塔菲逆核 v1.8.55 —— LSP 按字节读帧（非 ASCII 不再错位）+ 虚拟屏按键名/取文件省一次 exec + 正则与请求体热路径

### 修复：LSP 客户端按字符读 Content-Length（含中文时帧界错位）
- 根因：`LspClient` 写侧用 `body.size`（UTF-8 字节数）写 `Content-Length`，读侧却用 `BufferedReader` 按**字符**读 `contentLength` 个字符。
  响应里一旦有非 ASCII（中文 docstring / 诊断 / 路径），字符数 < 字节数，会把下一条消息的头当成正文吃掉 → 帧界错位，
  之后所有补全 / 悬停 / 跳转请求全部超时。
- 修复：读线程改按字节（`BufferedInputStream`）读头部行与正文再 `String(bytes, UTF_8)`；加 32MB 畸形头上限。

### 虚拟屏：`key` 支持按键名
- `taffy_vdisplay` 的 `action=key` 原来只收 `keyCode` 数字。现在也可以传 `key` 字符串：`back / home / enter / del / tab / space /
  esc / up / down / left / right / menu / search / recent / power / volume_up / volume_down / mute / page_up / page_down /
  move_home / move_end / play_pause`（大小写、`keycode_` 前缀、`-` 都可），或单个字母 / 数字。`keyCode` 优先。
- flow / jobsave 脚本步骤同样生效。

### 虚拟屏：取设备侧截图/录屏文件不再多跑一次 `rm` 特权 exec
- `readRemote` 新增 `deleteAfter`：最后一块 `dd … | base64 && rm -f <file>` 顺手删除（`&&` 保留管道退出码语义，失败不删且判失败）。
- `liveFrame`（实时轮询回落，每 350ms 一帧）与 `saveRemote`（shot/wait/waitstable/record）都省掉这次往返；失败路径仍显式清理。

### 性能：请求体与正则热路径
- `McpHttpServer.handleJsonRpcPost`：`readBodyLimited` 已按**字节**硬限长，后面再 `body.toByteArray().size > maxBytes` 是重复的整包编码，已删
  （每个 POST 少一次与请求体等大的 UTF-8 编码/分配）。
- 预编译正则（每次调用重编 → 常量）：`LogcatTools` 的 shell 元字符与 tag 白名单、`CalcEngine` 的 5 条进制/空白正则。
- `NativeExec.tailLog`：`seek` 起点落在多字节字符中间时跳过 UTF-8 续字节，日志开头不再出现 U+FFFD。

## 塔菲逆核 v1.8.54 —— 帧流 stop→start 竞态修复 + 推流失败自动重试 + 缩略图/亮度采样解码 + 正则与十六进制热路径

### 虚拟屏：实时流 stop→start 竞态（「刚连上就断」）
- 根因：`VirtualDisplayStream.stop()` 后马上 `start()`（重开实时、页面与悬浮小窗切换），旧 `readLoop` 线程的 `finally` 会执行全量 `cleanup()` —— 把**新**流的 client socket 关掉、running 置回 false。
- 修复：`cleanup(notify, bySocket)` 只在 `client === bySocket`（仍是当前流）时才动共享状态，否则只关自己的 socket；`readLoop` 循环条件加 `client === sock`（否则 runFlag 被新流重新置 true，旧线程会继续读旧 socket）；`deliver` 回调发现已不是当前流就丢弃（旧帧不覆盖新画面）。

### 虚拟屏：页面与悬浮小窗不再互相抢帧流；推流失败自动重试
- 新增 `VirtualDisplayStream.ownedByOther(owner)`：另一个 owner 在推流时本端**不抢也不轮询**（此前后启动的一方会把前一个 stop 掉，页面「实时」一开悬浮窗就退化到轮询并永久停在轮询）。
- 页面实时模式：推流失败回落 liveFrame 轮询改为**有界**（约 30 轮 ≈ 15s，之后回头重试推流），与悬浮小窗一致；助手偶发超时（冷启动 / 系统繁忙）不会让页面永远停在 2~3fps 轮询。
- 实时状态行识别「other → 悬浮窗」；轮询段的全黑采样同样限频 800ms。

### 性能：截图缩略图按 inSampleSize 采样解码
- `shot`/`flow` 的 `inline=true` 缩略图：原来先整张解码（1080p ≈ 8MB 位图）再缩放；现在先 `inJustDecodeBounds` 读尺寸，按 2 的幂 `inSampleSize` 采样解码后再缩放压缩（内存约 1/4）。

### 性能：脚本亮度断言采样解码 + `ScreenLuma.stats` 整行 getPixels
- `assert type=notBlack|luma` 解码改为按 160 宽采样（32×32 网格样本用不到全分辨率）；`pixel` 仍全分辨率。
- `ScreenLuma.stats` 从「每个采样点一次 getPixel」（32×32 = 1024 次 JNI）改为整行 getPixels（最多 32 次 JNI）；实时页全黑提示与脚本断言共用，一并受益。
- 去掉 `evalAssert` 里被 lowercase 后不可达的 `"notBlack"` 分支。

### 性能：十六进制 / base64 / 正则热路径
- 逐字节 `String.format("%02x")` 统一换查表 `HexCodec.hex`：`IappCrypto.toHex`、`R2DecEngine` 缓存键、`IappDecryptTool.sha256`、`VirtualDisplay.sha256`。
- `VirtualDisplay.readRemote` 的 base64 去空白从逐字符 `filter` 改为字面量 `replace`（每 384KB 块少一次全量拷贝）。
- 每次调用都重新编译的正则提为常量：`RikkaAgentEngine.stripToolCallBlocks` 的 `\n{3,}`、`EngineRuntimeEditSession.editHex` 与 `NativePatchTools` 的 `\s+`。

### 稳定性：隧道启动/停止协程
- `SettingsTunnelPage` 的 `startCfTunnel/stopCfTunnel` 原来用裸 `CoroutineScope(IO).launch`：`tunnel.start/stop` 抛异常会走线程未捕获处理器（进程崩溃）；现在 try/catch 记日志，`onDone()` 切回主线程刷新页面状态。

## 塔菲逆核 v1.8.53 —— 悬浮小窗长按调透明度 + 节点清单筛选 + trace 字节十六进制查表 + 描述同步

### 虚拟屏：悬浮小窗长按标题栏调透明度
- 标题栏长按 550ms（不乱动）→ 循环不透明度 100 → 85 → 70 → 55 → 100%；触发后本次手势吞掉，不会误拖窗口；移动超过 6dp / 抬手会取消长按。
- 透明度持久化到 `vd_prefs/float_alpha`，下次开小窗沿用。通知文案同步（「双击最大化 · 长按调透明度 · ✕ 关闭」）。
- 与已有交互互补：双击标题栏 = 最大化/还原，拖到屏幕边缘 = 自动贴边。

### 虚拟屏：节点清单支持筛选
- 「元素」弹窗（一屏最多 200 个无障碍节点）在节点 > 6 时显示筛选输入框：按文字 / 内容描述 / 资源 ID 不区分大小写过滤；无匹配有明确提示。打开弹窗时清空上次筛选词。

### 性能：unidbg trace 读事件的 hex 编码
- `UnidbgEmulator` 的 TraceRead 回调里原来 `joinToString("") { "%02x".format(it) }` 每字节创建一个 Formatter；新增 `HexCodec.hex(ByteArray)`（查表，零格式化分配），trace 热路径改用它。

### 描述同步
- `taffy_vdisplay` 的 stream/float 描述补上 `throttled` 字段与悬浮小窗手势（双击最大化 / 长按透明度 / 贴边吸附）。

### 全仓系统性排查
- 552 个自有文件规则扫描 + 逐条核对：`removeAt(0)`、`postDelayed`（有 cancelScheduled/removeCallbacks）、Compose 组合期 IO、object 内可变集合、`String.format` 热路径（仅 trace 一处需改）、协程取消语义等 —— 除上述外无新增同类真 bug。

## 塔菲逆核 v1.8.52 —— 帧流背压（客户端忙 → 通知助手停抓帧/编码）+ 悬浮小窗贴边吸附 + 状态显示

### 虚拟屏：帧流背压（带宽/CPU 自适应）
- 之前 App 端「主线程忙就跳过解码」只省了客户端；助手端（设备侧 app_process）仍在满帧率抓帧 + 拷贝 + 缩放 + JPEG 压缩，主线程忙的时候这些全是白烧的 CPU 与电。
- 现在 App 端在 `readLoop` 里统计「drain=true 被连续跳过的帧数」：≥6 帧 → 往 socket 写 1 字节 `'T'`（throttled），
  助手侧 watchdog 线程（本来就一直在读这个 socket 等 EOF）解析 `'T'`/`'R'` → mirror 路径暂停 acquire/编码、png 路径暂停 screencap。
- 主线程把上一帧取走（deliver 执行）时立刻回 `'R'` 恢复 —— **恢复信号放在 deliver 里**：助手被降载后不再发帧，
  `readLoop` 会阻塞在读上等不到下一帧，放在读循环里恢复会死锁。
- `VirtualDisplayStream.status()` 增加 `throttled`；虚拟屏页实时行显示「· 降载中」。

### 虚拟屏：悬浮小窗贴边吸附
- 松手时窗口已贴到屏幕左右边缘（≤24dp）→ 吸附到最近边（中间位置不动），不会留一条缝、也不会一半挂在屏外。

### 全仓系统性排查
- 552 个自有文件规则扫描 + 逐条核对：`removeAt(0)` 队列（均为有界小列表）、`postDelayed`、Compose 组合期 IO、object 内可变集合、协程取消语义等 —— 无新增同类真 bug。

## 塔菲逆核 v1.8.51 —— 脚本 state 单次读 + 报告截图异步解码 + 编辑器基线/死代码清理 + 虚拟屏脚本变量补全

### 虚拟屏
- `taffy-vd.sh` 的 `state_dump`：原来调 8 次 `kv`（每次 sed+head 两个进程），UI 每 4s 的 `snapshot` 光这段就要 fork 十几次；改为一次读整份 state 文件后统一输出（字段、顺序与原来完全一致）。
- `VirtualDisplayJob` 的步骤变量：脚本自带 `pkg` 自动注入 `{{pkg}}`（jobrun 没显式传 pkg 时步骤里也能用 `{{pkg}}`；显式 overrides 仍然优先）。

### 性能 / UI 卡顿
- 后台自动化「最近一次运行报告」的截图缩略图：原来是 `remember(p) { BitmapFactory.decodeFile(p) }` 在主线程组合期解码（1080p 截图 ~20-50ms/张，一次打开好几张直接把点击卡住）→ 改为 `produceState` + `Dispatchers.IO` 异步解码。
- 编辑器行级改动标记的基线读取 `EditorDiffMarks.latestBackupText`：每 400ms 被调一次，原来每次都 `listFiles` 扫一遍备份目录；新增「上次命中的文件还在且 mtime/size 未变」的快速路径（直接返回缓存，不再扫目录）。

### 代码规范
- 清理编辑器换 CM6 后遗留的死代码：`CodeHighlighter` 里基于 AnnotatedString 的 `highlight` / `highlightWithPack` / `highlightLine` / `highlightPackLine` 及配色/关键字表（约 250 行，全仓已无调用方，仅保留 `Lang` 枚举与编辑器仍在用的 `activePack` / `useDarkPalette`）。

### 全仓系统性排查
- 552 个自有文件规则扫描 + 逐条核对：`while(true)` 轮询、队列 `removeAt(0)`、Compose 组合期 IO/解码、object 内可变集合的并发访问（`AgentRuntime.textBuf` 已由 `synchronized(s)` 覆盖、`FloatConsoleService.logLines` 仅主线程）、协程取消语义等 —— 除上述外无新增同类真 bug。

## 塔菲逆核 v1.8.50 —— 虚拟屏脚本三处修复 + 悬浮小窗双击最大化 + 帧流跳过解码 + trace 缓冲并发/性能修复 + 全仓排查

### 虚拟屏：控制脚本 taffy-vd.sh 的三处真 bug
- `main_task_pkgs` 的 `sed '/^Display #0 /,$p'` 会一直取到文件末尾 —— 把虚拟屏（及其它 display）上的任务也当成「主屏已有的任务」，`park` 据此选恢复目标时可能选到虚拟屏里的包。改为 awk 只在 Display #0 段内取。
- `stop` 里先 `rm -f "$S"` 再 `kv stayon`：state 文件已删 → 恒为空 → `svc power stayon false` 的恢复逻辑永远不执行（开过「保持亮屏」后停屏，充电常亮等设置可能残留被改）。改为删 state 前先把 stayon 读出来。
- `stop` 清理虚拟屏任务的 `while read` 循环里，`cmd activity task remove` / `am force-stop` 没重定向 stdin → 可能吃掉循环的标准输入（后面的任务被跳过）。加 `< /dev/null`。

### 虚拟屏：悬浮小窗双击标题栏最大化 / 还原
- 标题栏双击 → 窗口放大到屏幕 94%×86% 居中（折叠态双击会先按折叠前高度展开再最大化）；再次双击还原到最大化前的宽高与位置。
- 双击后本次手势剩余事件吞掉，不会顺带把窗口挪走；通知文案提示新交互。
- 还原后恢复「按画面比例自动定高」（除非先前手动拖过右下角缩放手柄）。

### 性能：帧流「主线程忙就连解码都省」
- `VirtualDisplayStream.readLoop`：上一帧还在主线程队列里（drain=true）时，新到的一帧**不再做 JPEG 解码**、直接丢弃 —— 解码 + 位图分配（540x1200 ≈ 2.6MB/帧）是客户端最贵的一环；画面始终是最新那一帧。

### 并发 + 性能：unidbg trace 事件缓冲
- hook 回调（emulator 线程）原来无锁 `traceEvents.add()`，而 `sessionTraceEvents` / `sessionTraceClear`（MCP 线程）持 `live.lock` 读/清 → 两个线程同时改同一个 `ArrayList`（size 中途变化会越界 / 并发修改）。新增独立的 `traceLock`，写入 / 读取 / 清空都在锁内。
- 10 万条满时每条事件一次 `removeAt(0)`（每次 memmove 10 万个引用，trace 热路径慢一个量级）→ 改为每批 4096 条 `subList(0, 4096).clear()`，摊销 O(1)。

### 其它
- `VdStreamMain.FrameReader`：buffer 比 `rowStride*h` 短导致最后一行取不满时，行缓冲尾部是上一行的残留 → 尾部清零。
- `VdStreamMain.tryPng`：screencap stdout 排空缓冲改为复用（原来每帧 new 1KB）。
- 虚拟屏页面 `failText`：`error` 是 `{code,message}` 对象时原来会被 `optString` 成整串 JSON 显示 → 正确取 code/message 再映射中文提示。

### 全仓系统性排查
- 552 个自有文件规则扫描 + 逐条核对：`while(true)` 轮询（均前台门控或有界等待）、`runBlocking`、队列 `removeAt(0)`、`SimpleDateFormat`、函数内 `Regex(` 热路径、Compose 同步 IO、协程 `launch`/`runCatching` 取消语义等 —— 除上述外无新增同类真 bug。

## 塔菲逆核 v1.8.49 —— 帧流管线降载（零逐帧分配 + 丢旧帧）+ 页面重组隔离 + 补齐 v1.8.48 漏合

### 修补 v1.8.48 漏合的两处（关键）
- `VirtualDisplayStream` 的握手尺寸解析（`mode|note|WxH` → `deviceWidth/deviceHeight`）、`start()` 重置、`status()` 宽高在 v1.8.48 提交里漏合了（同文件多处编辑互相覆盖）→ 上一版 `deviceWidth` 恒 0，实时帧的触控坐标换算没真正生效；本版补齐。
- `VdStreamMain` 的 png 兜底「首帧后才握手（带尺寸）+ 删当前端口的临时文件」同样漏合 → 本版真正落地。

### 帧流管线降载（性能）
- `VdStreamMain`：新增 `FrameReader`（源位图 / 紧排直缓冲 / 行缓冲复用 —— 原来每帧新建 1080x2400≈10MB 位图 + 同大小直缓冲）与 `FrameEncoder`（固定缩放位图 + Canvas + Paint + ByteArrayOutputStream 复用，`writeTo(out)` 直写不再 `toByteArray()` 多拷一遍）。60fps 下原每秒 GB 级分配消失，助手进程 GC/CPU 明显下降。
- `VirtualDisplayStream` 客户端：读缓冲复用（不再每帧 `new ByteArray(len)`）；帧投递改为**只保留最新一帧** —— 主线程忙时旧帧直接丢弃，不在 Handler 队列堆积（每帧一个 ≈2.6MB 位图，队列一长延迟和内存一起炸）。

### 虚拟屏页面重组隔离（性能）
- 帧位图从顶层 composable 的 `var bitmap by remember` 收成 `frame: MutableState<Bitmap?>`，顶层不在组合期读值；全屏对话框抽成 `VdFullViewDialog(frame, zh)` 子 composable 内部读 State。
- 之前页面顶层 `if (fullView && bitmap != null)` 每帧读 bitmap → 30~60fps 实时显示时整页（1700 行）每帧重组一遍；现在只有画面区随帧重组。

### 其它
- `taffy_vdisplay action=stream` 描述同步（宽高 / 镜像失败原因）。

### 全仓系统性排查
- 552 个自有文件（含测试/构建/文档）规则扫描 + 逐条核对：`pointerInput` key、`while(true)` 轮询（均有前台门控或短暂有界等待）、`runBlocking`、`readText/readBytes`、空 catch、`!!`、字符串循环拼接 —— 除上述外无新增同类真 bug。

## 塔菲逆核 v1.8.48 —— 虚拟屏后台独占操控（不抢主屏）+ 实时画面触控修复 + 按屏无障碍 + 全仓排查

### 虚拟屏：实时画面里直接操控（两处真 bug）
- **实时帧流触控坐标错位**：帧流把画面下采样到 maxWidth（360/540/720px），页面与悬浮小窗却拿「位图尺寸」当设备坐标算落点 → 点按/滑动只落在屏幕左上角一小块。`VdStreamMain` 握手改为 `mode|note|WxH`（带虚拟屏真实尺寸），`VirtualDisplayStream.deviceWidth/deviceHeight` + `VdViewMap.toDevice(..., dw, dh)` 按真实尺寸换算（`VirtualDisplayViewTest` 新增回归）。
- **实时画面里点不动/滑不动**：画面区的 `pointerInput(bmp, vmMode)` 把每帧都变的 Bitmap 当 key → Compose 每帧取消并重启手势协程，按下还没抬手就被打断。改为 `pointerInput(vmMode)` + `rememberUpdatedState(bmp)`，手势不再被帧刷新重启。

### 虚拟屏：后台跑应用，手机不会被切到该应用前台
- `launch` 不再用普通 `am start --display`：主屏已有同包任务时系统会「复用」到主屏那个任务上（手机就被切到该应用前台）。现在：主屏有同包任务 → `-f 0x10800000`（NEW_TASK|MULTIPLE_TASK）在虚拟屏起**新**任务；单实例应用仍复用主屏任务 → 结束主屏那份再投虚拟屏；仍不在虚拟屏 → 把落在别处的任务 `move-stack` 搬回；返回 `ISOLATED=stopped_main|moved_from_*`。
- `cur_disp` / `locate` 永不再返回 display 0：以前该包在主屏也是前台时注入会打到主屏（点到用户手机上的界面）。注入/等待/截图/无障碍命令一律锁定虚拟屏自己的 display。
- `stop` 前先收拾虚拟屏上的任务（只在虚拟屏跑的直接 `am force-stop`，主屏也有同包的只按任务移除）：销毁 display 时系统可能把任务搬回主屏，关掉虚拟屏后手机突然被切到那个 App。
- 新增 `reclaim`（工具 action + 页面「拉回虚拟屏」按钮）：把掉到主屏/别的屏的某包任务搬回虚拟屏。
- 页面文案说明：在虚拟屏里启动/操控只作用于虚拟屏，不会把手机切到该应用。

### 虚拟屏：按文字操作读的是「虚拟屏」而不是主屏
- Android 11+ 的 `uiautomator dump --windows` 按 `<display id="N">` 输出所有屏的层级；`taptext / waittext / uilist / ui` 改为只抽目标 display 那一段（以前普通 dump 永远只给 display 0 的主屏层级 → 拿主屏节点坐标去点虚拟屏，点错/找不到）。老系统无 `--windows` 时原样退回旧行为。

### 虚拟屏：其它修复
- `VdStreamMain` 的 png 兜底 `finally` 还在删旧固定路径（`.taffy-vd-stream.png`），按端口命名后的临时文件从不清理 → 改为删当前路径。
- png 兜底改为解出第一帧后再握手（握手里带位图尺寸），不再先发握手再空转。

### MCP
- `taffy_vdisplay` 新增 `reclaim` action；`action=stream` 返回宽高（width/height）；工具描述与参数说明同步（launch 隔离、按屏无障碍、注入不打主屏）。

### 全仓系统性排查
- 扫 464 个自有文件（含脚本/构建）：`pointerInput` key 是否会随高频状态（帧/缩放）重启手势、`runBlocking`、`input`/`am start` 是否漏 display、`.commit()` 等新规则逐条核对；除上述虚拟屏问题外无其它同类真 bug（`runBlocking` 7 处均有界或在 IO/Service 进程内；其它 `pointerInput` 的 key 变化不发生在手势过程中）。

## 塔菲逆核 v1.8.47 —— 帧流画质预设（省流/均衡/清晰）+ 镜像失败原因上屏 + 小窗随屏自关 + 全仓排查

### 虚拟屏：帧流预设（MCP / 页面 / 悬浮小窗共用）
- `VirtualDisplayStream.Profile`：`saver`（省流 15fps · JPEG q60 · 360px）、`balanced`（均衡 30fps · q75 · 540px，默认）、`sharp`（清晰 60fps · q88 · 720px），持久化在 `vd_prefs/stream_profile`。
- 页面实时显示下方新增「画质」预设 chips（切换即重启帧流）；悬浮小窗读取同一预设（宽度上限 540px，避免小窗无意义拉高带宽）。
- `taffy_vdisplay action=stream` 新增 `streamProfile` 参数（`saver|balanced|sharp`，非法值报 `INVALID_ARGUMENT`），返回当前 `profile` 与 `profiles`（含 fps/quality/width）。

### 虚拟屏：镜像失败原因可诊断
- `VdStreamMain.tryMirror` 记录失败原因（`no_display_info` / `bad_size` / `no_first_frame` / 异常类与消息），退回 screencap 兜底时握手改为 `png|<原因>`。
- `VirtualDisplayStream` 解析 `mode|note`（握手长度上限 32→256），新增 `note` 字段（也进 `status()`）；页面在兜底模式下用红字展示「镜像不可用，已退回 screencap 兜底：<原因>」。

### 虚拟屏：bug 修复
- **镜像握手后异常不应再回落 png 重发握手**：`tryMirror` 握手已发出后抛异常，原实现返回 false 会让 `tryPng` 再发一次握手，App 端按帧协议会把握手字节当帧长解析；现在握手后异常直接收尾返回 true。
- **兜底临时文件按端口命名**：`/data/local/tmp/.taffy-vd-stream.png` → `.taffy-vd-stream-<port>.png`，避免多条帧流/反复重启时互相覆盖。
- **悬浮小窗随虚拟屏自关**：帧流起不来且原因为 `not_running/no_display/disabled` 时小窗 `stopSelf()`；回落轮询连续 8 次拿不到帧时查询 `VirtualDisplay.status` 的 `running`，已停止则自关（不再空转轮询）。

### 全仓系统性排查（本轮）
- 新规则扫描 405 个自有源文件：`.commit()` 仅 `core/FullBackup.kt` 一处（IO 线程内，合理）；`runBlocking` 7 处全部有界/在 IO 或 Service 进程内；根包 UI 文件无 `runBlocking`、无 composable 内阻塞调用；无新增真 bug。

### 发布维护
- RELEASE_NOTES 精简为最近 10 个版本（原 116.9k 字符逼近 GitHub 125k 发布正文上限）。

## 塔菲逆核 v1.8.46 —— 帧流归属修复 + 实时画面主线程降载 + stream 状态查询 + 全仓系统性排查

### 修复：页面与悬浮小窗共用帧流时的互相误停
- `VirtualDisplayStream` 新增归属 token：`start(..., owner = …)` / `stop(owner)` / `isOwner(owner)`；
  - 以前任一方退出/暂停都会无差别 `stop()` 把另一方的帧流也掐掉（另一方停在「以为还在跑」的状态，
    甚至把自己的无主 `stop()` 落在一段刚起的新流上）。现在只停自己持有的流，另一方的新流不受影响。
- 页面（`streamOwner = remember { Any() }`）与悬浮小窗（`streamOwner = Any()` 字段）全部改为带 owner 的调用；
  流存活判断也改用 `isOwner(owner)`，被别人接管时立即感知并回落轮询。

### 性能：实时画面主线程降载
- 实时帧流回调里每帧都会调用 `ScreenLuma.looksBlack`（32×32 网格 = 1024 次 `getPixel`）——
  30~60fps 下等于主线程每秒 3~6 万次像素采样。现改为最多每 800ms 采样一次（黑屏提示不需要逐帧刷新）。

### MCP：帧流状态可查询
- `taffy_vdisplay action=stream`：返回 `{running, fps, mode, error, lastFrameAt}`（mode 为 mirror / png），
  虚拟屏总开关关闭时仍允许查询（只读）；工具描述与 schema 同步。

### 全仓系统性源码级排查（405 个文件，6.6MB）
- 新增规则扫描并逐条核对：
  - `LaunchedEffect(Unit)` 闭包内引用 composable 参数（过期捕获）→ 1 处（设置页「打开编辑器」路由），属预期；
  - `onClick = {}` 假可点 → 1 处（`TypeChip` 已显式 `enabled=false` 并指回配色），1 处设计稿示例按钮，其余是注释；
  - `URL.openConnection/openStream` 无超时 → 0 处（项目统一走 OkHttp/自有客户端）；
  - 函数内新建 `OkHttpClient()` → 0 处；
  - composable 内非 remember 的 `getSharedPreferences` → 6 处均为事件回调 / `LaunchedEffect` 内部一次性读取，不在重组路径上。
- 结论：本轮扫描无新增确凿 bug。

---
## 塔菲逆核 v1.8.45 —— 高帧率虚拟屏帧流（镜像/兜底）+ 自定义视图宽高 + 全仓同类问题复核

### 高帧率实时显示：设备侧推流（不再是「一帧一次 shell 往返」）
- 新增 `core/VdStreamMain`（设备侧助手，app_process 以 shell/root uid 运行）：
  - **mirror 路线**：反射 `SurfaceControl.createDisplay/setDisplaySurface/setDisplayProjection/setDisplayLayerStack`
    把虚拟屏 layer stack 镜像到进程内 `ImageReader(RGBA_8888)`，屏幕更新即出帧（理论跟刷新率一致），
    `acquireLatestImage` 自动丢旧帧保低延迟；
  - **png 兜底**：镜像不可用时退回逐帧 `screencap -d <id> -p <tmp.png>`（约 4~8fps，仍远快于旧方式）；
  - 帧在设备侧下采样到 maxWidth（默认 540，小窗 480）并压 JPEG（质量 75），按 `[4字节长度][JPEG]` 写回。
- 新增 `core/VirtualDisplayStream`（App 侧）：127.0.0.1 临时 ServerSocket + 特权通道后台拉起助手
  （`sh -c "setsid sh -c \"CLASSPATH=<apk> app_process ...\" ... &"`，兼容 ShizukuUserService 的
  `sh -c` 解析与 RootShell 的 su 会话），读帧解码后主线程回调 Bitmap；握手回报当前路线
  （mirror / png），可测帧率，异常自动收尾。
- 页面「实时显示」：优先帧流（状态行显示 `实时 N fps · 镜像/兜底`），帧流起不来回落原 liveFrame 单飞轮询
  （显示 `实时 · 轮询`）；关闭开关/离开页面/切后台都会停流并关掉助手进程。
- 悬浮小窗同样接入帧流（`maxWidth=480`，暂停时断流省资源，恢复重连；流断自动回落 liveFrame 轮询）。
- ProGuard 保 `VdStreamMain` 类与 `main` 方法（R8 裁剪/改名会让 app_process 找不到入口）。

### 自定义视图大小（不只是比例）
- 自定义模式新增**视图宽高独立调节**：`宽−` / 当前宽度（或「满宽」）/ `宽+`、`高−` / 当前高度 / `高+`、`复位`；
  宽度 0 = 铺满可用宽度，宽 160~1200dp、高 160~1600dp，`vd_prefs/view_w`、`view_h` 跨次记住。
- 自定义模式框体因此变成用户指定尺寸（BoxWithConstraints 居中），双指缩放/平移与单指点按/滑动映射不变。

### 全仓同类问题复核
- 重新抓取 403 个源文件（7.2MB）跑模式扫描：
  - suspend 函数内 `catch(Exception|Throwable)` 吞取消：仅剩 SSE/网关写心跳失败等 6 处「观察者回调」，
    均非可取消挂起链，无同类漏洞；
  - `runCatching` 内挂起调用：6 处均为非挂起工具函数/`runBlocking` 包装，误报；
  - 单引用函数（「写了没接线」特征）：10 处均为历史已登记保留或测试引用，本轮不盲删。

---
## 塔菲逆核 v1.8.44 —— 虚拟屏实时显示 + 自适应/自定义视图 + 悬浮小窗（小窗模式）

### 实时显示
- 画面卡片新增 **「实时显示」** 开关（与 3s「自动」刷新互斥）：
  单飞循环「一帧取完再取下一帧」；静止画面设备侧只回 `UNCHANGED=1`（不整帧回传，也不会把特权 shell 打满），
  画面一变立刻下载并刷新；开启时行内显示实时帧率（`实时 N fps`）。
- 新增 `VirtualDisplay.liveFrame(ctx, pkg)`：设备侧 md5 去重 + 固定覆盖写 `<shotDir>/live.png`
  （不产生一堆临时截图、不进 pruneShots 计数）。
- 截图分块 `CHUNK` 160KB → 384KB（base64 约 512KB，仍在 binder 1MB 限额内）：
  一帧整帧下载的 shell 往返次数降到 1/3，实时与普通截图都受益。

### 自适应视图与自定义视图
- 新增纯函数 `core/VirtualDisplayView.kt`（`VdViewMode` / `VdViewMap` / `VdView.mapFor`）：
  - **适应**（自适应，默认）：等比完整显示、居中留黑边；
  - **填满**：等比裁切铺满视图框；
  - **拉伸**：非等比拉满；
  - **自定义**：在适应基础上缩放 50%~600% + 平移（双指缩放/双指拖动，另有 − / + / 复位 按钮）。
- 点击/滑动落点映射统一走 `VdView.mapFor().toDevice()`（裁剪/拉伸/缩放下都准确定位到设备画面像素）；
  视图模式跨次打开记住（`vd_prefs/view_mode`）。
- `remoteTouch` 支持多指：双指（仅自定义模式）缩放平移并吞掉事件，单指仍是 tap/swipe。
- 新增单测 `VirtualDisplayViewTest`（7 条：模式回退/各模式映射/裁剪/缩放平移/越界夹紧/零输入安全）。

### 悬浮小窗（类似系统小窗模式）
- 新增 `service/VirtualDisplayFloatService`（前台服务，`TYPE_APPLICATION_OVERLAY`，specialUse）：
  - 实时刷新虚拟屏画面（复用 `liveFrame`）；首次拿到画面按比例自动定高（手动调过尺寸后不再自动改）；
  - 标题栏拖动移动（带屏幕边界夹紧）；右下角 ◢ 拖动调节大小（120dp~92% 屏宽/高）；
  - ▁ 收起成标题条（再点恢复原高度）；⏸ 暂停/继续实时刷新；✕ 关闭；
  - 在小窗画面上点按/拖动 = 直接向虚拟屏注入 tap/swipe（与页面共用 `VdView` 映射公式）；
  - 虚拟屏总开关关闭时自动停止小窗。
- 页面：画面卡片新增「悬浮窗」开关（无悬浮窗权限时提示并跳到系统授权页）；关闭虚拟屏总开关时一并关小窗。
- MCP：`taffy_vdisplay action=float floatOn=true|false`（未授权返回 `overlay_permission_required`）。
- Manifest 注册 `VirtualDisplayFloatService`（specialUse 子类型说明）。

### 维护
- 清理 GitHub 旧 Release / 旧 tag（只保留最新版）。

---
## 塔菲逆核 v1.8.43 —— 虚拟屏总开关（单独启用/关闭）+ 广告/后台/MCP 联动 + 全仓同类问题排查

### 虚拟屏可以单独启用或关闭（深度融合）
- 新增设置项 `SettingsStore.virtualDisplayEnabled`（默认开启）与 `VirtualDisplay.isEnabled(ctx)`。
- 虚拟屏页（设置 → 虚拟屏）状态卡新增 **「启用虚拟屏功能」** 开关：
  关闭后本页只保留开关与提示（轮询 / 自动截图 / 操作按钮全部停用），并停掉正在跑的后台脚本与虚拟屏本身；
  关闭态不做任何特权 shell 调用（直接清空界面状态，`status` 不让它触发部署）。
- 与 MCP 工具广告联动：`ToolAdvertise.effectiveDisabled(base, virtualDisplayEnabled)` 把 `taffy_vdisplay`
  视为禁用（**不写进** `settings.disabledTools`，重新打开开关立即恢复）。服务端 `tools/list`、统一模式清单、
  `taffy_tool_find` 的 advertised 标注与 `advertisedCount`、工具清单页与设置页的「客户端可见 N」全部走同一份口径；
  会话缓存键也带上开关状态（关/开后立即刷新，不会返回旧列表）。
- `taffy_vdisplay` 关闭态调用：查询与清理动作仍放行（`status`/`diag`/`info`/`log`/`templates`/`jobs`/`jobget`/
  `jobstatus`/`joblog`/`jobstop`/`jobrm`/`watchlist`/`watchrm`/`watchtoggle`/`stop`），其余返回 `VDISPLAY_DISABLED`
  并附 nextActions；`status` 在关闭态直接返回 `{enabled:false, running:false}`，不触发脚本部署。
- 后台日志监听：`ensureStarted` 与 `loop` 两处都看开关 —— 关闭时线程不读 logcat（保留线程，重新打开自动继续）。
- 设置快照 / 配置补丁 / `flatKeys` 都支持 `virtualDisplayEnabled`。

### 测试
- `ToolAdvertiseTest` 新增 `virtualDisplaySwitchHidesToolWithoutMutatingUserDisabled`：
  关闭时不修改原始禁用集合、重新打开恢复、与手动禁用叠加不重复。

### 全仓同类问题排查（源码级）
- 复核历史已修 bug 类型的同类模式：
  - `suspend fun` 内 `catch(Exception|Throwable)` 吞取消 —— 61 处逐一核对，`GitHubUpdateManager`/`FullBackup`
    等均已显式 rethrow `CancellationException`；
  - `runCatching { ... }` 内调用挂起函数 —— 6 处均为非挂起工具函数或 `runBlocking` 包装，误报；
  - `listFiles()` 未判空、`readText()/readBytes()` 无上限、共享 `SimpleDateFormat` —— 自有代码无新增命中
    （`StreamLimits` 已有统一有界读入口）；
  - 分析页视图仍由 `key(tools.sharedWorkspaceId)` 包裹，跨文件状态不会串。

### 文档
- `docs/virtual-display.md` 新增「总开关：可以单独启用或关闭」章节。

---
## 塔菲逆核 v1.8.42 —— 虚拟屏「问 AI」闭环 + 控件可点标注

### 虚拟屏 → AI 对话（深度融合）
- 虚拟屏页面（应用运行区）新增 **「问 AI」** 按钮：拉一次当前屏的 `uiList`（前 40 个节点，含坐标与是否可点），
  连同包名 / 显示器号 / 最近截图路径，拼成一段「当前画面」提示词，投进 AI 对话页并自动发送
  （切到 AI 标签后直接开始回答，不需要复制粘贴）。
- 新增跨页通道 `ChatBridge.pending`：ChatPage 进入组合后消费并按原样送入现有的发送流程；
  若模型正在流式输出，最多等 20s 再发（避免用户消息被丢弃）；首次进入的会话恢复不会覆盖刚发的消息。
- 提示词构建抽成纯函数 `UiTree.screenPrompt(pkg, displayId, nodes, shotPath)`，新增单测。

### 控件层级：可点标注
- `taffy-vd.sh` 的 `ui_nodes` 额外解析 XML 的 `clickable` 属性（第 5 列 0/1）；
  `UiTree.Node` 新增 `clickable` 字段并写进 `uilist` JSON；元素弹窗里可点节点标「可点」。
- `UiTreeTest` 覆盖：第 5 列解析、clickable→JSON、screenPrompt 输出格式（含 [可点] 标记）。

### 负载
- 日志触发监听：脚本是否存在改为 15 秒缓存一次（原来每个监听每一跳都读一次 job 文件）。

---
## 塔菲逆核 v1.8.41 —— 虚拟屏报告内嵌截图 + 触发来源透传 + 动画加速开关 + 全仓取消安全收口

### 虚拟屏
- **运行报告内嵌截图**：`jobreport` 新增 `shots` 数组（报告中引用的截图 → 本地路径/大小，文件存在才给），
  「最近一次运行报告」弹窗里直接横滑显示缩略图（原来只有文件名）。
  报告生成与解析抽成纯函数 `VirtualDisplayReport.shotNames / shotsInMarkdown`，新增单测覆盖。
- **触发来源透传**：`jobrun` 支持 `note` 备注（≤120 字），日志触发自动填「日志触发「关键字」」；
  备注经 `Run` → `RunSummary` 写入任务历史摘要（任务页 / 首页「最近」一眼看出这次是谁触发的）。
- **动画加速开关（`anim`）**：把系统窗口/过渡/动画时长缩放设为 0（自动化更稳更快），原值存设备侧
  `.orig_anim`，`anim animOn=false` 或 `stop` 时自动恢复。对应 `taffy_vdisplay` 的 action=anim。
- **记住上次包名**：虚拟屏页面的包名存 `vd_prefs`，重开 App / 重进页面自动填上次的应用。

### 全仓取消安全
- 扫描全仓 `runCatching { withContext(Dispatchers.IO) ... }` 类「把协程取消吞成业务失败」的写法，
  把 11 处换成 `runCatchingCancellable`（LogsTab / SettingsBackupRestorePage ×4 / SettingsEditorPage ×2 /
  SettingsExtensionsPage / SettingsStatsPages ×2）：页面切走/退出时取消会正确上抛，不再继续写已销毁的 UI 状态。

---
## 塔菲逆核 v1.8.40 —— 虚拟屏实现完整排查：16 处修复 + 后台自动化收口

这一版把虚拟屏整条链路（工具层 → 执行器 → 日志触发 → 设备脚本 → 宿主 → 页面）逐文件过了一遍，
修掉的是「会让你以为它成功了 / 数据会被悄悄改掉 / 后台其实没在跑」这一类问题。

### 工具层（taffy_vdisplay）
- **waittext 失败不再被盖成 ok=true**：改走统一 reply() 收口（dump_failed / no_display 现在如实报错）；
  until=activity 的失败也不再返回裸字符串 error。
- **shot inline 大图也能"看见"**：PNG 超过 512KB 时附一张 ≤540px 的 JPEG 缩略图
  （thumbnailBase64 / thumbnailWidth / thumbnailHeight / thumbnailMime），模型不用先读文件就能看这一屏。
- **jobreport / jobstatus 重启后仍可查**：jobreport 不传 runId 时从磁盘上最新报告兜底；
  jobstatus 传历史 runId 时从 run-<id>.meta.json 还原状态（fromDisk=true）。
- flow 超过 20 步时返回 truncated 计数（不再静默截断）。

### 执行器（VirtualDisplayJob）
- **报告头部「开始」不再永远是「-」**：statusOf 补 startedAt / endedAt。
- **expect found / notfound 不再沿用旧值**：每步都会重置 lastFound（上一步没有 found 字段就是 false）。
- **增量日志不再丢条目**：joblog 截断到 limit 时 seq 取「最后一条已返回日志」的序号，
  下次从那里继续拉；原来会直接跳过没展示的部分。
- **覆盖保存不丢元数据**：jobsave 覆盖已有脚本时保留 vars / lastStatus / lastRunAt。
- **脚本文件读写加锁 + 原子写**：save / touchJob / remove 共用一把锁，touchJob 也走 tmp+rename，
  与 UI 编辑保存并发不再互相覆盖。

### 日志触发（VirtualDisplayWatch）
- **无通道 / 取日志超时不再让监听一上来就误触发**：prime 失败不算已初始化，下一次再建基线。
- **读改写整段加锁**：add / remove / toggle / touch 并发不再丢监听、丢计数。
- **空闲近零开销 + 重启后继续生效**：没启用的监听时 5 秒才醒一次，watches.json 没变不重新解析；
  后台线程在 Application 启动时就拉起（不用先进虚拟屏页）。
- 老 ROM 的 logcat 不支持 `-t N` 时回退 `logcat -d -v brief | tail -n 150`。

### 设备端脚本（taffy-vd.sh）
- **stop / screenon off 只在真的开过「保持亮屏」时恢复**：不再把用户原本的充电常亮 / 息屏时间改掉；
  恢复 screen_off_timeout 前校验是数字（settings 返回 null 不会写坏）。
- **等待按真实时间计时**：wait / waitstable / waittext 原来按固定步长累加，
  dump 要 1~3s 时实际等待会远超 timeoutSec（waittext 甚至会被上层超时杀掉）——现在都按 date +%s 计时。
- **launch 的 activity 容错**：`.MainActivity`、`com.pkg.MainActivity`、裸类名都能正确定位。
- **record 启动校验进程存活**：screenrecord 立刻失败不再假报 OK=true。
- cur_disp 在包名命中但 display 为空时继续走 locate 兜底；USAGE 串补全。

### 录制（record）
- recordStart 预估体积超过 48MB 回传上限时直接明确拒绝 `record_too_large`（带预估/上限/hint），
  而不是录完拿不回来；recordStop 返回 {ok,file,bytes} 或明确错误码
  （no_recording / record_empty / record_too_large / record_fetch_failed）。

### 宿主（VirtualDisplay.kt）
- 首次截图失败不再把 shotSeen 置位（之前失败后因设备侧 md5 缓存可能一直返回 unchanged，界面永远空白）。
- deploy 的 push 改成临时文件 + mv 原子落盘（写一半失败不留残缺 jar）。

### 页面 UI
- 自动化卡片的协程 scope 随页面销毁取消（原实现每次进出泄漏一个永不取消的 scope）；
- **跑完/停止后按钮立刻可用**（原来必须点「收起」才能再跑）；回到页面自动接上正在后台跑的脚本进度；
- 保存录制脚本失败不再清空录制步骤（错误会显示出来）；
- 元素弹窗每次打开清空上次错误；perform / 状态轮询改用 runCatchingCancellable（取消不再被当成失败）；
- 文本输入提示更新（非 ASCII 会按当前输入法走 ADBKeyboard 广播）；启动后统一由 perform 首次截图（去掉被 busy 挡掉的无用 takeShot）。

---
## 塔菲逆核 v1.8.39 —— 日志触发：有事才跑

### `watchadd / watchlist / watchrm / watchtoggle`

周期巡检是「到点跑」，日志触发是「有事才跑」：

```json
{"action":"watchadd","jobId":"xxx","keyword":"FATAL EXCEPTION","intervalSec":5,"cooldownSec":30}
```

- 每 `intervalSec`（2~300s）取最近 150 行 logcat 匹配关键字（不区分大小写）；
- 命中**新**行（与上次命中行不同）+ 不在冷却期（`cooldownSec`）+ 虚拟屏没有脚本在跑 → 自动 `jobrun` 指定脚本；
- 新增监听先记下「当前最后一条命中行」作基线，不会因尾部历史日志一上来就触发；
- 触发次数 / 上次触发时间 / 上次命中行落盘 `files/vd-jobs/watches.json`，进程重启不丢；
- 后台 daemon 线程（`taffy-vd-watch`）1 秒一跳，按每条监听自己的间隔取日志；
  App 进程存活期间生效，`watchlist` / `watchadd` 自动确保线程已启动。

### 虚拟屏页「日志触发」区

「后台自动化」卡片里新增一段：列出所有监听（关键字 → 脚本、检查间隔、冷却、已触发次数、开关、删除），
点「添加」弹窗填关键字 / 间隔 / 冷却并横向选一条脚本。

### 可测性

- 命中匹配抽成纯函数 `VirtualDisplayScript.pickHit(lines, keyword)`（取最后一条命中、忽略大小写、
  空关键字/空列表返回 null），新增单测覆盖。

## 塔菲逆核 v1.8.38 —— 周期巡检：脚本自己按时跑

### `jobrun` 周期运行（intervalSec / rounds / keepGoing）

不用再每次手点「运行」——一条脚本可以按间隔自己反复跑：

```json
{"action":"jobrun","jobId":"xxx","pkg":"com.demo","intervalSec":30,"rounds":0,"keepGoing":true,"maxSec":1800}
```

- `intervalSec`：轮间间隔秒；`rounds`：总轮数（`0` = 不限，直到 `jobstop` / `maxSec`）；
- `keepGoing`：某一轮失败后是否继续下一轮（默认 `false` = 失败即停）；
- 每轮都从第一步重新跑（变量重置、内置变量刷新），`joblog` 会记「第 N 轮结束，Xs 后开始第 N+1 轮」；
- 轮间等待按 200ms 切片轮询 stop → `jobstop` 立刻生效，不等满整个间隔；
- `jobstatus` 新增 `round / rounds / intervalSec / nextRoundAt`。

### 虚拟屏页：脚本行多了「⟳ 周期运行」

点 ⟳ 弹窗填间隔（秒）、轮数（0=不限）、「某一轮失败后继续」开关 → 开始巡检。
运行行会显示「等待下一轮 · 第 2 轮」，进度、日志、停止按钮照旧；巡检上限 60 分钟。

### 一并修掉 / 加固

- 周期运行的一轮「跑完之后做什么」抽成纯函数 `VirtualDisplayScript.nextRound`（DONE / FAIL /
  NEXT / NEXT_AFTER_FAIL），有单测覆盖成功、失败、keepGoing、无限轮次四种边界；
- 结束报告与 `onRunFinished` 回调在周期模式下只在**整段运行结束**时发一次（不是每轮一条任务记录），
  任务历史仍是一条「虚拟屏 · 脚本名」卡片，摘要带最终轮次的状态。

## 塔菲逆核 v1.8.37 —— 后台脚本进任务历史 + `expect found`

### 深度融合：虚拟屏脚本运行 = 任务记录

后台脚本（无论 UI 跑的、MCP 跑的、还是多智能体编排跑的）结束时会写进任务历史：

- 任务页 / 首页「最近」出现「虚拟屏 · 脚本名」卡片（kind=`vdisplay`，图标 ▶，标签 `VD`），
  副标题是运行结果摘要：`完成 · 6/6 步 · 4.2s` / `失败 · 停在第 3 步 · 1.8s` / `已停止 · 2/6 步`；
- 同一脚本（jobId）复用同一条记录（id=`vd-<jobId>`），重跑只刷新结果与时间，不堆重复卡；
- **不设 currentTaskId** —— 虚拟屏脚本不会顶掉用户当前正在分析的文件；
- 卡片「打开虚拟屏」直接回到虚拟屏页（脚本都在那里，可一键再跑）；
- 桥接在 `VirtualDisplayTaskBridge`（root 包）：core 层只暴露 `VirtualDisplayJob.onRunFinished`
  回调，运行线程 → 主线程写入，回调异常不影响执行器。

### 脚本语言：`expect want=found / notfound`

`waittext` / `ui` 这类「等到了没有」的步骤超时也是 `ok=true`（`found=false`），
原来只能 `expect ok` 判不出来。现在：

```json
[{"action":"waittext","text":"首页","timeoutSec":8},
 {"action":"expect","want":"found"}]
```

`ok/fail` 看步骤成败，`found/notfound` 看上一步的 `found` 布尔（判定抽到
`VirtualDisplayScript.expectPass`，有单测）。

### 一并修掉

- `VirtualDisplayJob.start` 的「占位 + 查忙」原来不在锁里：MCP 线程与 UI 线程同时点运行
  可能两边都看到「空闲」→ 两个脚本抢同一块屏。现在同一把锁内完成，必有一个拿到 `JOB_BUSY`。
- 多智能体 runtime 角色的提示词补上「不写死坐标」：`ui` 取节点清单、`taptext` / `waittext`
  按文字操作，脚本跑完会进任务历史。
