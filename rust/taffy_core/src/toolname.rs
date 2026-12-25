//! 工具名纠错（对应 Kotlin `ToolNameSuggestion`）。
//!
//! `norm` 归一化 → 编辑距离（Levenshtein）→ 前缀/包含关系加分 → 取前 N。
//! 语义逐条对齐 Kotlin 实现（含 `budget` 阈值与排序键 `(distance, name)`）。

/// 归一化：trim + 小写 + 去 `taffy_` 前缀 + 非字母数字变下划线 + 去首尾下划线。
pub fn normalize(raw: &str) -> String {
    let lower = raw.trim().to_lowercase();
    let stripped = lower.strip_prefix("taffy_").unwrap_or(lower.as_str());
    let mut out = String::with_capacity(stripped.len());
    for c in stripped.chars() {
        if c.is_alphanumeric() || c == '_' {
            out.push(c);
        } else {
            out.push('_');
        }
    }
    out.trim_matches('_').to_string()
}

/// 编辑距离（两行滚动数组；输入都很短）。
pub fn distance(a: &str, b: &str) -> usize {
    if a == b {
        return 0;
    }
    if a.is_empty() {
        return b.chars().count();
    }
    if b.is_empty() {
        return a.chars().count();
    }
    let av: Vec<char> = a.chars().collect();
    let bv: Vec<char> = b.chars().collect();
    let bl = bv.len();
    let mut prev: Vec<usize> = (0..=bl).collect();
    let mut cur = vec![0usize; bl + 1];
    for i in 1..=av.len() {
        cur[0] = i;
        let ca = av[i - 1];
        for j in 1..=bl {
            let cost = if ca == bv[j - 1] { 0 } else { 1 };
            let del = prev[j] + 1;
            let ins = cur[j - 1] + 1;
            let sub = prev[j - 1] + cost;
            cur[j] = del.min(ins).min(sub);
        }
        std::mem::swap(&mut prev, &mut cur);
    }
    prev[bl]
}

fn budget(len: usize) -> usize {
    if len <= 4 {
        1
    } else if len <= 8 {
        2
    } else {
        3
    }
}

/// 返回最多 `limit` 个候选（按距离升序、同距离按名字字典序）。
pub fn suggest(query: &str, known: &[String], limit: usize) -> Vec<String> {
    let n = normalize(query);
    if n.is_empty() || limit == 0 {
        return Vec::new();
    }
    let b = budget(n.chars().count());
    let mut scored: Vec<(usize, &String)> = Vec::new();
    for k in known {
        let kn = normalize(k);
        if kn.is_empty() {
            continue;
        }
        let d = distance(&n, &kn);
        let close = d <= b || kn.starts_with(&n) || kn.contains(&n) || n.contains(&kn);
        if close {
            scored.push((d, k));
        }
    }
    scored.sort_by(|a, b| a.0.cmp(&b.0).then_with(|| a.1.cmp(b.1)));
    scored.into_iter().take(limit).map(|(_, k)| k.clone()).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalize_rules() {
        assert_eq!(normalize("  Taffy_So-Open "), "so_open");
        assert_eq!(normalize("taffy_TAFFY_x"), "taffy_x");
        assert_eq!(normalize("___"), "");
        assert_eq!(normalize(""), "");
    }

    #[test]
    fn distance_basics() {
        assert_eq!(distance("", ""), 0);
        assert_eq!(distance("abc", ""), 3);
        assert_eq!(distance("", "abc"), 3);
        assert_eq!(distance("kitten", "sitting"), 3);
        assert_eq!(distance("taffy", "taffy"), 0);
    }

    #[test]
    fn suggest_prefers_close_names() {
        let known: Vec<String> = vec![
            "taffy_so_open".into(),
            "taffy_so_close".into(),
            "taffy_file".into(),
            "taffy_vdisplay".into(),
            "taffy_unrelated_long_name".into(),
        ];
        let s = suggest("so-open", &known, 3);
        assert_eq!(s, vec!["taffy_so_open"]);
        // 未知名字也有建议（前缀/包含）
        let s2 = suggest("vdisp", &known, 3);
        assert_eq!(s2, vec!["taffy_vdisplay"]);
        // 完全不相关 → 空
        assert!(suggest("zzzzzzzzzzzz", &known, 3).is_empty());
        // 空查询 → 空
        assert!(suggest("   ", &known, 3).is_empty());
    }

    #[test]
    fn suggest_respects_limit() {
        let known: Vec<String> = vec!["a1".into(), "a2".into(), "a3".into(), "a4".into()];
        let s = suggest("a1", &known, 2);
        assert!(s.len() <= 2);
    }
}
