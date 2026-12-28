//! 多关键字出现次数统计（对应 Kotlin `GuardSignatures.scanBytes` / `scanText` 的 `countOf` 批量版）。
//!
//! 原实现对每个 needle 跑一次 `String.indexOf(needle, from)`：扫描一份 32 MiB 的 SO 抽样
//! （`GuardScanTool.MAX_SO_SAMPLE`）时是 57 个 needle × 32 MiB 的整段扫描，而且先把整份
//! `byte[]` 按 ISO-8859-1 拷成一个 32 MiB 的 `String` —— 每扫一份 SO 就多一份 32 MiB 的分配。
//!
//! 这里对原始字节做**一次遍历**：先按首字节给 needle 建桶，逐位置只看同首字节的 needle；
//! 命中后计数，并给该 needle 记下「最早允许的下一个起点」= i + len（与 Kotlin
//! `countOf` 的 `indexOf(needle, idx + needle.length)` **不重叠**语义一致）。
//! 计数上限 `COUNT_CAP = 999` 与 Kotlin `countOf` 的默认 `cap` 一致。

/// 单个 needle 的计数上限（与 Kotlin `countOf(text, needle, cap = 999)` 一致）。
pub const COUNT_CAP: i32 = 999;

/// `blob` = 各 needle 以 0x00 分隔拼接（needle 本身不含 0，Kotlin 侧已保证）；
/// `count` = needle 数量。返回等长的计数数组（空 needle 计 0）。
pub fn count_needles(haystack: &[u8], blob: &[u8], count: usize) -> Vec<i32> {
    let mut counts = vec![0i32; count];
    if count == 0 || haystack.is_empty() {
        return counts;
    }
    // 按 0x00 切成 count 段（Kotlin 侧每个 needle 后都带一个分隔符，尾部会多出一个空段，忽略）
    let mut needles: Vec<&[u8]> = Vec::with_capacity(count);
    let mut it = blob.split(|&b| b == 0);
    for _ in 0..count {
        needles.push(it.next().unwrap_or(&[]));
    }
    // 首字节桶：逐位置只看「首字节相同」的 needle。
    // 两层预筛：mask1（首字节）+ mask2（前两字节，65536 项，仅 len>=2 的 needle）——
    // 随机数据里「首字节撞上」的概率是 1/10 量级，再叠一层两字节掩码后只剩万分之几，
    // 内层 slice 比较次数直接降两个数量级。
    let mut buckets: [Vec<usize>; 256] = std::array::from_fn(|_| Vec::new());
    let mut mask1 = [0u8; 256];
    let mut single = [0u8; 256];
    let mut mask2 = vec![0u8; 65536];
    for (idx, n) in needles.iter().enumerate() {
        if n.is_empty() {
            continue;
        }
        buckets[n[0] as usize].push(idx);
        mask1[n[0] as usize] = 1;
        if n.len() == 1 {
            single[n[0] as usize] = 1;
        } else {
            mask2[((n[0] as usize) << 8) | (n[1] as usize)] = 1;
        }
    }
    // 每个 needle 最早允许的下一个匹配起点（不重叠）
    let mut next_ok: Vec<usize> = vec![0usize; count];
    let n = haystack.len();
    let mut i = 0usize;
    while i < n {
        let b = haystack[i] as usize;
        if mask1[b] != 0 {
            let maybe = single[b] != 0
                || (i + 1 < n && mask2[(b << 8) | (haystack[i + 1] as usize)] != 0);
            if maybe {
                for &idx in &buckets[b] {
                    let needle = needles[idx];
                    let l = needle.len();
                    if i >= next_ok[idx] && i + l <= n && &haystack[i..i + l] == needle {
                        if counts[idx] < COUNT_CAP {
                            counts[idx] += 1;
                        }
                        next_ok[idx] = i + l;
                    }
                }
            }
        }
        i += 1;
    }
    counts
}

/// 与 Kotlin `countOf(text, needle, cap)` 同语义的单个 needle 计数（测试与 bench 用）。
pub fn count_one(haystack: &[u8], needle: &[u8]) -> i32 {
    if needle.is_empty() {
        return 0;
    }
    count_needles(haystack, needle, 1)[0]
}

#[cfg(test)]
mod tests {
    use super::*;

    fn blob_of(needles: &[&str]) -> (Vec<u8>, usize) {
        let mut b = Vec::new();
        for n in needles {
            b.extend_from_slice(n.as_bytes());
            b.push(0);
        }
        (b, needles.len())
    }

    #[test]
    fn counts_multiple_needles_in_one_pass() {
        let hay = b"xxTracerPid=1 frida here TracerPid=2 magisk frida";
        let (blob, k) = blob_of(&["TracerPid", "frida", "magisk", "nope"]);
        let c = count_needles(hay, &blob, k);
        assert_eq!(c, vec![2, 2, 1, 0]);
    }

    #[test]
    fn non_overlapping_like_kotlin_countof() {
        // Kotlin countOf("aaa", "aa") == 1（indexOf 从 idx+len 继续）
        assert_eq!(count_one(b"aaa", b"aa"), 1);
        // "aaaa" → 2（0..2 与 2..4）
        assert_eq!(count_one(b"aaaa", b"aa"), 2);
        // 单字节重叠计数
        assert_eq!(count_one(b"aaaa", b"a"), 4);
    }

    #[test]
    fn edge_cases() {
        let (blob, k) = blob_of(&["", "ab", "abcdef"]);
        let c = count_needles(b"ab", &blob, k);
        assert_eq!(c, vec![0, 1, 0]);
        // 空 haystack / count=0
        assert_eq!(count_needles(b"", &blob, k), vec![0, 0, 0]);
        assert!(count_needles(b"abc", &blob, 0).is_empty());
        // 匹配在末尾
        assert_eq!(count_one(b"xyzab", b"ab"), 1);
        // 不同首字节的 needle 不会互相影响
        let (b2, k2) = blob_of(&["aa", "ba", "ab"]);
        assert_eq!(count_needles(b"abab", &b2, k2), vec![0, 1, 2]); // ba 在 1..3
    }

    #[test]
    fn cap_at_999() {
        let hay = vec![b'a'; 5000];
        let (blob, k) = blob_of(&["a"]);
        let c = count_needles(&hay, &blob, k);
        assert_eq!(c, vec![COUNT_CAP]);
    }

    #[test]
    fn matches_kotlin_on_random_data() {
        // 与「逐 needle 朴素扫描」这一 Kotlin 语义逐项对账
        let mut x: u32 = 0x1234_5678;
        let mut hay = Vec::with_capacity(4096);
        for _ in 0..4096 {
            x = x.wrapping_mul(1664525).wrapping_add(1013904223);
            hay.push(b"abcde"[((x >> 24) % 5) as usize]);
        }
        let needles = ["ab", "abc", "de", "cba", "ee"];
        let (blob, k) = blob_of(&needles);
        let got = count_needles(&hay, &blob, k);
        for (idx, nd) in needles.iter().enumerate() {
            // 朴素语义参考实现
            let mut want = 0i32;
            let nb = nd.as_bytes();
            let mut p = 0usize;
            while p + nb.len() <= hay.len() {
                if &hay[p..p + nb.len()] == nb {
                    want += 1;
                    p += nb.len();
                } else {
                    p += 1;
                }
            }
            assert_eq!(got[idx], want, "needle {}", nd);
        }
    }
}
