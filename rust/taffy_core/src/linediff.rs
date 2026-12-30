//! 编辑器「Git 风格」行级差异标记（对应 Kotlin `EditorDiffMarks.diff`）。
//!
//! 语义与 Kotlin 版逐条一致：
//!  - 按 `\n` 切行（尾随空行也算一行，与 Kotlin `split('\n')` 相同）；
//!  - 行数超过 `max_lines` 直接放弃（返回 `None`，Kotlin 侧不画标记）；
//!  - 前缀裁剪 → 后缀裁剪 → 中段配对：
//!      中段两边都有 → 前 `min(old, new)` 行标「修改」，新文本多出的行标「新增」，
//!      旧文本多出的行把标记记在中段最后一行（已是「修改」则保持「修改」，否则「删除」）；
//!      旧中段为空（纯新增）→ 新中段每行标「新增」；
//!      新中段为空（纯删除）→ 在 `max(head, 1)` 行标「删除」；
//!  - 返回值：按行号升序的扁平 `[行号(1-based), 标记]` 对，标记 0=新增 1=修改 2=删除。
//!
//! 为什么值得下沉：编辑器每 400 ms 调一次（`EditorDiffMarks.marksFor`），旧 Kotlin 每次
//! 都 `split('\n')` 出两份上万元素的 `String` 数组再逐行比较 —— 6000 行（约 250 KB）
//! 就是上万次对象分配 + 逐字符比较，GC 抖动直接打在输入延迟上。Rust 侧零分配切行
//! （切片视图），只产出命中行。

pub const MARK_ADDED: i32 = 0;
pub const MARK_MODIFIED: i32 = 1;
pub const MARK_DELETED: i32 = 2;

/// 行数超限返回 `None`；否则返回扁平 `[行号, 标记, ...]`（行号升序）。
pub fn diff(old: &str, new: &str, max_lines: usize) -> Option<Vec<i32>> {
    let old_lines: Vec<&str> = old.split('\n').collect();
    let new_lines: Vec<&str> = new.split('\n').collect();
    if old_lines.len() > max_lines || new_lines.len() > max_lines {
        return None;
    }
    let n_old = old_lines.len();
    let n_new = new_lines.len();

    // ① 前缀裁剪
    let mut head = 0usize;
    while head < n_old && head < n_new && old_lines[head] == new_lines[head] {
        head += 1;
    }
    // ② 后缀裁剪（不超过已裁掉前缀后剩余的行数）
    let mut tail = 0usize;
    while tail < n_old - head
        && tail < n_new - head
        && old_lines[n_old - 1 - tail] == new_lines[n_new - 1 - tail]
    {
        tail += 1;
    }

    let old_mid = n_old - tail - head; // 中段行数（subList(head, size - tail)）
    let new_mid = n_new - tail - head;

    // 与 Kotlin HashMap 语义等价：同 key 后写覆盖先写；BTreeMap 输出天然按行号升序。
    let mut out: std::collections::BTreeMap<i32, i32> = std::collections::BTreeMap::new();

    if old_mid == 0 {
        // 纯新增
        for i in 0..new_mid {
            out.insert((head + i + 1) as i32, MARK_ADDED);
        }
    } else if new_mid == 0 {
        // 纯删除：标在改动插入点的前一行（若无前一行则标第一行）
        out.insert(head.max(1) as i32, MARK_DELETED);
    } else {
        let pairs = old_mid.min(new_mid);
        for i in 0..pairs {
            out.insert((head + i + 1) as i32, MARK_MODIFIED);
        }
        for i in pairs..new_mid {
            out.insert((head + i + 1) as i32, MARK_ADDED);
        }
        if old_mid > pairs {
            let at = (head + pairs).max(1) as i32;
            let keep = if out.get(&at) == Some(&MARK_MODIFIED) {
                MARK_MODIFIED
            } else {
                MARK_DELETED
            };
            out.insert(at, keep);
        }
    }

    let mut flat: Vec<i32> = Vec::with_capacity(out.len() * 2);
    for (line, mark) in out {
        flat.push(line);
        flat.push(mark);
    }
    Some(flat)
}

#[cfg(test)]
mod tests {
    use super::*;

    const MAX: usize = 6000;

    fn d(old: &str, new: &str) -> Vec<i32> {
        diff(old, new, MAX).expect("within limits")
    }

    #[test]
    fn identical_is_empty() {
        assert!(d("a\nb\nc", "a\nb\nc").is_empty());
        assert!(d("", "").is_empty());
    }

    #[test]
    fn pure_addition_middle() {
        // a / x(新) / b / c
        assert_eq!(d("a\nb\nc", "a\nx\nb\nc"), vec![2, MARK_ADDED]);
    }

    #[test]
    fn pure_deletion_marks_preceding_line() {
        assert_eq!(d("a\nb\nc", "a\nc"), vec![1, MARK_DELETED]);
    }

    #[test]
    fn deletion_at_first_line_clamps_to_one() {
        assert_eq!(d("x\na\nb", "a\nb"), vec![1, MARK_DELETED]);
    }

    #[test]
    fn modification_pairs_mark_modified() {
        // 尾随换行产生的空行参与后缀裁剪，与 Kotlin split('\n') 一致
        assert_eq!(d("a\nb\nc\n", "a\nB\nc\n"), vec![2, MARK_MODIFIED]);
    }

    #[test]
    fn more_new_lines_than_old_marks_added() {
        // old mid = 1 行，new mid = 3 行 → 修改 + 新增 + 新增
        assert_eq!(
            d("a\nb\nz", "a\nB\nC\nD\nz"),
            vec![2, MARK_MODIFIED, 3, MARK_ADDED, 4, MARK_ADDED]
        );
    }

    #[test]
    fn more_old_lines_than_new_keeps_modified() {
        // old mid = 3，new mid = 1 → 只有「修改」（多余旧行记在中段最后一行，仍是修改）
        assert_eq!(d("a\nb\nc\nd\nz", "a\nB\nz"), vec![2, MARK_MODIFIED]);
    }

    #[test]
    fn trailing_newline_append_counts_as_added_line() {
        // "a\nb" 与 "a\nb\n"：后者多出一个空行
        assert_eq!(d("a\nb", "a\nb\n"), vec![3, MARK_ADDED]);
    }

    #[test]
    fn empty_old_pairs_first_line_as_modified() {
        // old = [""]（1 行），new = ["a","b"]：中段配对 → 第 1 行修改 + 第 2 行新增
        assert_eq!(d("", "a\nb"), vec![1, MARK_MODIFIED, 2, MARK_ADDED]);
    }

    #[test]
    fn line_limit_returns_none() {
        let big: String = (0..MAX + 1).map(|i| format!("l{}\n", i)).collect();
        assert!(diff("a", &big, MAX).is_none());
        // 正好 MAX 行仍可处理
        let ok: Vec<String> = (0..MAX).map(|i| format!("l{}", i)).collect();
        let ok_text = ok.join("\n");
        assert!(diff("x", &ok_text, MAX).is_some());
    }

    #[test]
    fn insertion_at_head_and_tail() {
        // 头部插入：前缀为 0，new mid 多 1 行 → 第一行新增
        assert_eq!(d("b\nc", "a\nb\nc"), vec![1, MARK_ADDED]);
        // 尾部插入
        assert_eq!(d("a\nb", "a\nb\nc"), vec![3, MARK_ADDED]);
    }

    #[test]
    fn unicode_lines_compare_by_content() {
        assert_eq!(d("函数一\n函数二", "函数一\n改过了"), vec![2, MARK_MODIFIED]);
    }
}
