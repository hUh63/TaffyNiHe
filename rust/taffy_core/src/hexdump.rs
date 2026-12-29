//! 标准 hex dump 文本生成（对应 Kotlin `core/HexDump.text`，原 `AnalysisWorkspace.hexDumpBytes`）。
//!
//! 格式与旧实现逐字一致：
//!  - 每行 16 字节：`%08x  ` 偏移 + 16 个 `%02x `（不足 16 字节补 3 空格）+ 第 8 字节后多一个空格
//!    + 一个空格 + ASCII（32..=126，其余 `.`）；
//!  - 行尾 `\n`，最后一行不带换行；空输入返回空串。
//!
//! 为什么值得下沉：旧 Kotlin 每字节一次 `String.format("%02x ")` + 每行一次 `"%08x  ".format`
//! —— 4 KiB 就是 4000+ 次 `java.util.Formatter` 解析（每次 `format` 都要重建解析状态），
//! 是地址查看器/十六进制面板里最贵的一段纯文本处理。

const HEX_LOWER: &[u8; 16] = b"0123456789abcdef";

/// 一行的十六进制字符布局（不含偏移）：16 组「两字符 + 空格」，第 8 组后多一个空格。
const LINE_BYTES: usize = 16;
/// 偏移 + 2 空格 = 10；16 组 = 16*3 + 1（中点空格）= 49；再 1 个分隔空格；ASCII 16；换行 1。
const LINE_CAP: usize = 10 + LINE_BYTES * 3 + 1 + 1 + LINE_BYTES + 1;

/// 把 `bytes` 渲染成 hex dump 文本（偏移从 `base` 开始）。
pub fn format(bytes: &[u8], base: i64) -> String {
    if bytes.is_empty() {
        return String::new();
    }
    let lines = (bytes.len() + LINE_BYTES - 1) / LINE_BYTES;
    let mut out: Vec<u8> = Vec::with_capacity(lines * LINE_CAP);
    let mut line = 0usize;
    while line < lines {
        let start = line * LINE_BYTES;
        let n = LINE_BYTES.min(bytes.len() - start);
        // 偏移：%08x（≥8 位零填充，小写；base 为负数时按 64 位补码输出，与 Java %x 一致）
        let addr = (base as u64).wrapping_add(start as u64);
        let mut adigits = [0u8; 16];
        let mut alen = 0usize;
        let mut v = addr;
        loop {
            adigits[alen] = HEX_LOWER[(v & 0xf) as usize];
            alen += 1;
            v >>= 4;
            if v == 0 || alen == 16 {
                break;
            }
        }
        if alen < 8 {
            for _ in alen..8 {
                out.push(b'0');
            }
        }
        for k in (0..alen).rev() {
            out.push(adigits[k]);
        }
        out.extend_from_slice(b"  ");
        // 16 字节 hex（不足补 3 空格；第 8 组后多一个空格）
        let mut j = 0usize;
        while j < LINE_BYTES {
            if j < n {
                let b = bytes[start + j];
                out.push(HEX_LOWER[(b >> 4) as usize]);
                out.push(HEX_LOWER[(b & 0xf) as usize]);
                out.push(b' ');
            } else {
                out.extend_from_slice(b"   ");
            }
            if j == 7 {
                out.push(b' ');
            }
            j += 1;
        }
        out.push(b' ');
        // ASCII
        let mut k = 0usize;
        while k < n {
            let c = bytes[start + k];
            out.push(if (32..=126).contains(&c) { c } else { b'.' });
            k += 1;
        }
        if line + 1 < lines {
            out.push(b'\n');
        }
        line += 1;
    }
    // 全部输出都是 ASCII（偏移是十六进制、内容为可打印字符或 '.'），必然合法 UTF-8
    unsafe { String::from_utf8_unchecked(out) }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn matches_kotlin_format_exactly() {
        // 期望值由旧 Kotlin 实现的逐字符格式推演而来（偏移 8 位 + 16 组 + 中点空格 + 分隔空格 + ASCII）
        assert_eq!(
            format(b"Hello, world!", 0x1000),
            "00001000  48 65 6c 6c 6f 2c 20 77  6f 72 6c 64 21           Hello, world!"
        );
    }

    #[test]
    fn full_line_and_second_line() {
        let data: Vec<u8> = (0u8..18).collect();
        let want = "00000000  00 01 02 03 04 05 06 07  08 09 0a 0b 0c 0d 0e 0f  ................\n00000010  10 11                                             ..";
        assert_eq!(format(&data, 0), want);
    }

    #[test]
    fn empty_and_non_printable() {
        assert_eq!(format(b"", 0), "");
        assert_eq!(
            format(&[0x00, 0x1f, 0x7f, 0x80, 0xff], 0),
            "00000000  00 1f 7f 80 ff                                    ....."
        );
        assert_eq!(format(&[0x20, 0x7e], 4), "00000004  20 7e                                              ~");
    }

    #[test]
    fn base_is_zero_padded_hex_and_grows() {
        assert_eq!(format(&[0xaa], 0xffffffff), "ffffffff  aa                                                .");
        assert_eq!(format(&[0xaa], 0x1_0000_0000), "100000000  aa                                                .");
    }

    #[test]
    fn large_input_line_count() {
        let data = vec![0x41u8; 4096];
        let s = format(&data, 0);
        assert_eq!(s.lines().count(), 256);
        assert!(s.starts_with("00000000  41 41 41 41 41 41 41 41  41 41 41 41 41 41 41 41  AAAAAAAAAAAAAAAA"));
        assert!(!s.ends_with('\n'));
    }
}
