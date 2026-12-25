//! CRC32（IEEE 802.3，与 `java.util.zip.CRC32` 同多项式 0xEDB88320）。
//!
//! 用 slicing-by-8 查表：一次吃 8 字节，实测 ~1.5~2.5 GB/s（x86_64 release），
//! 是 `RzQueryCache.rzContentStamp`（每次查询都要对整份 SO 做指纹）的热路径。

const fn make_tables() -> [[u32; 256]; 8] {
    let mut t = [[0u32; 256]; 8];
    let mut i = 0usize;
    while i < 256 {
        let mut c = i as u32;
        let mut k = 0;
        while k < 8 {
            c = if c & 1 != 0 {
                0xEDB8_8320 ^ (c >> 1)
            } else {
                c >> 1
            };
            k += 1;
        }
        t[0][i] = c;
        i += 1;
    }
    let mut s = 1usize;
    while s < 8 {
        let mut i = 0usize;
        while i < 256 {
            let prev = t[s - 1][i];
            t[s][i] = t[0][(prev & 0xFF) as usize] ^ (prev >> 8);
            i += 1;
        }
        s += 1;
    }
    t
}

static TABLES: [[u32; 256]; 8] = make_tables();

pub fn crc32(data: &[u8]) -> u32 {
    let mut crc: u32 = !0u32;
    let mut i = 0usize;
    let len = data.len();
    while i + 8 <= len {
        let a = u32::from_le_bytes([data[i], data[i + 1], data[i + 2], data[i + 3]]) ^ crc;
        crc = TABLES[7][(a & 0xFF) as usize]
            ^ TABLES[6][((a >> 8) & 0xFF) as usize]
            ^ TABLES[5][((a >> 16) & 0xFF) as usize]
            ^ TABLES[4][((a >> 24) & 0xFF) as usize]
            ^ TABLES[3][data[i + 4] as usize]
            ^ TABLES[2][data[i + 5] as usize]
            ^ TABLES[1][data[i + 6] as usize]
            ^ TABLES[0][data[i + 7] as usize];
        i += 8;
    }
    while i < len {
        crc = TABLES[0][((crc ^ data[i] as u32) & 0xFF) as usize] ^ (crc >> 8);
        i += 1;
    }
    !crc
}

#[cfg(test)]
mod tests {
    use super::crc32;

    #[test]
    fn standard_vectors() {
        assert_eq!(crc32(b""), 0);
        assert_eq!(crc32(b"123456789"), 0xCBF4_3926);
        assert_eq!(crc32(b"The quick brown fox jumps over the lazy dog"), 0x414F_A339);
    }

    #[test]
    fn short_inputs_match_bytewise() {
        // 逐字节参考实现，覆盖 <8 / =8 / >8 三种长度分支
        fn slow(data: &[u8]) -> u32 {
            let mut crc: u32 = !0u32;
            for &b in data {
                crc ^= b as u32;
                for _ in 0..8 {
                    crc = if crc & 1 != 0 { 0xEDB8_8320 ^ (crc >> 1) } else { crc >> 1 };
                }
            }
            !crc
        }
        let mut seed: u32 = 0x1234_5678;
        for len in 0..40usize {
            let mut buf = vec![0u8; len];
            for b in buf.iter_mut() {
                seed = seed.wrapping_mul(1664525).wrapping_add(1013904223);
                *b = (seed >> 24) as u8;
            }
            assert_eq!(crc32(&buf), slow(&buf), "len={len}");
        }
    }
}
