//! 字符串候选扫描（对应 `LiefEngine.extractUtf8Strings` / `ElfParser.extractStrings` 的 NUL 分段扫描）。
//!
//! 语义：
//!  - 在 `data[from..to)` 内按 `0x00` 分隔；
//!  - 片段长度 >= `min_len` 且**严格合法 UTF-8**（与 Java `UTF-8` decoder 的
//!    `CodingErrorAction.REPORT` 同口径：拒绝 overlong、代理项、超范围字节）才收录；
//!  - 返回扁平 `[offset, len, offset, len, ...]`（offset 相对 `data` 起点）。
//!
//! 打分/`clean`/去重仍在 Kotlin 侧（`emitUtf8StringCandidate`）执行 —— 这里只把
//! 「逐字节扫描 + 每个候选一次 UTF-8 校验」的 CPU 拿掉，结果与旧实现逐条一致。

/// 返回扁平 `(offset, len)` 对。`from`/`to` 越界自动夹取；`from >= to` 返回空。
pub fn scan_utf8_cstrings(data: &[u8], from: usize, to: usize, min_len: usize) -> Vec<u32> {
    let mut out: Vec<u32> = Vec::new();
    let end = to.min(data.len());
    if from >= end {
        return out;
    }
    let mut start = from;
    let mut i = from;
    while i <= end {
        if i == end || data[i] == 0 {
            let len = i - start;
            if len >= min_len && std::str::from_utf8(&data[start..i]).is_ok() {
                out.push(start as u32);
                out.push(len as u32);
            }
            start = i + 1;
        }
        i += 1;
    }
    out
}

/// UTF-16LE 可打印 ASCII 串（`lo in 0x20..=0x7e && hi == 0`）的候选区间 —— 对应
/// `StringCensus.utf16LeStrings` 的扫描循环：**命中后 i += 2，未命中 i += 1**（字节错位扫描，
/// 与旧实现完全一致）。返回扁平 `[offset, len, ...]`，`len` 是字节数（偶数）。
pub fn scan_utf16le_runs(data: &[u8], from: usize, to: usize, min_len: usize) -> Vec<u32> {
    let mut out: Vec<u32> = Vec::new();
    let end = to.min(data.len());
    if from + 1 >= end {
        return out;
    }
    let mut i = from;
    let mut run_start: Option<usize> = None;
    while i + 1 < end {
        let lo = data[i];
        let hi = data[i + 1];
        let printable = (0x20..=0x7e).contains(&lo) && hi == 0;
        if printable {
            if run_start.is_none() {
                run_start = Some(i);
            }
            i += 2;
        } else {
            if let Some(rs) = run_start {
                if i - rs >= min_len {
                    out.push(rs as u32);
                    out.push((i - rs) as u32);
                }
            }
            run_start = None;
            i += 1;
        }
    }
    if let Some(rs) = run_start {
        if end - rs >= min_len {
            out.push(rs as u32);
            out.push((end - rs) as u32);
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::scan_utf8_cstrings;

    #[test]
    fn splits_on_nul_and_filters_short() {
        let data = b"hello\0hi\0world\0\0abc\0";
        let got = scan_utf8_cstrings(data, 0, data.len(), 4);
        // "hello"(0,5)、"world"(9,5)；"hi"(6,2)、""(15,0)、"abc"(16,3) 都因 <4 被过滤
        assert_eq!(got, vec![0, 5, 9, 5]);
    }

    #[test]
    fn respects_bounds() {
        let data = b"aaaa\0bbbb\0cccc\0";
        // from 指向 "bbbb" 的中段 → 片段被截断，仍合法
        let got = scan_utf8_cstrings(data, 7, 15, 2);
        assert_eq!(got, vec![7, 2, 10, 4]);
        assert!(scan_utf8_cstrings(data, 5, 5, 1).is_empty());
        assert!(scan_utf8_cstrings(data, 99, 200, 1).is_empty());
    }

    #[test]
    fn rejects_invalid_utf8() {
        // 0xFF 不是合法 UTF-8 起始字节；0xC0 0x80 是 overlong NUL
        let data = b"ok\0\xff\xfe\0good\0\xc0\x80\0tail\0";
        let got = scan_utf8_cstrings(data, 0, data.len(), 2);
        assert_eq!(got, vec![0, 2, 6, 4, 14, 4]);
    }

    #[test]
    fn accepts_utf8_multibyte_and_cjk() {
        let data = "中文abc\0".as_bytes();
        let got = scan_utf8_cstrings(data, 0, data.len(), 4);
        assert_eq!(got, vec![0, data.len() as u32 - 1]);
    }

    #[test]
    fn utf16le_runs_detect_and_align() {
        // "AB" + NUL padding: 0x41 0x00 0x42 0x00 ；再接 0x00 0x00 结束
        let mut d = vec![0x41u8, 0x00, 0x42, 0x00, 0x43, 0x00];
        d.push(0x00);
        d.push(0x00); // 0x00 0x00 终止
        let got = super::scan_utf16le_runs(&d, 0, d.len(), 4);
        assert_eq!(got, vec![0, 6]);
        // 要求至少 8 字节 → 6 字节的 run 被过滤
        assert!(super::scan_utf16le_runs(&d, 0, d.len(), 8).is_empty());
        // 奇数字节起始（未对齐）也能扫到（i += 1 错位）
        let mut d2 = vec![0xFFu8, 0x41, 0x00, 0x42, 0x00, 0x43, 0x00, 0x44, 0x00, 0x45, 0x00, 0x00, 0x00];
        let got2 = super::scan_utf16le_runs(&d2, 0, d2.len(), 8);
        assert_eq!(got2, vec![1, 10]);
        // 截断（末尾不足 u16）不影响
        assert!(super::scan_utf16le_runs(&[0x41, 0x00, 0x42, 0x00, 0x43], 0, 5, 8).is_empty());
    }
}
