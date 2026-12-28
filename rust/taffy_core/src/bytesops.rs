//! 字节序列算子：首个不同字节（SoDiff）与 key 循环 XOR（XorDexScanner.extract）。
//!
//! 两者都是「对整段字节逐字节跑」的热循环：
//!  - `first_diff`：对比两个函数的字节区间，找第一个差异（SoDiff 每个同名函数都跑一次）；
//!  - `xor_key`：按 key 循环异或还原整份 dex（size 可达几十 MB）。

/// 首个不同字节的相对偏移；完全相同 / 非法区间返回 `-1`。
pub fn first_diff(a: &[u8], ao: usize, b: &[u8], bo: usize, size: usize) -> i64 {
    if size == 0 || ao.checked_add(size).map_or(true, |e| e > a.len()) || bo.checked_add(size).map_or(true, |e| e > b.len()) {
        return -1;
    }
    let sa = &a[ao..ao + size];
    let sb = &b[bo..bo + size];
    for i in 0..size {
        if sa[i] != sb[i] {
            return i as i64;
        }
    }
    -1
}

/// 逐字节 XOR（`key` 为空时等于拷贝）；输出长度 = `size`。
pub fn xor_key(data: &[u8], offset: usize, size: usize, key: &[u8]) -> Vec<u8> {
    let mut out = vec![0u8; size];
    if key.is_empty() {
        out.copy_from_slice(&data[offset..offset + size]);
        return out;
    }
    let klen = key.len();
    for i in 0..size {
        out[i] = data[offset + i] ^ key[i % klen];
    }
    out
}

/// 差异区间列表（半开区间 `[start, end)`），对应 Kotlin `PatchByteUtils.byteDiffRanges`
/// 的两层 while 扫描：相同字节跳过，不同的一段整体作为一个区间；长度不等时尾部
/// `max(len_a, len_b)` 之后视为差异。`a`/`b` 都空返回空。
pub fn diff_ranges(a: &[u8], b: &[u8]) -> Vec<(usize, usize)> {
    let max_len = a.len().max(b.len());
    let mut out: Vec<(usize, usize)> = Vec::new();
    let mut i = 0usize;
    while i < max_len {
        if i < a.len() && i < b.len() && a[i] == b[i] {
            i += 1;
            continue;
        }
        let start = i;
        while i < max_len && !(i < a.len() && i < b.len() && a[i] == b[i]) {
            i += 1;
        }
        out.push((start, i));
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn diff_ranges_basics() {
        assert!(diff_ranges(&[], &[]).is_empty());
        assert!(diff_ranges(&[1, 2, 3], &[1, 2, 3]).is_empty());
        assert_eq!(diff_ranges(&[1, 2, 3], &[1, 9, 3]), vec![(1, 2)]);
        assert_eq!(diff_ranges(&[0, 1, 2, 3, 0], &[0, 9, 9, 3, 0]), vec![(1, 3)]);
        // 长度不等：尾部整段视为差异
        assert_eq!(diff_ranges(&[1, 2], &[1, 2, 3, 4]), vec![(2, 4)]);
        assert_eq!(diff_ranges(&[1, 2, 3, 4], &[1, 2]), vec![(2, 4)]);
        // 完全不重叠的两段
        assert_eq!(
            diff_ranges(&[1, 1, 2, 2, 3], &[9, 1, 2, 8, 3]),
            vec![(0, 1), (3, 4)]
        );
    }

    #[test]
    fn first_diff_basics() {
        let a = [1u8, 2, 3, 4, 5];
        let b = [9u8, 2, 3, 7, 5];
        assert_eq!(first_diff(&a, 0, &b, 0, 5), 0);
        assert_eq!(first_diff(&a, 1, &b, 1, 3), 2); // 2,3,4 vs 2,3,7
        assert_eq!(first_diff(&a, 1, &b, 1, 2), -1); // 2,3 vs 2,3 完全相同
        assert_eq!(first_diff(&a, 1, &b, 2, 2), 0); // 2,3 vs 3,7
        assert_eq!(first_diff(&a, 0, &b, 1, 4), 0); // 1,2,3,4 vs 2,3,7,5
        assert_eq!(first_diff(&a, 0, &b, 0, 0), -1); // size 0
        assert_eq!(first_diff(&a, 3, &b, 3, 3), -1); // 越界
    }

    #[test]
    fn xor_key_roundtrip() {
        let d: Vec<u8> = (0..100u8).collect();
        let key = [0x11u8, 0x22, 0x33];
        let enc = xor_key(&d, 0, d.len(), &key);
        for i in 0..d.len() {
            assert_eq!(enc[i], d[i] ^ key[i % 3]);
        }
        let dec = xor_key(&enc, 0, enc.len(), &key);
        assert_eq!(dec, d);
        // 空 key == 拷贝
        assert_eq!(xor_key(&d, 10, 5, &[]), d[10..15].to_vec());
    }
}
