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
}
