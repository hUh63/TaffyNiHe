//! 十六进制编解码（对应 Kotlin `core/HexCodec`）。
//!
//! 与 Kotlin 实现的语义对齐：
//!  - `encode_hex`：小写、每字节两位、无分隔。
//!  - `decode_hex`：先滤掉 `' '` / `'\n'` / `'\r'` / `'\t'` / `','`，再按两位一组解析；
//!    清洗后为空、奇数长度或出现非 hex 字符 → `None`（对应 Kotlin 的 `null`）。
//!  - 只处理 ASCII 字节：输入含非 ASCII 时由 JNI 层返回「无法处理」，
//!    因为 Kotlin 的 `Character.digit(c, 16)` 会把阿拉伯数字等 Unicode 数字也算 0..15，
//!    这点行为差异必须由 fallback 保留。

const HEX_LOWER: &[u8; 16] = b"0123456789abcdef";
const HEX_UPPER: &[u8; 16] = b"0123456789ABCDEF";

/// 字节 → 小写十六进制串。
pub fn encode_hex(bytes: &[u8]) -> String {
    let mut out: Vec<u8> = Vec::with_capacity(bytes.len() * 2);
    for &b in bytes {
        out.push(HEX_LOWER[(b >> 4) as usize]);
        out.push(HEX_LOWER[(b & 0x0f) as usize]);
    }
    // SAFETY: 输出全部来自 HEX_LOWER，必然是合法 ASCII。
    unsafe { String::from_utf8_unchecked(out) }
}

/// 字节 → 大写十六进制、空格分隔（对应 Kotlin `PatchByteUtils.hexBytes`：
/// `bytes.joinToString(" ") { "%02X".format(it) }`）。空数组 → 空串。
///
/// 原 Kotlin 每个字节一次 `String.format`（Formatter 解析格式串 + 装箱），
/// 补丁/差异报告在长区间上是可见开销；这里查表直写，一次分配。
pub fn encode_hex_upper_spaced(bytes: &[u8]) -> String {
    if bytes.is_empty() {
        return String::new();
    }
    let mut out: Vec<u8> = Vec::with_capacity(bytes.len() * 3 - 1);
    for (i, &b) in bytes.iter().enumerate() {
        if i > 0 {
            out.push(b' ');
        }
        out.push(HEX_UPPER[(b >> 4) as usize]);
        out.push(HEX_UPPER[(b & 0x0f) as usize]);
    }
    // SAFETY: 输出全部来自 HEX_UPPER 与空格，必然是合法 ASCII。
    unsafe { String::from_utf8_unchecked(out) }
}

#[inline]
fn nibble(c: u8) -> Option<u8> {
    match c {
        b'0'..=b'9' => Some(c - b'0'),
        b'a'..=b'f' => Some(c - b'a' + 10),
        b'A'..=b'F' => Some(c - b'A' + 10),
        _ => None,
    }
}

/// 清洗后解码十六进制串。调用方需保证 `s` 全为 ASCII。
pub fn decode_hex(s: &[u8]) -> Option<Vec<u8>> {
    let mut clean: Vec<u8> = Vec::with_capacity(s.len());
    for &c in s {
        if c == b' ' || c == b'\n' || c == b'\r' || c == b'\t' || c == b',' {
            continue;
        }
        clean.push(c);
    }
    if clean.is_empty() || clean.len() % 2 != 0 {
        return None;
    }
    let mut out: Vec<u8> = Vec::with_capacity(clean.len() / 2);
    let mut i = 0;
    while i < clean.len() {
        let h = nibble(clean[i])?;
        let l = nibble(clean[i + 1])?;
        out.push((h << 4) | l);
        i += 2;
    }
    Some(out)
}

/// 输入是否全为 ASCII（JNI 层用来决定是否接管；含非 ASCII 就交给 Kotlin）。
pub fn is_ascii(s: &[u8]) -> bool {
    s.iter().all(|&c| c < 0x80)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn encode_lowercase() {
        assert_eq!(encode_hex(&[]), "");
        assert_eq!(encode_hex(&[0x00, 0x0f, 0x10, 0xff, 0xab]), "000f10ffab");
        assert_eq!(encode_hex(b"Hi"), "4869");
    }

    #[test]
    fn decode_plain_and_filtered() {
        assert_eq!(decode_hex(b"4869").unwrap(), b"Hi");
        assert_eq!(decode_hex(b"48 69").unwrap(), b"Hi");
        assert_eq!(decode_hex(b"48\n69\r\n").unwrap(), b"Hi");
        assert_eq!(decode_hex(b"48,69\t").unwrap(), b"Hi");
        assert_eq!(decode_hex(b"AbCdEf").unwrap(), vec![0xab, 0xcd, 0xef]);
        assert_eq!(decode_hex(b"000f10ffab").unwrap(), vec![0x00, 0x0f, 0x10, 0xff, 0xab]);
    }

    #[test]
    fn decode_rejects_invalid() {
        assert!(decode_hex(b"").is_none());
        assert!(decode_hex(b"   ").is_none());
        assert!(decode_hex(b"4").is_none());
        assert!(decode_hex(b"486").is_none());
        assert!(decode_hex(b"zz").is_none());
        assert!(decode_hex(b"0x48").is_none());
        assert!(decode_hex(b"48 6g").is_none());
        // Kotlin 的 isBlank 判定：只剩空白 + 非法字符
        assert!(decode_hex(b"\x0b\x0b").is_none());
    }

    #[test]
    fn roundtrip() {
        let mut data = Vec::with_capacity(512);
        for i in 0..512u32 {
            data.push((i.wrapping_mul(31).wrapping_add(7)) as u8);
        }
        let s = encode_hex(&data);
        assert_eq!(s.len(), data.len() * 2);
        assert!(is_ascii(s.as_bytes()));
        assert_eq!(decode_hex(s.as_bytes()).unwrap(), data);
    }

    #[test]
    fn upper_spaced_matches_join_format() {
        assert_eq!(encode_hex_upper_spaced(&[]), "");
        assert_eq!(encode_hex_upper_spaced(&[0x00]), "00");
        assert_eq!(encode_hex_upper_spaced(&[0x01, 0xab, 0xff]), "01 AB FF");
        // Kotlin "%02X".format(byte) 对负数按无符号 8 位展开（0x80 -> "80"），与查表一致。
        assert_eq!(encode_hex_upper_spaced(&[0x80u8, 0x7f]), "80 7F");
        let all: Vec<u8> = (0..=255u8).collect();
        let s = encode_hex_upper_spaced(&all);
        assert_eq!(s.len(), 256 * 3 - 1);
        assert!(s.starts_with("00 01 02"));
        assert!(s.ends_with("FD FE FF"));
    }

    #[test]
    fn ascii_check() {
        assert!(is_ascii(b"0123abcdefABCDEF \n"));
        assert!(!is_ascii("０".as_bytes()));
        assert!(!is_ascii("٣".as_bytes()));
    }
}
