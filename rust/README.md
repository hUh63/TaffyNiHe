# rust/ — 塔菲逆核 Rust 核心库

零外部依赖的 Rust cdylib（`libtaffy_core.so`），JNI 导出给 `com.soreverse.mcp.core.RustCore` 调用。

```
rust/
  Cargo.toml            workspace
  Cargo.lock            已提交：零依赖，锁定即空表
  taffy_core/
    src/lib.rs          JNI 导出（Java_com_soreverse_mcp_core_RustCore_nativeXxx）
    src/jni_min.rs      最小 JNI 绑定（手写表索引，不引 jni crate）
    src/crc32.rs        CRC32 IEEE，slicing-by-8
    src/bytesearch.rs   带掩码的字节模式搜索（首字节预筛、非重叠）+ 精确子串查找
    src/bytesops.rs     首异字节 / key 循环 XOR / 差异区间（diff_ranges）
    src/entropy.rs      Shannon 熵 / 分段熵
    src/hexdump.rs      hex dump 文本（%08x 偏移 + 16 字节 hex + ASCII，逐字节查表）
    src/hex.rs          十六进制编解码（小写、容错解码、大写空格串）
    src/linediff.rs     编辑器行级差异标记（前缀/后缀裁剪 + 中段配对，零分配切行）
    src/jsonfmt.rs        JSON 校验 + 美化（2 空格缩进、深度上限 128、单遍解析）
    src/needles.rs      多关键字出现次数（首字节/两字节掩码 + 单遍扫描）
    src/strdecrypt.rs   字符串解密 1280 个单字节候选的评分 / 闸门 / 排序
    src/strscan.rs      NUL 分段 UTF-8 串 / UTF-16LE 可打印串 候选扫描
    src/xordex.rs       XOR-DEX 候选扫描（无分配头部校验）
    src/toolname.rs     工具名纠错（归一化 + Levenshtein + 前缀/包含）
    src/vscript.rs      虚拟屏脚本决策（插值 / 日志命中 / 周期走向）
    examples/bench.rs   基准（cargo run --release --example bench）
  build-android.sh      cargo test + 交叉编译 4 ABI 并拷入 app/src/main/jniLibs/<abi>/
```

## 本地验证

```bash
cd rust
cargo test --release
cargo run --release --example bench
```

## 交叉编译（CI 用）

```bash
bash rust/build-android.sh arm64-v8a --test
bash rust/build-android.sh all
```

需要 `rustup` + NDK（脚本会自动找 `ANDROID_NDK_HOME` / `$ANDROID_HOME/ndk/*`，没有则尝试 `sdkmanager` 安装）。

## 约束（改之前先读）

1. **零 crates.io 依赖**：不要加 `jni` / `serde` 之类依赖，CI 不拉 crates.io。
2. **每个函数 Kotlin 侧都有同语义 fallback**：库缺失 / JNI 异常 / 输入含非 BMP 字符时自动回落。
3. **JNI 边界只传扁平类型**；大数组用 `GetPrimitiveArrayCritical` 零拷贝 pin。
4. **所有导出函数 catch_unwind**：panic 跨 FFI 是 UB。
5. 新导出函数必须同步在 `RustCore.kt` 声明 `private external fun`，函数名 = `Java_com_soreverse_mcp_core_RustCore_<name>`。

详见 `docs/rust-core.md`。
