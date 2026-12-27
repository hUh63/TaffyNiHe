//! 带掩码的字节模式搜索（对应 Kotlin `fallbackByteSearch` 的内循环）。
//!
//! 语义与 `ParsedBytePattern.matchesAt` 一致：逐字节 `(data ^ value) & mask == 0`
//! 才算命中；命中后 `pos += pattern_len`（不重叠），未命中 `pos += 1`。
//! 首字节先做「掩码过滤」预筛，绝大多数位置只看一个字节就能跳过。

/// `masks[i]` 为 0 表示该字节任意（通配符；`.` 半字节通配在 Kotlin 侧已折算进 mask）。
/// 返回命中位置（从 `start` 起，非重叠），最多 `max_hits` 个。
pub fn search(
    data: &[u8],
    values: &[u8],
    masks: &[u8],
    start: usize,
    end: usize,
    max_hits: usize,
) -> Vec<usize> {
    let n = values.len();
    let mut out = Vec::new();
    if n == 0 || masks.len() != n || max_hits == 0 {
        return out;
    }
    let len = data.len();
    let start = start.min(len);
    let end = end.min(len);
    if end < start || end - start < n {
        return out;
    }
    let last_pos = end - n;
    let v0 = values[0];
    let m0 = masks[0];
    let mut pos = start;
    while pos <= last_pos {
        if (data[pos] ^ v0) & m0 != 0 {
            pos += 1;
            continue;
        }
        let mut ok = true;
        let mut i = 1usize;
        while i < n {
            if (data[pos + i] ^ values[i]) & masks[i] != 0 {
                ok = false;
                break;
            }
            i += 1;
        }
        if ok {
            out.push(pos);
            if out.len() >= max_hits {
                break;
            }
            pos += n;
        } else {
            pos += 1;
        }
    }
    out
}

/// 精确字节子串查找（对应 `CryptoFingerprint.indexOf` / `XorDexScanner` 之类的手写 indexOf）。
/// 首字节预筛；返回绝对下标或 None。
pub fn find_bytes(haystack: &[u8], needle: &[u8], from: usize) -> Option<usize> {
    let n = needle.len();
    if n == 0 || haystack.len() < n || from > haystack.len() - n {
        return None;
    }
    let first = needle[0];
    let mut i = from;
    let last = haystack.len() - n;
    while i <= last {
        if haystack[i] == first && &haystack[i..i + n] == needle {
            return Some(i);
        }
        i += 1;
    }
    None
}

#[cfg(test)]
mod tests {
    use super::search;

    #[test]
    fn plain_search() {
        let data = b"\x00\x11\x22\x33\x11\x22\x44\x11\x22";
        let hits = search(data, &[0x11, 0x22], &[0xFF, 0xFF], 0, data.len(), 100);
        assert_eq!(hits, vec![1, 4, 7]);
    }

    #[test]
    fn respects_start_end_bounds() {
        let data = b"\x11\x22\x11\x22\x11\x22";
        let hits = search(data, &[0x11, 0x22], &[0xFF, 0xFF], 2, 5, 100);
        assert_eq!(hits, vec![2]);
    }

    #[test]
    fn wildcard_nibble_and_byte() {
        // 0x1? 匹配 0x10..0x1F：mask 0xF0 / value 0x10；第二个字节 mask=0 全通配
        let data = &[0x2F, 0x1A, 0x00, 0x10, 0x00, 0x1F, 0x00];
        let hits = search(data, &[0x10, 0x00], &[0xF0, 0x00], 0, data.len(), 100);
        assert_eq!(hits, vec![1, 3, 5]);
    }

    #[test]
    fn non_overlapping_and_cap() {
        let data = b"aaaaaaaaaa";
        let hits = search(data, b"aa", &[0xFF, 0xFF], 0, data.len(), 3);
        assert_eq!(hits, vec![0, 2, 4]);
        let all = search(data, b"aa", &[0xFF, 0xFF], 0, data.len(), 100);
        assert_eq!(all, vec![0, 2, 4, 6, 8]);
    }

    #[test]
    fn degenerate_inputs() {
        assert!(search(b"", b"", &[], 0, 0, 10).is_empty());
        assert!(search(b"abc", b"", &[], 0, 3, 10).is_empty());
        assert!(search(b"abc", b"ab", &[0xFF], 0, 3, 10).is_empty());
        assert!(search(b"abc", b"abcd", &[0xFF; 4], 0, 3, 10).is_empty());
        assert!(search(b"abc", b"ab", &[0xFF, 0xFF], 2, 2, 10).is_empty());
        assert!(search(b"abc", b"a", &[0xFF], 5, 99, 10).is_empty());
        assert!(search(b"abc", b"a", &[0xFF], 0, 99, 0).is_empty());
    }

    #[test]
    fn find_bytes_basic_and_bounds() {
        let h = b"xxABABABzz";
        assert_eq!(super::find_bytes(h, b"ABAB", 0), Some(2));
        assert_eq!(super::find_bytes(h, b"ABAB", 3), Some(4));
        assert_eq!(super::find_bytes(h, b"ABAB", 5), None); // 6 起是 "ABzz"，不匹配
        assert_eq!(super::find_bytes(h, b"ABAB", 7), None);
        assert_eq!(super::find_bytes(h, b"", 0), None);
        assert_eq!(super::find_bytes(b"ab", b"abc", 0), None);
        assert_eq!(super::find_bytes(b"abc", b"abc", 9), None);
        assert_eq!(super::find_bytes(b"abc", b"c", 0), Some(2));
    }
}
