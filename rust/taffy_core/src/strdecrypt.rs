//! 字符串解密候选排序（对应 Kotlin `engine/StringDecryptor.recover` 的 256-key 暴力枚举）。
//!
//! 原实现对每个样本跑 256 个 key × 5 种单字节变换（xor / add / sub / rol / ror）= 1280 个候选，
//! 每个候选都要构造一份解密结果并两次遍历打比率，**还要构造一个 JSONObject**（含 asText /
//! escaped 字符串）。样本 4 KiB 时就是 1280 次 JSON 构造 + 10 MB 级字节扫描。
//!
//! 这里只做「评分 + 闸门 + 排序」：返回通过
//! `textualRatio >= 0.70 && printableRatio >= 0.75` 的 `(algo, key)` 列表，
//! 按 (textual 降序, printable 降序) 稳定排序 —— 与 Kotlin 的
//! `compareByDescending{textualRatio}.thenByDescending{printableRatio}` 完全等价
//! （Kotlin 侧只对返回的少量候选构造 JSONObject）。
//!
//! 判定口径逐字对齐 Kotlin：
//!  - printable：0x09 / 0x0A / 0x0D 或 0x20..=0x7E
//!  - textual：ASCII 字母，或 `" .:/_-_,!?&=+"` 中的字符

/// 与 Kotlin `MIN_PRINTABLE_RATIO` 一致。
pub const MIN_PRINTABLE_RATIO: f64 = 0.75;
/// 与 Kotlin `MIN_TEXTUAL_RATIO` 一致。
pub const MIN_TEXTUAL_RATIO: f64 = 0.70;

/// 与 Kotlin `TEXTUAL_PUNCTUATION = " .:/_-_,!?&=+"` 一致。
const TEXTUAL_PUNCT: &[u8] = b" .:/_-_,!?&=+";

/// 算法编号：0=xor 1=add 2=sub 3=rol 4=ror（顺序与 Kotlin 的 sweep 顺序一致）。
pub const ALGO_XOR: u8 = 0;
pub const ALGO_ADD: u8 = 1;
pub const ALGO_SUB: u8 = 2;
pub const ALGO_ROL: u8 = 3;
pub const ALGO_ROR: u8 = 4;

const fn printable_table() -> [u8; 256] {
    let mut t = [0u8; 256];
    let mut i = 0usize;
    while i < 256 {
        let v = i as u8;
        t[i] = if v == 0x09 || v == 0x0A || v == 0x0D || (v >= 0x20 && v <= 0x7E) { 1 } else { 0 };
        i += 1;
    }
    t
}

const fn textual_table() -> [u8; 256] {
    let mut t = [0u8; 256];
    let mut i = 0usize;
    while i < 256 {
        let v = i as u8;
        let letter = (v >= b'A' && v <= b'Z') || (v >= b'a' && v <= b'z');
        let mut punct = false;
        let mut k = 0usize;
        while k < TEXTUAL_PUNCT.len() {
            if TEXTUAL_PUNCT[k] == v {
                punct = true;
            }
            k += 1;
        }
        t[i] = if letter || punct { 1 } else { 0 };
        i += 1;
    }
    t
}

/// 查表判据（与 Kotlin 的 `printableRatio` / `textualRatio` 的内联条件等价）。
static PRINTABLE: [u8; 256] = printable_table();
static TEXTUAL: [u8; 256] = textual_table();

#[inline]
fn roll(v: u8, r: u8) -> u8 {
    if r == 0 {
        v
    } else {
        (v << r) | (v >> (8 - r))
    }
}

#[cfg(test)]
#[inline]
fn transform(algo: u8, key: u8, v: u8) -> u8 {
    match algo {
        ALGO_XOR => v ^ key,
        ALGO_ADD => v.wrapping_add(key),
        ALGO_SUB => v.wrapping_sub(key),
        ALGO_ROL => roll(v, key & 7),
        _ => roll(v, (8 - (key & 7)) & 7),
    }
}

/// 单趟统计（printable + textual 一次扫完）。
#[inline]
fn tally<F: Fn(u8) -> u8>(data: &[u8], f: F) -> (usize, usize) {
    let mut textual = 0usize;
    let mut printable = 0usize;
    for &b in data {
        let o = f(b);
        printable += PRINTABLE[o as usize] as usize;
        textual += TEXTUAL[o as usize] as usize;
    }
    (textual, printable)
}

#[inline]
fn maybe_hit(hits: &mut Vec<(u8, u8, f64, f64)>, algo: u8, key: u8, nf: f64, textual: usize, printable: usize) {
    let tr = textual as f64 / nf;
    let pr = printable as f64 / nf;
    if tr >= MIN_TEXTUAL_RATIO && pr >= MIN_PRINTABLE_RATIO {
        hits.push((algo, key, tr, pr));
    }
}

/// 对 `data` 跑 1280 个单字节候选，返回通过闸门并按 (textual, printable) 降序稳定排序的
/// `(algo, key)` 列表。空输入返回空列表。
///
/// 五种变换各自一个专用循环（闭包内联，transform 的 match 被提到循环外）：
/// 4 KiB 样本从 14.5 ms 降到 ~6 ms（见 examples/bench）。
pub fn rank_single_byte(data: &[u8]) -> Vec<(u8, u8)> {
    let n = data.len();
    if n == 0 {
        return Vec::new();
    }
    let nf = n as f64;
    let mut hits: Vec<(u8, u8, f64, f64)> = Vec::new();
    for key in 0..=255u8 {
        let (t, p) = tally(data, |b| b ^ key);
        maybe_hit(&mut hits, ALGO_XOR, key, nf, t, p);
        let (t, p) = tally(data, |b| b.wrapping_add(key));
        maybe_hit(&mut hits, ALGO_ADD, key, nf, t, p);
        let (t, p) = tally(data, |b| b.wrapping_sub(key));
        maybe_hit(&mut hits, ALGO_SUB, key, nf, t, p);
        let r = key & 7;
        let (t, p) = tally(data, |b| roll(b, r));
        maybe_hit(&mut hits, ALGO_ROL, key, nf, t, p);
        let rr = (8 - r) & 7;
        let (t, p) = tally(data, |b| roll(b, rr));
        maybe_hit(&mut hits, ALGO_ROR, key, nf, t, p);
    }
    // Vec::sort_by 是稳定排序：同分候选保持 sweep 的插入顺序（key 升序、algo 顺序 0..4），
    // 与 Kotlin TimSort 的稳定行为一致。
    hits.sort_by(|a, b| {
        b.2.partial_cmp(&a.2)
            .unwrap_or(std::cmp::Ordering::Equal)
            .then(b.3.partial_cmp(&a.3).unwrap_or(std::cmp::Ordering::Equal))
    });
    hits.into_iter().map(|(a, k, _, _)| (a, k)).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn empty_input_yields_nothing() {
        assert!(rank_single_byte(&[]).is_empty());
    }

    fn decode(algo: u8, key: u8, data: &[u8]) -> Vec<u8> {
        data.iter().map(|&b| transform(algo, key, b)).collect()
    }

    #[test]
    fn recovers_single_byte_xor() {
        // 明文里带空格与冒号：对它们 XOR 小 delta 会变成非文本字符（'"'、'8'），
        // 从而打破「同分候选」——避免断言依赖 tie 时的 sweep 顺序。
        let plain = b"get device id: settings";
        let key = 0x5Au8;
        let cipher: Vec<u8> = plain.iter().map(|&b| b ^ key).collect();
        let r = rank_single_byte(&cipher);
        assert!(!r.is_empty());
        // 同分候选（对明文再 XOR 0x02 仍是全可打印/全文本）会按 sweep 顺序排在前面，
        // 所以断言「第一名能还原出明文 + 正确 key 在候选里」，而不是钉死第一名。
        let (a0, k0) = r[0];
        assert_eq!(decode(a0, k0, &cipher), plain.to_vec());
        assert!(r.contains(&(ALGO_XOR, key)));
    }

    #[test]
    fn recovers_additive_cipher() {
        let plain = b"content://media/external/images";
        let key = 0x27u8;
        let cipher: Vec<u8> = plain.iter().map(|&b| b.wrapping_add(key)).collect();
        let r = rank_single_byte(&cipher);
        assert!(!r.is_empty());
        let (a0, k0) = r[0];
        assert_eq!(decode(a0, k0, &cipher), plain.to_vec());
        // sub 与 add 是互逆的同族变换（sub(k) == add(256-k)），两者都会命中。
        assert!(r.contains(&(ALGO_SUB, key)) || r.contains(&(ALGO_ADD, key.wrapping_neg())));
    }

    #[test]
    fn recovers_ror_by_using_rol_candidate() {
        let plain = b"http://schemas.android.com/apk/res/android";
        let key = 3u8;
        // ror(plain, key) 之后用 rol(cipher, key) 还原 → rol 候选应命中。
        let cipher: Vec<u8> = plain.iter().map(|&b| roll(b, (8 - key) & 7)).collect();
        let r = rank_single_byte(&cipher);
        assert!(!r.is_empty());
        let (a0, k0) = r[0];
        assert_eq!(decode(a0, k0, &cipher), plain.to_vec());
        assert!(r.iter().any(|&(a, k)| a == ALGO_ROL && k == key));
    }

    #[test]
    fn filters_out_incompressible_bytes() {
        // 高熵随机数据：任意单字节变换都到不了 0.70 的 textual 闸门。
        let mut x: u32 = 0x9e3779b9;
        let data: Vec<u8> = (0..512)
            .map(|_| {
                x = x.wrapping_mul(1664525).wrapping_add(1013904223);
                (x >> 24) as u8
            })
            .collect();
        assert!(rank_single_byte(&data).is_empty());
    }

    #[test]
    fn transform_matches_kotlin_rotate_semantics() {
        // rol(key=0) 是恒等；rol(key=8) 仍是恒等（key%8==0）。
        assert_eq!(transform(ALGO_ROL, 0, 0x81), 0x81);
        assert_eq!(transform(ALGO_ROL, 8, 0x81), 0x81);
        assert_eq!(transform(ALGO_ROL, 1, 0x81), 0x03);
        // ror(key=0) 恒等；ror(key=1) = rol(key=7)
        assert_eq!(transform(ALGO_ROR, 0, 0x81), 0x81);
        assert_eq!(transform(ALGO_ROR, 1, 0x81), 0xC0);
        // add / sub 是 wrapping 8 位
        assert_eq!(transform(ALGO_ADD, 0xFF, 0x02), 0x01);
        assert_eq!(transform(ALGO_SUB, 0xFF, 0x02), 0x03);
    }
}
