//! Rust 核心库收益基准（`cargo run --release --example bench`）。
//!
//! 输出各算法的吞吐/耗时，用于和 Kotlin 侧实现对比（同机 x86 基准；
//! 在 Android 上以「同样算法、同样数据」横向对比，量级一致）。

use std::time::Instant;
use taffy_core::{bytesearch, crc32, hex, hexdump, jsonfmt, linediff, needles, strdecrypt, toolname, vscript};

fn main() {
    // 10 MiB pseudo-random 数据（模拟一份 libxxx.so）
    let mut data = vec![0u8; 10 * 1024 * 1024];
    let mut seed: u32 = 0x1234_5678;
    for b in data.iter_mut() {
        seed = seed.wrapping_mul(1664525).wrapping_add(1013904223);
        *b = (seed >> 24) as u8;
    }
    let mbps = |bytes: usize, secs: f64| -> f64 {
        if secs <= 0.0 {
            0.0
        } else {
            bytes as f64 / secs / 1_048_576.0
        }
    };

    // --- CRC32（10 MiB）
    for _ in 0..2 {
        std::hint::black_box(crc32::crc32(&data));
    }
    let t = Instant::now();
    let mut acc: u32 = 0;
    let rounds = 10;
    for _ in 0..rounds {
        acc ^= crc32::crc32(&data);
    }
    let secs = t.elapsed().as_secs_f64() / rounds as f64;
    println!(
        "crc32   10 MiB: {:.2} ms  ({:.0} MiB/s)  acc=0x{:08x}",
        secs * 1000.0,
        mbps(data.len(), secs),
        acc
    );

    // --- 通配符字节搜索（10 MiB，命中 ~0 的 3 字节模式）
    let values = [0x11u8, 0x22, 0x33];
    let masks = [0xFFu8, 0xF0, 0xFF];
    let t = Instant::now();
    let hits = bytesearch::search(&data, &values, &masks, 0, data.len(), 5000);
    let secs = t.elapsed().as_secs_f64();
    println!(
        "search  10 MiB: {:.2} ms  ({:.0} MiB/s)  hits={}",
        secs * 1000.0,
        mbps(data.len(), secs),
        hits.len()
    );

    // --- UTF-8 C 字符串候选扫描（10 MiB，模拟 .rodata：NUL 分隔的短串）
    let mut rodata = Vec::with_capacity(data.len());
    while rodata.len() < data.len() {
        let n = 8 + (rodata.len() % 24);
        for k in 0..n {
            rodata.push(b'a' + ((rodata.len() + k) % 26) as u8);
        }
        rodata.push(0);
    }
    rodata.truncate(data.len());
    let t = Instant::now();
    let pairs = taffy_core::strscan::scan_utf8_cstrings(&rodata, 0, rodata.len(), 4);
    let secs = t.elapsed().as_secs_f64();
    println!(
        "strscan 10 MiB: {:.2} ms  ({:.0} MiB/s)  pairs={}",
        secs * 1000.0,
        mbps(rodata.len(), secs),
        pairs.len() / 2
    );

    // --- 熵：整份 64 段（打开 SO 时 overview 的最大单点 CPU）
    let t = Instant::now();
    let buckets = taffy_core::entropy::entropy_buckets(&data, 64);
    let secs = t.elapsed().as_secs_f64();
    let sum: f64 = buckets.iter().sum();
    println!(
        "entropy 10 MiB x 64 buckets: {:.2} ms  ({:.0} MiB/s)  sum={:.2}",
        secs * 1000.0,
        mbps(data.len(), secs),
        sum
    );

    // --- XOR-DEX 候选扫描（10 MiB，plain+xor1+xorn 全开）
    let t = Instant::now();
    let cands = taffy_core::xordex::scan_candidates(&data, true, true, true, 32);
    let secs = t.elapsed().as_secs_f64();
    println!(
        "xordex  10 MiB: {:.2} ms  ({:.0} MiB/s)  candidates={}",
        secs * 1000.0,
        mbps(data.len(), secs),
        cands.len()
    );

    // --- 精确子串查找（10 MiB，6 字节 needle）
    let needle = [0xDEu8, 0xAD, 0xBE, 0xEF, 0x01, 0x02];
    let t = Instant::now();
    let idx = taffy_core::bytesearch::find_bytes(&data, &needle, 0);
    let secs = t.elapsed().as_secs_f64();
    println!(
        "findbytes 10 MiB: {:.2} ms  ({:.0} MiB/s)  idx={:?}",
        secs * 1000.0,
        mbps(data.len(), secs),
        idx
    );

    // --- key 循环 XOR（10 MiB）
    let key = [0x11u8, 0x22, 0x33];
    let t = Instant::now();
    let x = taffy_core::bytesops::xor_key(&data, 0, data.len(), &key);
    let secs = t.elapsed().as_secs_f64();
    println!(
        "xorkey  10 MiB: {:.2} ms  ({:.0} MiB/s)  first={:02x}",
        secs * 1000.0,
        mbps(data.len(), secs),
        x[0]
    );

    // --- UTF-16LE 串扫描（10 MiB，可打印 ASCII + 00 的 UTF-16LE 串）
    let mut w16 = Vec::with_capacity(data.len());
    while w16.len() < data.len() {
        let n = 10 + (w16.len() % 20);
        for _ in 0..n {
            w16.push(b'A' + (w16.len() % 26) as u8);
            w16.push(0);
        }
        w16.push(0);
        w16.push(0);
    }
    w16.truncate(data.len());
    let t = Instant::now();
    let runs = taffy_core::strscan::scan_utf16le_runs(&w16, 0, w16.len(), 8);
    let secs = t.elapsed().as_secs_f64();
    println!(
        "utf16le 10 MiB: {:.2} ms  ({:.0} MiB/s)  runs={}",
        secs * 1000.0,
        mbps(w16.len(), secs),
        runs.len() / 2
    );

    // --- 工具名纠错（200 个候选 × 2000 次查询）
    let known: Vec<String> = (0..200).map(|i| format!("taffy_so_tool_{:03}", i)).collect();
    let t = Instant::now();
    let mut total = 0usize;
    for i in 0..2000 {
        let q = format!("so-tool-{:03}x", i % 200);
        total += toolname::suggest(&q, &known, 3).len();
    }
    let secs = t.elapsed().as_secs_f64();
    println!(
        "suggest 2000 queries: {:.2} ms  ({} suggestions)",
        secs * 1000.0,
        total
    );

    // --- 虚拟屏占位符替换（1024 字符串）
    let raw = "cap-{{name}}-{{n}}.png";
    let keys = ["name", "n"];
    let values = ["demo", "7"];
    let t = Instant::now();
    let mut len = 0usize;
    for _ in 0..1024 {
        len += vscript::interpolate(raw, &keys, &values).len();
    }
    let secs = t.elapsed().as_secs_f64();
    println!(
        "interpolate 1024 strings: {:.2} ms  ({} bytes)",
        secs * 1000.0,
        len
    );

    // --- 十六进制编解码（1 MiB → 2 MiB 字符串）
    let one_mb = &data[..1024 * 1024];
    let t = Instant::now();
    let mut enc_len = 0usize;
    for _ in 0..5 {
        enc_len = hex::encode_hex(one_mb).len();
    }
    let secs = t.elapsed().as_secs_f64() / 5.0;
    println!(
        "hex encode 1 MiB: {:.2} ms  ({:.0} MiB/s out)  len={}",
        secs * 1000.0,
        mbps(enc_len, secs),
        enc_len
    );
    let encoded = hex::encode_hex(one_mb);
    let t = Instant::now();
    let mut dec_len = 0usize;
    for _ in 0..5 {
        dec_len = hex::decode_hex(encoded.as_bytes()).map(|v| v.len()).unwrap_or(0);
    }
    let secs = t.elapsed().as_secs_f64() / 5.0;
    println!(
        "hex decode 2 MiB: {:.2} ms  ({:.0} MiB/s in)  len={}",
        secs * 1000.0,
        mbps(encoded.len(), secs),
        dec_len
    );

    // --- 大写空格十六进制（PatchByteUtils.hexBytes，1 MiB）
    let t = Instant::now();
    let mut spaced_len = 0usize;
    for _ in 0..5 {
        spaced_len = hex::encode_hex_upper_spaced(one_mb).len();
    }
    let secs = t.elapsed().as_secs_f64() / 5.0;
    println!(
        "hexbytes 1 MiB: {:.2} ms  ({:.0} MiB/s out)  len={}",
        secs * 1000.0,
        mbps(spaced_len, secs),
        spaced_len
    );

    // --- 字符串解密单字节候选评分（4 KiB 密文 × 1280 候选）
    let plain = b"content://media/external/images/media/42?bucket=1001&orientation=0";
    let mut blob: Vec<u8> = Vec::with_capacity(4096);
    while blob.len() < 4096 {
        let n = plain.len().min(4096 - blob.len());
        blob.extend_from_slice(&plain[..n]);
    }
    for b in blob.iter_mut() {
        *b ^= 0x37;
    }
    let t = Instant::now();
    let mut hit_total = 0usize;
    let rounds = 10;
    for _ in 0..rounds {
        hit_total += strdecrypt::rank_single_byte(&blob).len();
    }
    let secs = t.elapsed().as_secs_f64() / rounds as f64;
    println!(
        "strdecrypt 4 KiB (1280 cand): {:.2} ms  hits={}",
        secs * 1000.0,
        hit_total / rounds
    );

    // --- 多关键字计数（32 MiB × 36 个加固/反调试特征，模拟 GuardScanTool 扫一份 SO 抽样）
    let guard_needles = [
        "getPackageInfo", "GET_SIGNATURES", "getSigningInfo", "toCharsString", "getCertificateChain",
        "GET_SIGNING_CERTIFICATES", "signatures", "CRC32", "checksum", "MessageDigest", "SHA-1",
        "SHA-256", "MD5", "TracerPid", "ptrace", "isDebuggerConnected", "/proc/self/status",
        "PTRACE_TRACEME", "goldfish", "ranchu", "qemu", "genymotion", "bluestacks", "XposedBridge",
        "de.robv.android.xposed", "de.robv", "substrate", "frida", "magisk", "Superuser.apk",
        "busybox", "libDexHelper", "libjiagu", "libshell", "libmobisec", "libexec.so",
    ];
    let mut nblob: Vec<u8> = Vec::new();
    for nd in guard_needles.iter() {
        nblob.extend_from_slice(nd.as_bytes());
        nblob.push(0);
    }
    let big: Vec<u8> = data.iter().cycle().take(32 * 1024 * 1024).copied().collect();
    let t = Instant::now();
    let counts = needles::count_needles(&big, &nblob, guard_needles.len());
    let secs = t.elapsed().as_secs_f64();
    let total: i32 = counts.iter().sum();
    println!(
        "needles 32 MiB x {}: {:.2} ms  ({:.0} MiB/s)  hits={}",
        guard_needles.len(),
        secs * 1000.0,
        mbps(big.len(), secs),
        total
    );

    // --- JSON 校验 + 美化（~1 MiB 压缩 JSON，编辑器「格式化」同款）
    let mut js = String::from("[");
    for i in 0..8000 {
        if i > 0 {
            js.push(',');
        }
        js.push_str(&format!(
            "{{\"id\":{},\"name\":\"item-{}\",\"tags\":[\"a\",\"b\"],\"ok\":true,\"v\":{}.5}}",
            i, i, i
        ));
    }
    js.push(']');
    let jbytes = js.len();
    let mut jlen = 0usize;
    for _ in 0..2 {
        jlen = jsonfmt::pretty(&js).map(|s| s.len()).unwrap_or(0);
    }
    let t = Instant::now();
    for _ in 0..5 {
        jlen = jsonfmt::pretty(&js).map(|s| s.len()).unwrap_or(0);
    }
    let secs = t.elapsed().as_secs_f64() / 5.0;
    println!(
        "jsonfmt  {:.2} MiB -> {:.2} MiB: {:.2} ms  ({:.0} MiB/s in)  out_len={}",
        jbytes as f64 / 1_048_576.0,
        jlen as f64 / 1_048_576.0,
        secs * 1000.0,
        mbps(jbytes, secs),
        jlen
    );

    // --- hex dump 文本 64 KiB（地址查看器 / 十六进制面板同款）
    let hd: Vec<u8> = data.iter().take(64 * 1024).copied().collect();
    let t = Instant::now();
    let mut hlen = 0usize;
    for _ in 0..5 {
        hlen = hexdump::format(&hd, 0x1000).len();
    }
    let secs = t.elapsed().as_secs_f64() / 5.0;
    println!(
        "hexdump 64 KiB -> {} KiB: {:.2} ms  ({:.1} MiB/s out)",
        hlen / 1024,
        secs * 1000.0,
        mbps(hlen, secs)
    );

    // --- 编辑器行级差异标记（EditorDiffMarks.diff）
    // 场景 A（最常见）：5950 行（约 218 KiB），中段改 10 行 → 前缀/后缀裁剪后中段只剩 10 行
    let old_doc: String = (0..5950).map(|i| format!("int item_{:04} = compute({}, {});\n", i, i, i * 7)).collect();
    let mut lines: Vec<String> = old_doc.split('\n').map(|s| s.to_string()).collect();
    for i in 2000..2010 {
        lines[i] = format!("long item_{:04} = compute({}, {});", i, i, i * 7);
    }
    let new_doc = lines.join("\n");
    let t = Instant::now();
    let mut marks = 0usize;
    for _ in 0..50 {
        marks = linediff::diff(&old_doc, &new_doc, 6000).map(|v| v.len() / 2).unwrap_or(0);
    }
    let secs = t.elapsed().as_secs_f64() / 50.0;
    println!(
        "linediff 5950 lines window-edit ({} KiB): {:.3} ms  marks={}",
        old_doc.len() / 1024,
        secs * 1000.0,
        marks
    );
    // 场景 B（最坏）：首尾各改一处 → 中段覆盖整篇（仍只切行不分配行字符串）
    let mut lines2: Vec<String> = old_doc.split('\n').map(|s| s.to_string()).collect();
    lines2[5] = "// top edit".to_string();
    let n = lines2.len();
    lines2[n - 3] = "// bottom edit".to_string();
    let new2 = lines2.join("\n");
    let t = Instant::now();
    let mut marks2 = 0usize;
    for _ in 0..50 {
        marks2 = linediff::diff(&old_doc, &new2, 6000).map(|v| v.len() / 2).unwrap_or(0);
    }
    let secs2 = t.elapsed().as_secs_f64() / 50.0;
    println!(
        "linediff 5950 lines wide-edit: {:.3} ms  marks={}",
        secs2 * 1000.0,
        marks2
    );
}
