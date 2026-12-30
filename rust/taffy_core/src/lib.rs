//! TaffyNiHe Rust 核心库（`libtaffy_core.so`）。
//!
//! 设计约束（刻意为之，别改坏）：
//!  1. **零外部依赖**：不引 `jni` / `serde` 等 crate ⇒ CI 不需要访问 crates.io，
//!     交叉编译只有 rustc 一条依赖链（历史上依赖解析抖动多次卡死 CI）。
//!  2. **每个算法都有 Kotlin 同语义 fallback**：库没打包进来 / JNI 抛异常 / 输入含
//!     非 BMP 字符（modified UTF-8 的 CESU-8 问题）时，Kotlin 侧自动回落到原实现，
//!     功能面零变化。
//!  3. **JNI 边界只传扁平类型**（ByteArray / IntArray / String / Int / Long），
//!     不做对象数组往返；大数组走 `GetPrimitiveArrayCritical` 零拷贝 pin。
//!  4. **所有导出函数 catch_unwind 包裹**：panic 跨 FFI 是 UB，宁可返回「无效」
//!     让 Kotlin 走 fallback。
//!
//! 导出符号与 Kotlin 的 `com.soreverse.mcp.core.RustCore` 一一对应。

pub mod bytesearch;
pub mod bytesops;
pub mod crc32;
pub mod entropy;
pub mod hex;
pub mod hexdump;
pub mod jsonfmt;
pub mod linediff;
pub mod needles;
pub mod strdecrypt;
pub mod strscan;
pub mod toolname;
pub mod vscript;
pub mod xordex;

mod jni_min;

use std::ffi::c_void;
use std::panic::{catch_unwind, AssertUnwindSafe};

use jni_min::*;

/// 库版本（Kotlin 侧可读来做自检 / 埋点）。
pub const VERSION: i32 = 7;

const SEP: char = '\u{1}';

#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeVersion(
    _env: *mut JniEnvRaw,
    _this: *mut c_void,
) -> i32 {
    VERSION
}

/// CRC32（IEEE）。`data[offset .. offset+length)` 的 CRC。
/// 大数组走 pin 零拷贝；返回 0..=0xFFFFFFFF（Long）。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeCrc32(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    data: *mut c_void,
    offset: i32,
    length: i32,
) -> i64 {
    if env.is_null() || data.is_null() || offset < 0 || length < 0 {
        return 0;
    }
    catch_unwind(AssertUnwindSafe(|| {
        let total = array_length(env, data);
        if total < 0 {
            return 0i64;
        }
        let total = total as i64;
        let off = offset as i64;
        let len = length as i64;
        if off + len > total {
            return 0i64;
        }
        let pinned = pin_byte_array(env, data);
        match pinned {
            Some((ptr, _)) => {
                let slice = std::slice::from_raw_parts(ptr.add(off as usize), len as usize);
                let v = crc32::crc32(slice) as i64;
                unpin_byte_array(env, data, ptr);
                v
            }
            None => {
                // pin 失败（极少数 ART 实现）→ 拷贝后计算
                match read_byte_array_range(env, data, off as usize, len as usize) {
                    Some(buf) => crc32::crc32(&buf) as i64,
                    None => 0,
                }
            }
        }
    }))
    .unwrap_or(0)
}

/// 带掩码的字节模式搜索，返回命中偏移的 int[]；返回 null 表示「无法处理，走 Kotlin fallback」。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeByteSearch(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    data: *mut c_void,
    values: *mut c_void,
    masks: *mut c_void,
    start: i32,
    end: i32,
    max_hits: i32,
) -> *mut c_void {
    if env.is_null() || data.is_null() || values.is_null() || masks.is_null() {
        return std::ptr::null_mut();
    }
    if start < 0 || end < start || max_hits <= 0 {
        return std::ptr::null_mut();
    }
    let result = catch_unwind(AssertUnwindSafe(|| {
        let data_len = array_length(env, data);
        let pat_len = array_length(env, values);
        let mask_len = array_length(env, masks);
        if data_len < 0 || pat_len <= 0 || mask_len != pat_len {
            return None;
        }
        let pat = read_byte_array_range(env, values, 0, pat_len as usize)?;
        let msk = read_byte_array_range(env, masks, 0, mask_len as usize)?;
        let start = (start as usize).min(data_len as usize);
        let end = (end as usize).min(data_len as usize);
        let hits: Vec<i32>;
        let pinned = pin_byte_array(env, data);
        match pinned {
            Some((ptr, _)) => {
                let slice = std::slice::from_raw_parts(ptr, data_len as usize);
                let v = bytesearch::search(
                    slice,
                    &pat,
                    &msk,
                    start,
                    end,
                    max_hits as usize,
                );
                unpin_byte_array(env, data, ptr);
                hits = v.into_iter().map(|p| p as i32).collect();
            }
            None => {
                let buf = read_byte_array_range(env, data, 0, data_len as usize)?;
                let v = bytesearch::search(
                    &buf,
                    &pat,
                    &msk,
                    start,
                    end,
                    max_hits as usize,
                );
                hits = v.into_iter().map(|p| p as i32).collect();
            }
        }
        let arr = new_int_array(env, &hits);
        if arr.is_null() {
            None
        } else {
            Some(arr)
        }
    }));
    match result {
        Ok(Some(arr)) => arr,
        _ => std::ptr::null_mut(),
    }
}

/// 工具名纠错：`candidates` 以 `\u0001` 分隔，返回 `\u0001` 分隔的前 `max` 个建议（空串=无）。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeSuggestNames(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    query: *mut c_void,
    candidates: *mut c_void,
    max: i32,
) -> *mut c_void {
    if env.is_null() || query.is_null() || candidates.is_null() || max <= 0 {
        return std::ptr::null_mut();
    }
    let out = catch_unwind(AssertUnwindSafe(|| {
        let q = get_string(env, query)?;
        let c = get_string(env, candidates)?;
        let known: Vec<String> = if c.is_empty() {
            Vec::new()
        } else {
            c.split(SEP).map(|s| s.to_string()).collect()
        };
        let s = toolname::suggest(&q, &known, max as usize);
        Some(s.join(&SEP.to_string()))
    }))
    .unwrap_or(None);
    match out {
        Some(s) => new_string(env, &s),
        None => std::ptr::null_mut(),
    }
}

/// 占位符替换：`keys` / `values` 以 `\u0001` 分隔。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeInterpolate(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    raw: *mut c_void,
    keys: *mut c_void,
    values: *mut c_void,
) -> *mut c_void {
    if env.is_null() || raw.is_null() || keys.is_null() || values.is_null() {
        return std::ptr::null_mut();
    }
    let out = catch_unwind(AssertUnwindSafe(|| {
        let r = get_string(env, raw)?;
        let k = get_string(env, keys)?;
        let v = get_string(env, values)?;
        let kv: Vec<&str> = if k.is_empty() { Vec::new() } else { k.split(SEP).collect() };
        let vv: Vec<&str> = if v.is_empty() { Vec::new() } else { v.split(SEP).collect() };
        if kv.len() != vv.len() {
            return None;
        }
        Some(vscript::interpolate(&r, &kv, &vv))
    }))
    .unwrap_or(None);
    match out {
        Some(s) => new_string(env, &s),
        None => std::ptr::null_mut(),
    }
}

/// 日志尾部找最后一条包含关键字的行：返回行下标；-1 = 没命中；-2 = 无法处理（走 fallback）。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativePickHit(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    lines: *mut c_void,
    keyword: *mut c_void,
) -> i32 {
    if env.is_null() || lines.is_null() || keyword.is_null() {
        return -2;
    }
    let out = catch_unwind(AssertUnwindSafe(|| {
        let ls = get_string(env, lines)?;
        let kw = get_string(env, keyword)?;
        let v: Vec<String> = if ls.is_empty() {
            Vec::new()
        } else {
            ls.split('\n').map(|s| s.to_string()).collect()
        };
        let r = vscript::pick_hit(&v, &kw);
        Some(match r {
            Some(i) => i as i32,
            None => -1,
        })
    }))
    .unwrap_or(None);
    out.unwrap_or(-2)
}

/// 周期脚本走向：0 DONE / 1 FAIL / 2 NEXT / 3 NEXT_AFTER_FAIL；-1 = 无法处理。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeNextRound(
    _env: *mut JniEnvRaw,
    _this: *mut c_void,
    round_ok: u8,
    round: i32,
    max_rounds: i32,
    keep_going: u8,
) -> i32 {
    vscript::next_round(round_ok != 0, round, max_rounds, keep_going != 0)
}

/// 扫描 `data[from..to)` 中 NUL 分隔、长度 >= `min_len`、严格合法 UTF-8 的片段，
/// 返回扁平 `[off, len, ...]` 的 int[]（off 相对 data 起点）；null 表示走 Kotlin fallback。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeScanUtf8Strings(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    data: *mut c_void,
    from: i32,
    to: i32,
    min_len: i32,
) -> *mut c_void {
    if env.is_null() || data.is_null() || from < 0 || to < from || min_len < 0 {
        return std::ptr::null_mut();
    }
    let res = catch_unwind(AssertUnwindSafe(|| {
        let len = array_length(env, data);
        if len < 0 {
            return None;
        }
        let len = len as usize;
        let from_u = (from as usize).min(len);
        let to_u = (to as usize).min(len);
        let hits: Vec<i32>;
        match pin_byte_array(env, data) {
            Some((ptr, plen)) => {
                let slice = std::slice::from_raw_parts(ptr, plen as usize);
                let v = strscan::scan_utf8_cstrings(slice, from_u, to_u, min_len as usize);
                unpin_byte_array(env, data, ptr);
                hits = v.into_iter().map(|x| x as i32).collect();
            }
            None => {
                if len == 0 {
                    return None;
                }
                let buf = read_byte_array_range(env, data, 0, len)?;
                let v = strscan::scan_utf8_cstrings(&buf, from_u, to_u, min_len as usize);
                hits = v.into_iter().map(|x| x as i32).collect();
            }
        }
        let arr = new_int_array(env, &hits);
        if arr.is_null() {
            None
        } else {
            Some(arr)
        }
    }));
    match res {
        Ok(Some(a)) => a,
        _ => std::ptr::null_mut(),
    }
}

/// Shannon 熵（bits/byte）：`data[offset .. offset+length)`；非法区间返回 NaN 让 Kotlin 走 fallback。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeEntropy(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    data: *mut c_void,
    offset: i32,
    length: i32,
) -> f64 {
    if env.is_null() || data.is_null() || offset < 0 || length <= 0 {
        return f64::NAN;
    }
    let r = catch_unwind(AssertUnwindSafe(|| -> f64 {
        let len = array_length(env, data);
        if len <= 0 {
            return f64::NAN;
        }
        let len = len as usize;
        let off = offset as usize;
        if off >= len {
            return f64::NAN;
        }
        match pin_byte_array(env, data) {
            Some((ptr, plen)) => {
                let slice = std::slice::from_raw_parts(ptr, plen as usize);
                let v = entropy::entropy(slice, off, length as usize);
                unpin_byte_array(env, data, ptr);
                v
            }
            None => match read_byte_array_range(env, data, 0, len) {
                Some(buf) => entropy::entropy(&buf, off, length as usize),
                None => f64::NAN,
            },
        }
    }));
    r.unwrap_or(f64::NAN)
}

/// 整份数据按 `bucketCount` 等分的熵数组；失败返回 null（Kotlin 走 fallback）。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeEntropyBuckets(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    data: *mut c_void,
    bucket_count: i32,
) -> *mut c_void {
    if env.is_null() || data.is_null() || bucket_count <= 0 {
        return std::ptr::null_mut();
    }
    let r = catch_unwind(AssertUnwindSafe(|| -> Option<*mut c_void> {
        let len = array_length(env, data);
        if len <= 0 {
            return None;
        }
        let len = len as usize;
        let vals: Vec<f64> = match pin_byte_array(env, data) {
            Some((ptr, plen)) => {
                let slice = std::slice::from_raw_parts(ptr, plen as usize);
                let v = entropy::entropy_buckets(slice, bucket_count as usize);
                unpin_byte_array(env, data, ptr);
                v
            }
            None => {
                let buf = read_byte_array_range(env, data, 0, len)?;
                entropy::entropy_buckets(&buf, bucket_count as usize)
            }
        };
        let arr = new_double_array(env, &vals);
        if arr.is_null() { None } else { Some(arr) }
    }));
    match r {
        Ok(Some(a)) => a,
        _ => std::ptr::null_mut(),
    }
}

/// XOR-DEX 候选扫描：返回扁平 int[]，每个候选 7 个槽
/// `[offset, mode(0 plain / 1 xor1 / 2 xorn), keyLen, k0, k1, k2, k3]`；null = 走 Kotlin fallback。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeXorDexCandidates(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    data: *mut c_void,
    plain: u8,
    xor1: u8,
    xorn: u8,
    max_hits: i32,
) -> *mut c_void {
    if env.is_null() || data.is_null() || max_hits <= 0 {
        return std::ptr::null_mut();
    }
    let r = catch_unwind(AssertUnwindSafe(|| -> Option<*mut c_void> {
        let len = array_length(env, data);
        if len < 0 {
            return None;
        }
        let len = len as usize;
        let cands = match pin_byte_array(env, data) {
            Some((ptr, plen)) => {
                let slice = std::slice::from_raw_parts(ptr, plen as usize);
                let v = xordex::scan_candidates(slice, plain != 0, xor1 != 0, xorn != 0, max_hits as usize);
                unpin_byte_array(env, data, ptr);
                v
            }
            None => {
                if len == 0 {
                    return None;
                }
                let buf = read_byte_array_range(env, data, 0, len)?;
                xordex::scan_candidates(&buf, plain != 0, xor1 != 0, xorn != 0, max_hits as usize)
            }
        };
        let mut flat: Vec<i32> = Vec::with_capacity(cands.len() * 7);
        for c in cands.iter() {
            flat.push(c.offset as i32);
            flat.push(c.mode as i32);
            flat.push(c.key_len as i32);
            flat.push(c.key[0] as i32);
            flat.push(c.key[1] as i32);
            flat.push(c.key[2] as i32);
            flat.push(c.key[3] as i32);
        }
        let arr = new_int_array(env, &flat);
        if arr.is_null() { None } else { Some(arr) }
    }));
    match r {
        Ok(Some(a)) => a,
        _ => std::ptr::null_mut(),
    }
}

/// 精确子串查找：返回下标 / -1 未找到 / -2 需要 Kotlin fallback。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeFindBytes(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    haystack: *mut c_void,
    needle: *mut c_void,
    from: i32,
) -> i32 {
    if env.is_null() || haystack.is_null() || needle.is_null() || from < 0 {
        return -2;
    }
    let r = catch_unwind(AssertUnwindSafe(|| -> i32 {
        let hn = array_length(env, haystack);
        let nn = array_length(env, needle);
        if hn <= 0 || nn <= 0 || nn > hn {
            return -1;
        }
        let needle_bytes = match read_byte_array_range(env, needle, 0, nn as usize) {
            Some(v) => v,
            None => return -2,
        };
        match pin_byte_array(env, haystack) {
            Some((ptr, plen)) => {
                let slice = std::slice::from_raw_parts(ptr, plen as usize);
                let r = match bytesearch::find_bytes(slice, &needle_bytes, from as usize) {
                    Some(i) => i as i32,
                    None => -1,
                };
                unpin_byte_array(env, haystack, ptr);
                r
            }
            None => match read_byte_array_range(env, haystack, 0, hn as usize) {
                Some(buf) => match bytesearch::find_bytes(&buf, &needle_bytes, from as usize) {
                    Some(i) => i as i32,
                    None => -1,
                },
                None => -2,
            },
        }
    }));
    r.unwrap_or(-2)
}

/// 首个不同字节偏移：>=0 偏移 / -1 相同或非法（Kotlin 一律当 null）/ -2 需要 fallback。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeFirstDiff(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    a: *mut c_void,
    b: *mut c_void,
    ao: i64,
    bo: i64,
    size: i64,
) -> i64 {
    if env.is_null() || a.is_null() || b.is_null() || ao < 0 || bo < 0 || size <= 0 {
        return -1;
    }
    let r = catch_unwind(AssertUnwindSafe(|| -> i64 {
        let al = array_length(env, a);
        let bl = array_length(env, b);
        if al < 0 || bl < 0 {
            return -2;
        }
        let al = al as u64;
        let bl = bl as u64;
        let ao_u = ao as u64;
        let bo_u = bo as u64;
        let size_u = size as u64;
        if ao_u.checked_add(size_u).map_or(true, |e| e > al) || bo_u.checked_add(size_u).map_or(true, |e| e > bl) {
            return -1;
        }
        let pinned_a = pin_byte_array(env, a);
        let pinned_b = pin_byte_array(env, b);
        match (pinned_a, pinned_b) {
            (Some((pa, la)), Some((pb, lb))) => {
                let sa = std::slice::from_raw_parts(pa, la as usize);
                let sb = std::slice::from_raw_parts(pb, lb as usize);
                let r = bytesops::first_diff(sa, ao_u as usize, sb, bo_u as usize, size_u as usize);
                unpin_byte_array(env, b, pb);
                unpin_byte_array(env, a, pa);
                r
            }
            _ => {
                if !pinned_a.is_none() {
                    let (pa, _) = pinned_a.unwrap();
                    unpin_byte_array(env, a, pa);
                }
                if !pinned_b.is_none() {
                    let (pb, _) = pinned_b.unwrap();
                    unpin_byte_array(env, b, pb);
                }
                let va = read_byte_array_range(env, a, 0, al as usize);
                let vb = read_byte_array_range(env, b, 0, bl as usize);
                match (va, vb) {
                    (Some(va), Some(vb)) => bytesops::first_diff(&va, ao_u as usize, &vb, bo_u as usize, size_u as usize),
                    _ => -2,
                }
            }
        }
    }));
    r.unwrap_or(-2)
}

/// 逐字节 XOR 还原（key 为空即拷贝）；返回新 byte[]，null 表示 fallback。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeXorApply(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    data: *mut c_void,
    offset: i32,
    size: i32,
    key: *mut c_void,
) -> *mut c_void {
    if env.is_null() || data.is_null() || offset < 0 || size <= 0 {
        return std::ptr::null_mut();
    }
    let r = catch_unwind(AssertUnwindSafe(|| -> Option<*mut c_void> {
        let dl = array_length(env, data);
        if dl <= 0 {
            return None;
        }
        let dl = dl as u64;
        if (offset as u64).checked_add(size as u64).map_or(true, |e| e > dl) {
            return None;
        }
        let key_bytes: Vec<u8> = if key.is_null() {
            Vec::new()
        } else {
            let kl = array_length(env, key);
            if kl < 0 {
                return None;
            }
            if kl == 0 {
                Vec::new()
            } else {
                read_byte_array_range(env, key, 0, kl as usize)?
            }
        };
        let out: Vec<u8> = match pin_byte_array(env, data) {
            Some((ptr, plen)) => {
                let slice = std::slice::from_raw_parts(ptr, plen as usize);
                let v = bytesops::xor_key(slice, offset as usize, size as usize, &key_bytes);
                unpin_byte_array(env, data, ptr);
                v
            }
            None => {
                let buf = read_byte_array_range(env, data, 0, dl as usize)?;
                bytesops::xor_key(&buf, offset as usize, size as usize, &key_bytes)
            }
        };
        let arr = new_byte_array(env, &out);
        if arr.is_null() { None } else { Some(arr) }
    }));
    match r {
        Ok(Some(a)) => a,
        _ => std::ptr::null_mut(),
    }
}

/// UTF-16LE 可打印串候选扫描（`StringCensus.utf16LeStrings`）：返回扁平 `[off, len, ...]`；null = fallback。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeScanUtf16LeRuns(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    data: *mut c_void,
    from: i32,
    to: i32,
    min_len: i32,
) -> *mut c_void {
    if env.is_null() || data.is_null() || from < 0 || to < from || min_len < 0 {
        return std::ptr::null_mut();
    }
    let r = catch_unwind(AssertUnwindSafe(|| -> Option<*mut c_void> {
        let len = array_length(env, data);
        if len < 0 {
            return None;
        }
        let len = len as usize;
        let from_u = (from as usize).min(len);
        let to_u = (to as usize).min(len);
        let hits: Vec<i32>;
        match pin_byte_array(env, data) {
            Some((ptr, plen)) => {
                let slice = std::slice::from_raw_parts(ptr, plen as usize);
                let v = strscan::scan_utf16le_runs(slice, from_u, to_u, min_len as usize);
                unpin_byte_array(env, data, ptr);
                hits = v.into_iter().map(|x| x as i32).collect();
            }
            None => {
                if len == 0 {
                    return None;
                }
                let buf = read_byte_array_range(env, data, 0, len)?;
                let v = strscan::scan_utf16le_runs(&buf, from_u, to_u, min_len as usize);
                hits = v.into_iter().map(|x| x as i32).collect();
            }
        }
        let arr = new_int_array(env, &hits);
        if arr.is_null() { None } else { Some(arr) }
    }));
    match r {
        Ok(Some(a)) => a,
        _ => std::ptr::null_mut(),
    }
}

/// 字节 → 小写十六进制串；返回 null 表示「本层不处理，走 Kotlin」（库异常 / 空指针）。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeHexEncode(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    data: *mut c_void,
) -> *mut c_void {
    if env.is_null() || data.is_null() {
        return std::ptr::null_mut();
    }
    let r = catch_unwind(AssertUnwindSafe(|| {
        let len = array_length(env, data);
        if len < 0 {
            return None;
        }
        let s = match pin_byte_array(env, data) {
            Some((ptr, n)) => {
                let slice = std::slice::from_raw_parts(ptr, n.max(0) as usize);
                let out = hex::encode_hex(slice);
                unpin_byte_array(env, data, ptr);
                out
            }
            None => {
                let buf = read_byte_array_range(env, data, 0, len as usize)?;
                hex::encode_hex(&buf)
            }
        };
        let js = new_string(env, &s);
        if js.is_null() {
            None
        } else {
            Some(js)
        }
    }));
    match r {
        Ok(Some(p)) => p,
        _ => std::ptr::null_mut(),
    }
}

/// hex 串 → 字节数组。
/// 返回 `null` = 本层不处理（输入含非 ASCII / 库异常）→ 走 Kotlin 实现；
/// 返回空数组 = 输入无效（对应 Kotlin `bytes()` 的 null）；非空数组 = 解码结果。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeHexDecode(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    text: *mut c_void,
) -> *mut c_void {
    if env.is_null() || text.is_null() {
        return std::ptr::null_mut();
    }
    let r = catch_unwind(AssertUnwindSafe(|| {
        let s = get_string(env, text)?;
        let bytes = s.as_bytes();
        if !hex::is_ascii(bytes) {
            return None;
        }
        let arr = match hex::decode_hex(bytes) {
            Some(v) => new_byte_array(env, &v),
            None => new_byte_array(env, &[]),
        };
        if arr.is_null() {
            None
        } else {
            Some(arr)
        }
    }));
    match r {
        Ok(Some(p)) => p,
        _ => std::ptr::null_mut(),
    }
}

/// 字符串解密单字节候选排序（`StringDecryptor.recover` 的 1280 候选筛选）。
/// 返回扁平 `[algo, key, ...]`（algo: 0 xor / 1 add / 2 sub / 3 rol / 4 ror），
/// 已过滤闸门并按 (textual, printable) 降序稳定排序；`null` = 库异常/参数无效 → 走 Kotlin 实现。
/// 返回空数组 = 没有候选通过闸门（不是错误）。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeStrDecryptRank(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    data: *mut c_void,
) -> *mut c_void {
    if env.is_null() || data.is_null() {
        return std::ptr::null_mut();
    }
    let r = catch_unwind(AssertUnwindSafe(|| {
        let len = array_length(env, data);
        if len <= 0 {
            return None;
        }
        let buf = read_byte_array_range(env, data, 0, len as usize)?;
        let hits = strdecrypt::rank_single_byte(&buf);
        let mut flat: Vec<i32> = Vec::with_capacity(hits.len() * 2);
        for (algo, key) in hits {
            flat.push(algo as i32);
            flat.push(key as i32);
        }
        let arr = new_int_array(env, &flat);
        if arr.is_null() {
            None
        } else {
            Some(arr)
        }
    }));
    match r {
        Ok(Some(p)) => p,
        _ => std::ptr::null_mut(),
    }
}

/// 字节 → 大写、空格分隔的十六进制串（`PatchByteUtils.hexBytes`）。
/// `null` = 库异常 → 走 Kotlin 实现；空数组返回空串。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeHexBytes(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    data: *mut c_void,
) -> *mut c_void {
    if env.is_null() || data.is_null() {
        return std::ptr::null_mut();
    }
    let r = catch_unwind(AssertUnwindSafe(|| {
        let len = array_length(env, data);
        if len < 0 {
            return None;
        }
        let buf = read_byte_array_range(env, data, 0, len as usize)?;
        let s = hex::encode_hex_upper_spaced(&buf);
        let j = new_string(env, &s);
        if j.is_null() {
            None
        } else {
            Some(j)
        }
    }));
    match r {
        Ok(Some(p)) => p,
        _ => std::ptr::null_mut(),
    }
}

/// 差异区间（`PatchByteUtils.byteDiffRanges`）：返回扁平 `[start, end, ...]`（半开区间）。
/// `null` = 库异常 → 走 Kotlin 实现。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeDiffRanges(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    a: *mut c_void,
    b: *mut c_void,
) -> *mut c_void {
    if env.is_null() || a.is_null() || b.is_null() {
        return std::ptr::null_mut();
    }
    let r = catch_unwind(AssertUnwindSafe(|| {
        let la = array_length(env, a);
        let lb = array_length(env, b);
        if la < 0 || lb < 0 {
            return None;
        }
        let ba = read_byte_array_range(env, a, 0, la as usize)?;
        let bb = read_byte_array_range(env, b, 0, lb as usize)?;
        let ranges = bytesops::diff_ranges(&ba, &bb);
        let mut flat: Vec<i32> = Vec::with_capacity(ranges.len() * 2);
        for (s, e) in ranges {
            flat.push(s as i32);
            flat.push(e as i32);
        }
        let arr = new_int_array(env, &flat);
        if arr.is_null() {
            None
        } else {
            Some(arr)
        }
    }));
    match r {
        Ok(Some(p)) => p,
        _ => std::ptr::null_mut(),
    }
}

/// 多关键字出现次数统计（`GuardSignatures.scanBytes` 的 countOf 批量版）。
/// `blob` = 各 needle 以 0x00 分隔拼接；返回等长计数数组；`null` = 库异常/参数无效 → 走 Kotlin 实现。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeCountNeedles(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    data: *mut c_void,
    blob: *mut c_void,
    count: i32,
) -> *mut c_void {
    if env.is_null() || data.is_null() || blob.is_null() || count <= 0 {
        return std::ptr::null_mut();
    }
    let r = catch_unwind(AssertUnwindSafe(|| {
        let la = array_length(env, data);
        let lb = array_length(env, blob);
        if la <= 0 || lb < 0 {
            return None;
        }
        let nb = read_byte_array_range(env, blob, 0, lb as usize)?;
        let counts: Vec<i32>;
        match pin_byte_array(env, data) {
            Some((ptr, plen)) => {
                let slice = std::slice::from_raw_parts(ptr, plen as usize);
                counts = needles::count_needles(slice, &nb, count as usize);
                unpin_byte_array(env, data, ptr);
            }
            None => {
                let hay = read_byte_array_range(env, data, 0, la as usize)?;
                counts = needles::count_needles(&hay, &nb, count as usize);
            }
        }
        let arr = new_int_array(env, &counts);
        if arr.is_null() {
            None
        } else {
            Some(arr)
        }
    }));
    match r {
        Ok(Some(p)) => p,
        _ => std::ptr::null_mut(),
    }
}

/// JSON 校验 + 美化（`EditorTextOps.formatJson` 里的 JsonPretty）。非法 JSON 返回 null
/// （Kotlin 侧再走原实现，结果同为 null）；非 BMP / 含 NUL 的输入由 Kotlin 侧拦截后走 fallback。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeFormatJson(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    text: *mut c_void,
) -> *mut c_void {
    if env.is_null() || text.is_null() {
        return std::ptr::null_mut();
    }
    let out = catch_unwind(AssertUnwindSafe(|| {
        let t = get_string(env, text)?;
        jsonfmt::pretty(&t)
    }))
    .unwrap_or(None);
    match out {
        Some(s) => new_string(env, &s),
        None => std::ptr::null_mut(),
    }
}

/// hex dump 文本（`core/HexDump.text`，原 `AnalysisWorkspace.hexDumpBytes`）。
/// 空数组返回空串；`data` 无效返回 null（Kotlin 侧回落原实现）。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeHexdump(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    data: *mut c_void,
    base: i64,
) -> *mut c_void {
    if env.is_null() || data.is_null() {
        return std::ptr::null_mut();
    }
    let out = catch_unwind(AssertUnwindSafe(|| -> Option<String> {
        let len = array_length(env, data);
        if len < 0 {
            return None;
        }
        let pinned = pin_byte_array(env, data);
        let s = match pinned {
            Some((ptr, _)) => {
                let slice = if len == 0 { &[][..] } else { std::slice::from_raw_parts(ptr, len as usize) };
                let v = hexdump::format(slice, base);
                unpin_byte_array(env, data, ptr);
                v
            }
            None => {
                let bytes = read_byte_array_range(env, data, 0, len as usize)?;
                hexdump::format(&bytes, base)
            }
        };
        Some(s)
    }))
    .unwrap_or(None);
    match out {
        Some(s) => new_string(env, &s),
        None => std::ptr::null_mut(),
    }
}

/// 编辑器行级 diff 标记（`EditorDiffMarks.diff`）：返回扁平 `[行号(1-based), 标记]` 对
/// （标记 0=新增 1=修改 2=删除，行号升序）；行数超 `max_lines` 或无法处理返回 null
/// （Kotlin 侧回落原实现，结果同为空/原语义）。
#[no_mangle]
pub unsafe extern "system" fn Java_com_soreverse_mcp_core_RustCore_nativeLineDiff(
    env: *mut JniEnvRaw,
    _this: *mut c_void,
    old_text: *mut c_void,
    new_text: *mut c_void,
    max_lines: i32,
) -> *mut c_void {
    if env.is_null() || old_text.is_null() || new_text.is_null() || max_lines <= 0 {
        return std::ptr::null_mut();
    }
    let res = catch_unwind(AssertUnwindSafe(|| -> Option<*mut c_void> {
        let a = get_string(env, old_text)?;
        let b = get_string(env, new_text)?;
        let flat = linediff::diff(&a, &b, max_lines as usize)?;
        let arr = new_int_array(env, &flat);
        if arr.is_null() {
            None
        } else {
            Some(arr)
        }
    }));
    match res {
        Ok(Some(a)) => a,
        _ => std::ptr::null_mut(),
    }
}
