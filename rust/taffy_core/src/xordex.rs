//! 加密 / Random-XOR DEX 的候选扫描（对应 `XorDexScanner.scan` 的候选检测部分）。
//!
//! 为什么下沉：旧 Kotlin 实现对 `data` 的**每个偏移**都调用 `evaluate()`——先 `ByteArray(112)`
//! 再逐字节 xor 填满，然后才看 magic/版本；几十 MB 的 dump 上等于「每字节一次分配 + 112 次 xor」。
//! Rust 版逐字节只做无分配的廉价头部校验（magic → 版本 → header_size → endian_tag → file_size），
//! 只有通过头部校验的候选才返回给 Kotlin 做 adler32/sha1 双校验（与原文一致）。
//!
//! 语义与 Kotlin `scan` 一一对应：
//!  - plain：`data[i..i+4] == "dex\n"`；
//!  - xor1：`k0 = data[i] ^ 'd'`，`k0 != 0`，4 个 magic 字节都能被 k0 repr 出来；
//!  - xorn：`n ∈ 2..=4`，key[j] = data[i+j] ^ magic[j] (j<n)，余下的 magic 字节用 key[j % n] 验证；
//!    全同字节的 key 视为 xor1 已覆盖，跳过；第一个通过的 n 就 `break`（不再试更大的 n）。

pub const MAGIC: [u8; 4] = [0x64, 0x65, 0x78, 0x0A]; // "dex\n"
pub const HEADER_SIZE: usize = 112;
const MAX_DEX_BYTES: u32 = 256 * 1024 * 1024;

pub const MODE_PLAIN: u8 = 0;
pub const MODE_XOR1: u8 = 1;
pub const MODE_XORN: u8 = 2;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Cand {
    pub offset: usize,
    pub mode: u8,
    pub key_len: usize,
    pub key: [u8; 4],
}

#[inline]
fn dec(data: &[u8], off: usize, key: &[u8], j: usize) -> u8 {
    if key.is_empty() {
        data[off + j]
    } else {
        data[off + j] ^ key[j % key.len()]
    }
}

#[inline]
fn u32_at(data: &[u8], off: usize, key: &[u8], o: usize) -> u32 {
    (dec(data, off, key, o) as u32)
        | ((dec(data, off, key, o + 1) as u32) << 8)
        | ((dec(data, off, key, o + 2) as u32) << 16)
        | ((dec(data, off, key, o + 3) as u32) << 24)
}

/// `evaluate()` 的廉价头部校验（不等价于「命中」：还要 Kotlin 做 adler32/sha1）。
pub fn header_ok(data: &[u8], off: usize, key: &[u8]) -> bool {
    if off + HEADER_SIZE > data.len() {
        return false;
    }
    for j in 0..4 {
        if dec(data, off, key, j) != MAGIC[j] {
            return false;
        }
    }
    let v0 = dec(data, off, key, 4);
    let v1 = dec(data, off, key, 5);
    let v2 = dec(data, off, key, 6);
    if v0 != 0x30 {
        return false;
    }
    if !(0x30..=0x39).contains(&v1) || !(0x30..=0x39).contains(&v2) {
        return false;
    }
    if u32_at(data, off, key, 36) != 0x70 {
        return false;
    }
    let endian = u32_at(data, off, key, 40);
    if endian != 0x12345678 && endian != 0x78563412 {
        return false;
    }
    let file_size = u32_at(data, off, key, 32);
    if file_size < HEADER_SIZE as u32 || file_size > MAX_DEX_BYTES {
        return false;
    }
    true
}

/// 扫描候选（顺序与 Kotlin 旧实现一致：先 plain 全扫，再逐偏移 xor1 → xorn）。
pub fn scan_candidates(
    data: &[u8],
    plain: bool,
    xor1: bool,
    xorn: bool,
    max_hits: usize,
) -> Vec<Cand> {
    let mut out: Vec<Cand> = Vec::new();
    let n = data.len();
    if n < HEADER_SIZE || max_hits == 0 {
        return out;
    }
    if plain {
        let mut i = 0usize;
        while i + 4 <= n {
            if data[i] == MAGIC[0]
                && data[i + 1] == MAGIC[1]
                && data[i + 2] == MAGIC[2]
                && data[i + 3] == MAGIC[3]
                && header_ok(data, i, &[])
            {
                out.push(Cand { offset: i, mode: MODE_PLAIN, key_len: 0, key: [0; 4] });
                if out.len() >= max_hits {
                    return out;
                }
            }
            i += 1;
        }
    }
    if xor1 || xorn {
        let mut i = 0usize;
        while i + HEADER_SIZE <= n {
            let k0 = data[i] ^ MAGIC[0];
            if xor1 && k0 != 0
                && (data[i + 1] ^ k0) == MAGIC[1]
                && (data[i + 2] ^ k0) == MAGIC[2]
                && (data[i + 3] ^ k0) == MAGIC[3]
                && header_ok(data, i, &[k0])
            {
                out.push(Cand { offset: i, mode: MODE_XOR1, key_len: 1, key: [k0, 0, 0, 0] });
                if out.len() >= max_hits {
                    return out;
                }
            }
            if xorn {
                let mut keybuf = [0u8; 4];
                for nn in 2..=4usize {
                    for j in 0..nn {
                        keybuf[j] = data[i + j] ^ MAGIC[j];
                    }
                    let mut ok = true;
                    for j in nn..4usize {
                        if (data[i + j] ^ keybuf[j % nn]) != MAGIC[j] {
                            ok = false;
                            break;
                        }
                    }
                    if !ok {
                        continue;
                    }
                    let mut all_same = true;
                    for t in 1..nn {
                        if keybuf[t] != keybuf[0] {
                            all_same = false;
                            break;
                        }
                    }
                    if all_same {
                        continue;
                    }
                    if header_ok(data, i, &keybuf[..nn]) {
                        out.push(Cand { offset: i, mode: MODE_XORN, key_len: nn, key: keybuf });
                        if out.len() >= max_hits {
                            return out;
                        }
                    }
                    break;
                }
            }
            i += 1;
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    fn mkdex(version: &[u8; 3], file_size: u32) -> Vec<u8> {
        let mut v = vec![0u8; HEADER_SIZE.max(256)];
        v[0..4].copy_from_slice(&MAGIC);
        v[4..7].copy_from_slice(version);
        v[32..36].copy_from_slice(&file_size.to_le_bytes());
        v[36..40].copy_from_slice(&0x70u32.to_le_bytes());
        v[40..44].copy_from_slice(&0x12345678u32.to_le_bytes());
        v
    }

    #[test]
    fn plain_candidate_found() {
        let d = mkdex(b"035", 256);
        let c = scan_candidates(&d, true, false, false, 8);
        assert_eq!(c.len(), 1);
        assert_eq!(c[0].offset, 0);
        assert_eq!(c[0].mode, MODE_PLAIN);
    }

    #[test]
    fn xor1_candidate_found_with_key() {
        let d0 = mkdex(b"039", 256);
        let k = 0x5Au8;
        let d: Vec<u8> = d0.iter().map(|b| b ^ k).collect();
        let c = scan_candidates(&d, true, true, true, 8);
        // plain 不命中；xor1 命中（key=0x5A）；xorN 可能也会对同一偏移给出 n=1 之外的结果，
        // 但全同字节检查只排除全同 key；n=2、3 检查会失败（因为 magic 已由单字节解出 → keybuf 全同 → 跳过）
        assert!(c.iter().any(|x| x.offset == 0 && x.mode == MODE_XOR1 && x.key[0] == k && x.key_len == 1));
    }

    #[test]
    fn xorn_candidate_found_two_byte_key() {
        let d0 = mkdex(b"035", 256);
        let key = [0x11u8, 0x22u8];
        let d: Vec<u8> = d0
            .iter()
            .enumerate()
            .map(|(i, b)| b ^ key[i % 2])
            .collect();
        let c = scan_candidates(&d, false, false, true, 8);
        let hit = c.iter().find(|x| x.offset == 0).expect("xorn hit");
        assert_eq!(hit.mode, MODE_XORN);
        assert_eq!(hit.key_len, 2);
        assert_eq!(&hit.key[..2], &key);
    }

    #[test]
    fn rejects_bad_headers_and_short_data() {
        // 只有 magic，没有合法 header
        let bad = b"dex\n035\0\0\0\0\0\0\0\0\0\0\0\0\0\0\0\0\0\0\0\0".to_vec();
        assert!(scan_candidates(&bad, true, true, true, 8).is_empty());
        assert!(scan_candidates(b"dex\n", true, true, true, 8).is_empty());
        // 版本不是 03x
        let mut d = mkdex(b"035", 256);
        d[4] = 0x40;
        assert!(scan_candidates(&d, true, true, true, 8).is_empty());
        // endian 不对
        let mut d2 = mkdex(b"035", 256);
        d2[40..44].copy_from_slice(&0xDEADBEEFu32.to_le_bytes());
        assert!(scan_candidates(&d2, true, true, true, 8).is_empty());
        // file_size 超上限
        let d3 = mkdex(b"035", MAX_DEX_BYTES + 1);
        assert!(scan_candidates(&d3, true, true, true, 8).is_empty());
        // maxHits=0
        let d4 = mkdex(b"035", 256);
        assert!(scan_candidates(&d4, true, true, true, 0).is_empty());
    }
}
