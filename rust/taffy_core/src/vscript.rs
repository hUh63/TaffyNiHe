//! 虚拟屏脚本的决策内核（对应 Kotlin `VirtualDisplayScript` 的纯函数部分）。
//!
//! - `interpolate`：`{{name}}` 占位符替换（未定义的原样保留）；
//! - `pick_hit`：日志尾部取最后一条包含关键字的行（忽略大小写）；
//! - `next_round`：周期脚本一轮结束后的走向（DONE/FAIL/NEXT/NEXT_AFTER_FAIL）。

/// 占位符替换。`keys` / `values` 一一对应（顺序与 Kotlin `LinkedHashMap` 插入顺序一致）。
pub fn interpolate(raw: &str, keys: &[&str], values: &[&str]) -> String {
    if !raw.contains("{{") {
        return raw.to_string();
    }
    let mut out = raw.to_string();
    for (k, v) in keys.iter().zip(values.iter()) {
        if k.is_empty() {
            continue;
        }
        let needle = format!("{{{{{}}}}}", k);
        if out.contains(&needle) {
            out = out.replace(&needle, v);
        }
    }
    out
}

/// 从尾部往前找第一条包含 `keyword`（忽略大小写）的行，返回其下标。
pub fn pick_hit(lines: &[String], keyword: &str) -> Option<usize> {
    let k = keyword.trim();
    if k.is_empty() {
        return None;
    }
    let kl = k.to_lowercase();
    for (i, l) in lines.iter().enumerate().rev() {
        if l.to_lowercase().contains(&kl) {
            return Some(i);
        }
    }
    None
}

/// 0 = DONE, 1 = FAIL, 2 = NEXT, 3 = NEXT_AFTER_FAIL（与 Kotlin enum 顺序一致）。
pub fn next_round(round_ok: bool, round: i32, max_rounds: i32, keep_going: bool) -> i32 {
    let last = round >= max_rounds;
    if round_ok && last {
        0
    } else if round_ok {
        2
    } else if last || !keep_going {
        1
    } else {
        3
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn interpolate_basic() {
        let out = interpolate("shot {{name}}-{{n}}.png", &["name", "n"], &["cap", "3"]);
        assert_eq!(out, "shot cap-3.png");
        // 未定义占位符保留
        assert_eq!(interpolate("{{missing}}", &["name"], &["x"]), "{{missing}}");
        // 无占位符快速返回
        assert_eq!(interpolate("plain", &["name"], &["x"]), "plain");
        // 空 key 不参与
        assert_eq!(interpolate("{{}}", &[""], &["x"]), "{{}}");
    }

    #[test]
    fn pick_hit_takes_last_match_case_insensitive() {
        let lines: Vec<String> = vec![
            "I/ActivityManager: Start proc".into(),
            "E/Foo: Error happened".into(),
            "I/Bar: error happened again".into(),
            "I/Baz: ok".into(),
        ];
        assert_eq!(pick_hit(&lines, "ERROR HAPPENED"), Some(2));
        assert_eq!(pick_hit(&lines, "  "), None);
        assert_eq!(pick_hit(&lines, "not-there"), None);
        assert_eq!(pick_hit(&[], "x"), None);
    }

    #[test]
    fn next_round_matrix() {
        // 成功 + 最后一轮 → DONE
        assert_eq!(next_round(true, 3, 3, false), 0);
        // 成功 + 还有下一轮 → NEXT
        assert_eq!(next_round(true, 1, 3, false), 2);
        // 失败 + 最后一轮 → FAIL
        assert_eq!(next_round(false, 3, 3, true), 1);
        // 失败 + 不续跑 → FAIL
        assert_eq!(next_round(false, 1, 3, false), 1);
        // 失败 + keepGoing + 还有下一轮 → NEXT_AFTER_FAIL
        assert_eq!(next_round(false, 1, 3, true), 3);
        // maxRounds = Int.MAX_VALUE（不限轮）
        assert_eq!(next_round(true, 1, i32::MAX, false), 2);
    }
}
