# Rust 核心库（`libtaffy_core.so`）

> 目标：把算法密集的热路径从 Kotlin 下沉到 Rust，同时**不删任何功能**、不改变任何边界行为。
> 不是「全量重写」：只在收益为正的地方用 Rust，其余（UI / Android API 交互 / 状态管理）继续用 Kotlin。

## 架构

```
Kotlin 调用点 ──► com.soreverse.mcp.core.RustCore（JNI 桥 + 同语义 fallback）
                     │ System.loadLibrary("taffy_core")
                     ▼
               libtaffy_core.so（rust/taffy_core，零外部依赖）
                   ├─ crc32       slicing-by-8
                   ├─ bytesearch  掩码匹配 + 首字节预筛 + 精确子串查找
                   ├─ bytesops    首个不同字节（first_diff）/ key 循环 XOR / 差异区间（diff_ranges）
                   ├─ entropy     Shannon 熵 / 分段熵（直方图统计）
                   ├─ hex         十六进制编解码（小写编码 + 容错清洗解码 + 大写空格串）
                   ├─ hexdump     hex dump 文本（%08x 偏移 + 16 字节 + ASCII，逐字节查表）
                   ├─ jsonfmt     JSON 校验 + 2 空格缩进美化（深度上限 128，单遍解析）
                   ├─ linediff    编辑器行级差异标记（前缀/后缀裁剪 + 中段配对，零分配切行）
                   ├─ needles     多关键字出现次数（首字节/前两字节掩码 + 不分片单遍扫描）
                   ├─ strdecrypt  字符串解密 256-key 暴力枚举的评分/闸门/排序
                   ├─ xordex      XOR-DEX 候选扫描（无分配头部校验）
                   ├─ strscan     NUL 分段 UTF-8 串 / UTF-16LE 可打印串 候选扫描
                   ├─ toolname    归一化 + Levenshtein + 前缀/包含
                   └─ vscript     {{var}} 插值 / 日志命中 / 周期走向
```

`rust/build-android.sh <abi> --test` 除了 `cargo test`，还会跑一遍 `cargo run --release --example bench`
把收益基线打进 CI 日志（只打印，失败不阻断），便于每轮对比是否退化。

CI 在 `build-apk.yml`（arm64）与 `build-multiabi.yml` prep job（4 ABI）里跑 `rust/build-android.sh`，
把 `libtaffy_core.so` 放进 `app/src/main/jniLibs/<abi>/`，再由 Gradle 打包。

**库没打进包也没关系**：`RustCore.loaded == false` 时每个函数返回 `null`，调用方走原 Kotlin 实现。

## 已接入的 19 个热路径

| Kotlin 调用点 | Rust 函数 | 说明 |
|---|---|---|
| `engine/RzQueryCache.kt` `rzContentStamp` | `nativeCrc32` | 每次 `rzCfg` / `rzXrefs` / `rzFunctions` 都要对整份 SO 算指纹（10 MB 级） |
| `engine/EngineRuntimeBackendRizin.kt` `fallbackByteSearch` | `nativeByteSearch` | 通配符字节模式搜索内循环（`??` / `.` 半字节掩码） |
| `mcp/ToolNameSuggestion.kt` `suggest` | `nativeSuggestNames` | 上百个工具名 × 编辑距离；`TOOL_NOT_FOUND` 自愈路径 |
| `core/VirtualDisplayScript.kt` | `nativeInterpolate` / `nativePickHit` / `nativeNextRound` | 虚拟屏脚本：占位符插值、日志触发匹配、周期巡检走向 |
| `engine/LiefEngine.kt` `extractUtf8Strings` + `engine/ElfParser.kt` `extractStrings` | `nativeScanUtf8Strings` | `.rodata` 字符串抽取的 NUL 分段 + 严格 UTF-8 校验（打分/去重仍走原 Kotlin emit） |
| `engine/ElfOverviewBuilder.kt` `entropyHead` / `entropyBuckets` | `nativeEntropy` / `nativeEntropyBuckets` | 打开 SO 的 overview：整份 64 段直方图（Kotlin 逐字节 `cnt[b]++`） |
| `core/XorDexScanner.kt` `scan` | `nativeXorDexCandidates` | 加密/随机 XOR DEX 扫描：旧实现对每个偏移分配 112B 并逐字节 xor 后才看 magic |
| `core/XorDexScanner.kt` `extract` | `nativeXorApply` | 按 key 循环 XOR 还原整份 dex（几十 MB 逐字节） |
| `engine/CryptoFingerprint.kt` `indexOf` | `nativeFindBytes` | 加密常量指纹扫描的朴素 O(n*m) 子串查找 → 首字节预筛 |
| `engine/SoDiff.kt` `firstDiffOffset` | `nativeFirstDiff` | 两个函数字节区间的首个不同字节（每个同名函数都跑） |
| `engine/StringCensus.kt` `utf16LeStrings` | `nativeScanUtf16LeRuns` | alloc 节区的 UTF-16LE 可打印串扫描（i+=2/i+=1 错位） |
| `core/HexCodec.kt` `hex` / `bytes` | `nativeHexEncode` / `nativeHexDecode` | 补丁/快照的 hex 串编解码（`bytes` 旧实现 `filterNot` 先造中间串 + 逐对 `Character.digit`）；含非 ASCII 时回落 Kotlin 保留 `Character.digit` 的 Unicode 数字语义 |
| `engine/StringDecryptor.kt` `recover` | `nativeStrDecryptRank` | 字符串解密 256 key × 5 变换 = 1280 个单字节候选：旧实现每个候选都建一个 JSONObject（`asText`/`escaped` 字符串 + 两次 entropy）；Rust 只做评分+闸门+稳定排序，Kotlin 仅对通过的少量候选建 JSON |
| `engine/PatchByteUtils.kt` `hexBytes` | `nativeHexBytes` | 大写、空格分隔 hex（补丁/差异 JSON）：旧实现逐字节 `"%02X".format`（一次 Formatter 解析） |
| `engine/PatchByteUtils.kt` `byteDiffRanges` | `nativeDiffRanges` | 差异区间扫描（两层 while）与切片区间 |
| `core/HexDump.kt` `text`（原 `AnalysisWorkspace.hexDumpBytes`） | `nativeHexdump` | 地址查看器/十六进制面板的 hex dump 文本：旧 Kotlin 每字节一次 `String.format("%02x ")` + 每行一次 `"%08x".format`（4 KiB = 4000+ 次 Formatter 解析） |
| `EditorTextOps.kt` `formatJson` | `nativeFormatJson` | 编辑器「格式化」的 JSON 校验+美化：递归下降 + 2 空格缩进（深度上限 128，与 Kotlin `JsonPretty` 同语义）；含代理对 / NUL 回落 Kotlin |
| `core/GuardSignatures.kt` `scanBytes` | `nativeCountNeedles` | 加固/反调试特征扫描：原实现 `String(bytes, ISO_8859_1)` 造一份与输入等长的副本（SO 抽样上限 32 MiB）+ 每 needle 一次整段 `indexOf`（36+ 个特征）；Rust 一次遍历统计全部（不重叠、cap 999，与 `countOf` 同语义） |
| `EditorDiffMarks.kt` `diff` | `nativeLineDiff` | 编辑器 gutter 行级改动标记（每 400ms 一次）：旧 Kotlin 每次都 `split('\n')` 出两份上万元素的 `String` 数组再逐行比较；Rust 零分配切行 + 中段配对，只产出命中行（返回扁平 `[行号, 标记]` 对） |

## 实测收益（`cargo run --release --example bench`，x86_64 主机）

| 场景 | Rust | 备注 |
|---|---|---|
| CRC32 10 MiB | **5.10 ms (1961 MiB/s)** | 零拷贝 pin 输入；Kotlin 侧走 `java.util.zip.CRC32` |
| 掩码字节搜索 10 MiB（3 字节模式） | **4.41 ms (2266 MiB/s)** | 原 Kotlin 内循环逐字节；首字节预筛后大多数位置只看 1 字节 |
| UTF-8 C 串扫描 10 MiB | **6.11 ms (1637 MiB/s, 43.7 万个候选)** | 原 Kotlin：逐字节 while + 每候选 `copyOfRange` + 严格解码（大量短命对象） |
| 熵 10 MiB × 64 段 | **3.09 ms (3238 MiB/s)** | 原 Kotlin `calcEntropyBuckets` 逐字节直方图 + 64×256 `ln/lg` |
| XOR-DEX 候选扫描 10 MiB（三模式全开） | **61.6 ms (162 MiB/s)** | 无分配头部校验；旧 Kotlin 每偏移一次 `ByteArray(112)` + 112 次 xor |
| 精确子串查找 10 MiB（6 字节 needle） | **3.17 ms (3159 MiB/s)** | 首字节预筛；旧 Kotlin 朴素双重循环 |
| key 循环 XOR 10 MiB | **8.55 ms (1170 MiB/s)** | `XorDexScanner.extract` 逐字节解密 |
| UTF-16LE 串扫描 10 MiB | **9.02 ms (1109 MiB/s, 34.9 万条)** | `StringCensus.utf16LeStrings` 的错位扫描 |
| 工具名纠错 2000 次 | **167 ms（~0.08 ms/次）** | 200 候选 × 每次 Levenshtein |
| 占位符插值 1024 次 | 0.17 ms | 小字符串，JNI 往返成本与收益基本抵消（列入观察） |
| hex 编码 1 MiB | **1.52 ms (1318 MiB/s 输出)** | 输出 2 MiB 字符串；旧 Kotlin `CharArray` 逐字节查表（现在同算法但省掉 String 二次拷贝） |
| hex 解码 2 MiB（= 1 MiB 字节） | **10.39 ms (193 MiB/s 输入)** | 旧 Kotlin `filterNot` 造中间 `String` 再 `ByteArray(n) { init }` 逐对解析 |
| hexbytes（大写空格）1 MiB | **1.75 ms (1717 MiB/s 输出)** | 输出 3 MiB 字符串（每字节 `"XX "`）；旧 Kotlin `joinToString` + `%02X` 逐字节 format |
| 字符串解密 1280 候选（4 KiB 样本） | **2.47 ms（34 个候选通过）** | 五种变换各一个专用循环 + 256 项查表；旧 Kotlin 1280 个 JSONObject + 4 次遍历 |
| 多关键字计数 32 MiB × 36 个特征 | **36.7 ms（872 MiB/s）** | 首字节桶 + 前两字节 65536 项掩码预筛；旧 Kotlin 是 32 MiB `String` 副本 + 36 次全表 `indexOf` |
| JSON 校验+美化 0.52 MiB → 0.94 MiB | **0.98 ms（535 MiB/s 输入）** | 递归下降 + 按字节切片整体拷贝；旧 Kotlin `JsonPretty` 每层 `"  ".repeat(depth)` + 逐字符 `StringBuilder.append` |
| hex dump 64 KiB → 307 KiB 文本 | **0.38 ms（798 MiB/s 输出）** | 逐字节查表写 Vec<u8>；旧 Kotlin 逐字节 `String.format` |
| 行级 diff 5950 行（约 218 KiB，中段改 10 行） | **0.16 ms**（同算法 JVM/Kotlin 0.69 ms，≈4.3×） | 零分配切行 + 前缀/后缀裁剪；最坏（首尾各改一处、中段覆盖整篇）0.44 ms。400 组随机输入与 Kotlin 实现逐条一致 |

> 说明：单次 JNI 往返成本 ~1µs。字节级大数组（CRC / 搜索）收益明确；小字符串类收益有限，
> 保留是因为**统一入口**方便后续把更多逻辑并入同一个库（且数据量变大会自然受益）。

## 关键实现细节（踩坑记录）

- **手写 JNI 绑定**（`jni_min.rs`）：表索引取自 `jni.h` 的 `offsetof(struct JNINativeInterface_, x) / sizeof(void*)`，
  用 gcc 实测核对（`GetPrimitiveArrayCritical=222`、`GetByteArrayRegion=200`、`NewStringUTF=167` …）。
  好处：零 crates.io 依赖，CI 交叉编译只需 rustc。
- **大数组零拷贝**：`GetPrimitiveArrayCritical` pin 住 Java byte[] 直接读，
  否则先把 10 MB 拷进 Rust `Vec` 就把收益吃掉了。
- **字符串**：JNI 的 modified UTF-8 对非 BMP 字符（emoji / 代理对）是 CESU-8，Rust 的 UTF-8 解析会失真。
  因此 `RustCore` 在发现代理对时**直接返回 null 走 Kotlin fallback**；分隔符用 `\u0001`（`\u0000` 在 modified UTF-8 里变两字节）。
- **panic 不能跨 FFI**：每个导出函数用 `catch_unwind` 包住，失败返回 0 / null / -1。
- **16 KiB 页**：链接参数 `-Wl,-z,max-page-size=16384`（`tools/check-elf-align.py` 硬门禁）。

## 添加一个新 Rust 模块的检查清单

1. `rust/taffy_core/src/<mod>.rs`：纯函数 + `#[cfg(test)] mod tests`（`cargo test` 必须过）。
2. `lib.rs` 加 `#[no_mangle] pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeXxx(...)`，
   `catch_unwind` 包裹，返回扁平类型。
3. `core/RustCore.kt` 加 `private external fun nativeXxx(...)` + 公开包装（含 `loaded` 判断与 fallback 语义）。
4. 调用点：`RustCore.xxx(...)?.let { return it }` —— **fallback 必须是原实现**，不要删原代码。
5. 跑 `bash rust/build-android.sh arm64-v8a --test`（或让 CI 验证）。
