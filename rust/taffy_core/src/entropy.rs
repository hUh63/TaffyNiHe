//! 字节熵（Shannon，bits/byte）与分段熵。
//!
//! 对应 `ElfOverviewBuilder.calcEntropy` / `calcEntropyBuckets`：
//!  - 打开 SO 时会对整份字节按 64 段做直方图统计（Kotlin 逐字节 `cnt[byte]++`），
//!    大 SO 上这是 overview 里最大的单点 CPU 开销；
//!  - 公式与 Kotlin 完全一致：`e -= p * ln(p) * (1 / ln 2)`（不用 `log2`，
//!    避免与旧实现出现最后一位浮点差）。

const INV_LN2: f64 = 1.0 / std::f64::consts::LN_2;

/// `data[offset .. offset+length)` 的熵；非法区间按旧实现返回 0.0。
pub fn entropy(data: &[u8], offset: usize, length: usize) -> f64 {
    if length == 0 || offset >= data.len() {
        return 0.0;
    }
    let end = data.len().min(offset.saturating_add(length));
    let n = end - offset;
    if n == 0 {
        return 0.0;
    }
    let mut cnt = [0u32; 256];
    for &b in &data[offset..end] {
        cnt[b as usize] += 1;
    }
    let nf = n as f64;
    let mut e = 0.0f64;
    for c in cnt.iter() {
        if *c == 0 {
            continue;
        }
        let p = *c as f64 / nf;
        e -= p * p.ln() * INV_LN2;
    }
    e
}

/// 按 `bucket_count` 等分整份数据，返回每段的熵（空段 0.0）。
/// `bucket_size = max(1, ceil(len / bucket_count))` —— 与旧实现同式。
pub fn entropy_buckets(data: &[u8], bucket_count: usize) -> Vec<f64> {
    if data.is_empty() || bucket_count == 0 {
        return Vec::new();
    }
    let bucket_size = std::cmp::max(1, (data.len() + bucket_count - 1) / bucket_count);
    let mut out = Vec::with_capacity(bucket_count);
    for i in 0..bucket_count {
        let start = i * bucket_size;
        if start >= data.len() {
            out.push(0.0);
        } else {
            let len = bucket_size.min(data.len() - start);
            out.push(entropy(data, start, len));
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn empty_and_constant_are_zero() {
        assert_eq!(entropy(b"", 0, 0), 0.0);
        assert_eq!(entropy(&[7u8; 1000], 0, 1000), 0.0);
        assert_eq!(entropy(b"abc", 9, 5), 0.0); // offset 越界 → 0
    }

    #[test]
    fn uniform_two_symbols_is_one_bit() {
        let mut v = Vec::new();
        for i in 0..1000 {
            v.push(if i % 2 == 0 { 0u8 } else { 1u8 });
        }
        let e = entropy(&v, 0, v.len());
        assert!((e - 1.0).abs() < 1e-9, "e={e}");
    }

    #[test]
    fn all_bytes_once_is_8_bits() {
        let v: Vec<u8> = (0..=255u8).collect();
        let e = entropy(&v, 0, v.len());
        assert!((e - 8.0).abs() < 1e-9, "e={e}");
    }

    #[test]
    fn buckets_cover_tail_and_match_manual() {
        // 长度 10，3 段 → bucket_size = ceil(10/3) = 4 → [0,4) [4,8) [8,10)
        let v = [0u8, 0, 1, 1, 2, 2, 3, 3, 4, 4];
        let b = entropy_buckets(&v, 3);
        assert_eq!(b.len(), 3);
        assert!((b[0] - 1.0).abs() < 1e-9);
        assert!((b[1] - 1.0).abs() < 1e-9);
        assert_eq!(b[2], 0.0); // [8,10) = 4,4 → 常量 → 0 bit
        // 段数比数据长：后面的段是 0.0
        let b2 = entropy_buckets(&[1u8, 2], 8);
        assert_eq!(b2.len(), 8);
        assert_eq!(b2[1], 0.0);
        assert!(entropy_buckets(b"", 4).is_empty());
    }
}
