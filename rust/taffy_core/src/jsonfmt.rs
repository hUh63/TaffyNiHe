//! JSON 校验 + 美化（对应 Kotlin `EditorTextOps` 里的私有 `JsonPretty`）。
//!
//! 语义与 Kotlin 实现逐条对齐：
//!  - 递归下降解析，嵌套深度上限 [`MAX_DEPTH`]（与 Kotlin 的 `MAX_DEPTH = 128` 一致），
//!    超深 / 非法 JSON 返回 `None`（对应 Kotlin `null`）；
//!  - 输出为 2 空格缩进：`{"a":1}` → `{"a": 1}` 换成多行形式，`{}` / `[]` 保持单行；
//!  - 字符串原样复制（不做转义解码/重编码），`\\"` 之类的转义按 `\` + 下一字符跳过；
//!  - 数字只认 ASCII（严格 JSON）；Kotlin 的 `Char.isDigit()` 会把阿拉伯数字等 Unicode
//!    数字也当成数字放过 —— 这种畸形输入 Rust 路径按「不是合法 JSON」返回 `None`。
//!
//! 为什么下沉：格式化 1 MiB 压缩 JSON 时 Kotlin 版每层 `"  ".repeat(depth)` 与
//! 逐字符 `StringBuilder.append` 都要走边界检查与 UTF-16 计量；Rust 版按字节切片
//! 整体拷贝，只在结构符号处 push。调用方见 `EditorTextOps.formatJson`。

/// 与 Kotlin `JsonPretty.MAX_DEPTH` 保持一致。
pub const MAX_DEPTH: usize = 128;

struct Parser<'a> {
    s: &'a str,
    b: &'a [u8],
    i: usize,
    out: String,
}

/// 校验并美化。非法 JSON 返回 `None`。
pub fn pretty(input: &str) -> Option<String> {
    let mut p = Parser {
        s: input,
        b: input.as_bytes(),
        i: 0,
        out: String::with_capacity(input.len() + input.len() / 4 + 16),
    };
    p.skip_ws();
    if !p.value(0) {
        return None;
    }
    p.skip_ws();
    if p.i != p.b.len() {
        return None;
    }
    Some(p.out)
}

impl<'a> Parser<'a> {
    /// 跳过空白（与 Kotlin `Char.isWhitespace()` 对齐：ASCII 空白 + Unicode `White_Space`）。
    fn skip_ws(&mut self) {
        while self.i < self.b.len() {
            let c = self.b[self.i];
            if c == b' ' || c == b'\n' || c == b'\r' || c == b'\t' {
                self.i += 1;
                continue;
            }
            if c < 0x80 {
                return;
            }
            match self.s[self.i..].chars().next() {
                Some(ch) if ch.is_whitespace() => self.i += ch.len_utf8(),
                _ => return,
            }
        }
    }

    fn indent(&mut self, depth: usize) {
        for _ in 0..depth {
            self.out.push_str("  ");
        }
    }

    fn value(&mut self, depth: usize) -> bool {
        if depth > MAX_DEPTH {
            return false;
        }
        if self.i >= self.b.len() {
            return false;
        }
        match self.b[self.i] {
            b'{' => self.obj(depth),
            b'[' => self.arr(depth),
            b'"' => self.str_(),
            b't' => self.lit("true"),
            b'f' => self.lit("false"),
            b'n' => self.lit("null"),
            _ => self.num(),
        }
    }

    fn obj(&mut self, depth: usize) -> bool {
        self.out.push('{');
        self.i += 1;
        self.skip_ws();
        if self.i < self.b.len() && self.b[self.i] == b'}' {
            self.out.push('}');
            self.i += 1;
            return true;
        }
        loop {
            self.skip_ws();
            if self.i >= self.b.len() || self.b[self.i] != b'"' {
                return false;
            }
            self.out.push('\n');
            self.indent(depth + 1);
            if !self.str_() {
                return false;
            }
            self.skip_ws();
            if self.i >= self.b.len() || self.b[self.i] != b':' {
                return false;
            }
            self.i += 1;
            self.out.push_str(": ");
            self.skip_ws();
            if !self.value(depth + 1) {
                return false;
            }
            self.skip_ws();
            if self.i >= self.b.len() {
                return false;
            }
            match self.b[self.i] {
                b',' => {
                    self.out.push(',');
                    self.i += 1;
                }
                b'}' => {
                    self.out.push('\n');
                    self.indent(depth);
                    self.out.push('}');
                    self.i += 1;
                    return true;
                }
                _ => return false,
            }
        }
    }

    fn arr(&mut self, depth: usize) -> bool {
        self.out.push('[');
        self.i += 1;
        self.skip_ws();
        if self.i < self.b.len() && self.b[self.i] == b']' {
            self.out.push(']');
            self.i += 1;
            return true;
        }
        loop {
            self.out.push('\n');
            self.indent(depth + 1);
            self.skip_ws();
            if !self.value(depth + 1) {
                return false;
            }
            self.skip_ws();
            if self.i >= self.b.len() {
                return false;
            }
            match self.b[self.i] {
                b',' => {
                    self.out.push(',');
                    self.i += 1;
                }
                b']' => {
                    self.out.push('\n');
                    self.indent(depth);
                    self.out.push(']');
                    self.i += 1;
                    return true;
                }
                _ => return false,
            }
        }
    }

    fn str_(&mut self) -> bool {
        if self.i >= self.b.len() || self.b[self.i] != b'"' {
            return false;
        }
        let start = self.i;
        self.i += 1;
        while self.i < self.b.len() {
            match self.b[self.i] {
                b'\\' => self.i += 2,
                b'"' => {
                    self.i += 1;
                    // start 与 self.i 都在 ASCII 边界（`"` 不可能出现在多字节序列中间）
                    self.out.push_str(&self.s[start..self.i]);
                    return true;
                }
                _ => self.i += 1,
            }
        }
        false
    }

    fn lit(&mut self, name: &str) -> bool {
        if self.s[self.i..].starts_with(name) {
            self.out.push_str(name);
            self.i += name.len();
            return true;
        }
        false
    }

    fn num(&mut self) -> bool {
        let start = self.i;
        if self.i < self.b.len() && self.b[self.i] == b'-' {
            self.i += 1;
        }
        let mut digits = 0;
        while self.i < self.b.len() && self.b[self.i].is_ascii_digit() {
            self.i += 1;
            digits += 1;
        }
        if digits == 0 {
            self.i = start;
            return false;
        }
        if self.i < self.b.len() && self.b[self.i] == b'.' {
            self.i += 1;
            let mut frac = 0;
            while self.i < self.b.len() && self.b[self.i].is_ascii_digit() {
                self.i += 1;
                frac += 1;
            }
            if frac == 0 {
                self.i = start;
                return false;
            }
        }
        if self.i < self.b.len() && (self.b[self.i] == b'e' || self.b[self.i] == b'E') {
            self.i += 1;
            if self.i < self.b.len() && (self.b[self.i] == b'+' || self.b[self.i] == b'-') {
                self.i += 1;
            }
            let mut exp = 0;
            while self.i < self.b.len() && self.b[self.i].is_ascii_digit() {
                self.i += 1;
                exp += 1;
            }
            if exp == 0 {
                self.i = start;
                return false;
            }
        }
        // start .. self.i 全是 ASCII 数字/符号 → 边界安全
        self.out.push_str(&self.s[start..self.i]);
        true
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn basic_objects_and_arrays() {
        assert_eq!(pretty("{\"a\":1}").unwrap(), "{\n  \"a\": 1\n}");
        assert_eq!(pretty("[1]").unwrap(), "[\n  1\n]");
        assert_eq!(pretty("{}").unwrap(), "{}");
        assert_eq!(pretty("[]").unwrap(), "[]");
        assert_eq!(
            pretty("{\"a\":{\"b\":[1,2]}}").unwrap(),
            "{\n  \"a\": {\n    \"b\": [\n      1,\n      2\n    ]\n  }\n}"
        );
    }

    #[test]
    fn whitespace_and_scalars() {
        assert_eq!(pretty("  \n {\t\"k\"\r:  true } ").unwrap(), "{\n  \"k\": true\n}");
        assert_eq!(pretty("-1.5e+10").unwrap(), "-1.5e+10");
        assert_eq!(pretty("\"x\"").unwrap(), "\"x\"");
        assert_eq!(pretty("null").unwrap(), "null");
        assert_eq!(pretty("false").unwrap(), "false");
        assert_eq!(pretty("0").unwrap(), "0");
    }

    #[test]
    fn escapes_and_unicode_strings_are_copied_verbatim() {
        let s = "{\"k\":\"a\\\"b\\\\c\\n\",\"中文\":\"值\"}";
        let out = pretty(s).unwrap();
        assert!(out.contains("\"k\": \"a\\\"b\\\\c\\n\""), "out={}", out);
        assert!(out.contains("\"中文\": \"值\""), "out={}", out);
        // 非 JSON 空白字符（Unicode 空格）也能跳过
        assert_eq!(pretty("{\u{00a0}\"a\":1}").unwrap(), "{\n  \"a\": 1\n}");
    }

    #[test]
    fn invalid_inputs_return_none() {
        for s in [
            "", "   ", "{", "}", "[1,]", "{\"a\":}", "{\"a\" 1}", "{a:1}", "tru", "nul",
            "1.", "1e", "1e+", "-", "--1", "01x", "[1] 2", "\"unterminated", "{\"a\":1,}",
            "{\"a\":1}extra", "\"a\\", "NaN",
        ] {
            assert!(pretty(s).is_none(), "should reject: {:?}", s);
        }
    }

    #[test]
    fn depth_limit_matches_kotlin() {
        let ok = format!("{}1{}", "[".repeat(MAX_DEPTH), "]".repeat(MAX_DEPTH));
        assert!(pretty(&ok).is_some());
        let too_deep = format!("{}1{}", "[".repeat(MAX_DEPTH + 1), "]".repeat(MAX_DEPTH + 1));
        assert!(pretty(&too_deep).is_none());
    }

    #[test]
    fn escaped_backslash_before_quote_terminates_correctly() {
        // "a\\" 是 反斜杠转义的反斜杠 + 结束引号，不是转义引号
        let out = pretty("[\"a\\\\\",\"b\"]").unwrap();
        assert_eq!(out, "[\n  \"a\\\\\",\n  \"b\"\n]");
    }

    #[test]
    fn non_ascii_digits_are_rejected_like_strict_json() {
        assert!(pretty("٣").is_none());
    }
}
