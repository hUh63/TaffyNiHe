//! Minimal zero-dependency JNI bindings.
//!
//! 只声明本 crate 用到的那几个 `JNINativeInterface` 表项（索引取自 `jni.h` 的
//! `offsetof(struct JNINativeInterface_, ...) / sizeof(void*)`，已用 gcc 实测核对）。
//! 不引 `jni` / `jni-sys` crate：Rust 核心库因此**零 crates.io 依赖**，
//! CI 交叉编译不需要拉任何三方 crate（历史上 crates.io 抖动曾多次卡住 CI）。

#![allow(dead_code)]

use std::ffi::{c_char, c_void, CStr, CString};

pub type JBoolean = u8;

/// `JNIEnv*` 的内存布局：首字段就是函数表指针（C++ 的 `struct JNIEnv_`）。
#[repr(C)]
pub struct JniEnvRaw {
    pub functions: *const *const c_void,
}

const IDX_EXCEPTION_CLEAR: usize = 17;
const IDX_NEW_STRING_UTF: usize = 167;
const IDX_GET_STRING_UTF_CHARS: usize = 169;
const IDX_RELEASE_STRING_UTF_CHARS: usize = 170;
const IDX_GET_ARRAY_LENGTH: usize = 171;
const IDX_NEW_BYTE_ARRAY: usize = 176;
const IDX_NEW_INT_ARRAY: usize = 179;
const IDX_NEW_DOUBLE_ARRAY: usize = 182;
const IDX_GET_BYTE_ARRAY_REGION: usize = 200;
const IDX_SET_BYTE_ARRAY_REGION: usize = 208;
const IDX_SET_INT_ARRAY_REGION: usize = 211;
const IDX_SET_DOUBLE_ARRAY_REGION: usize = 214;
const IDX_GET_PRIMITIVE_ARRAY_CRITICAL: usize = 222;
const IDX_RELEASE_PRIMITIVE_ARRAY_CRITICAL: usize = 223;
const IDX_EXCEPTION_CHECK: usize = 228;

#[inline]
unsafe fn fptr(env: *mut JniEnvRaw, idx: usize) -> *const c_void {
    let table = (*env).functions;
    *table.add(idx)
}

#[inline]
unsafe fn from_ptr<F: Copy>(p: *const c_void) -> F {
    // 函数指针与 *const c_void 同宽（均为 usize）。
    std::mem::transmute_copy(&p)
}

// ---------------------------------------------------------------------------
// 引用/异常
// ---------------------------------------------------------------------------

pub unsafe fn exception_check(env: *mut JniEnvRaw) -> bool {
    if env.is_null() {
        return false;
    }
    let f: unsafe extern "system" fn(*mut JniEnvRaw) -> JBoolean =
        from_ptr(fptr(env, IDX_EXCEPTION_CHECK));
    f(env) != 0
}

pub unsafe fn exception_clear(env: *mut JniEnvRaw) {
    if env.is_null() {
        return;
    }
    let f: unsafe extern "system" fn(*mut JniEnvRaw) =
        from_ptr(fptr(env, IDX_EXCEPTION_CLEAR));
    f(env);
}

// ---------------------------------------------------------------------------
// 数组
// ---------------------------------------------------------------------------

pub unsafe fn array_length(env: *mut JniEnvRaw, arr: *mut c_void) -> i32 {
    if env.is_null() || arr.is_null() {
        return 0;
    }
    let f: unsafe extern "system" fn(*mut JniEnvRaw, *mut c_void) -> i32 =
        from_ptr(fptr(env, IDX_GET_ARRAY_LENGTH));
    f(env, arr)
}

/// 拷贝一段 byte[] 到 Rust 堆（小数组用；大数组优先 `pin_byte_array`）。
pub unsafe fn read_byte_array_range(
    env: *mut JniEnvRaw,
    arr: *mut c_void,
    offset: usize,
    len: usize,
) -> Option<Vec<u8>> {
    if env.is_null() || arr.is_null() {
        return None;
    }
    let total = array_length(env, arr);
    if total < 0 {
        return None;
    }
    let total = total as usize;
    if offset.checked_add(len)? > total {
        return None;
    }
    let mut buf = vec![0u8; len];
    if len == 0 {
        return Some(buf);
    }
    let f: unsafe extern "system" fn(*mut JniEnvRaw, *mut c_void, i32, i32, *mut i8) =
        from_ptr(fptr(env, IDX_GET_BYTE_ARRAY_REGION));
    f(
        env,
        arr,
        offset as i32,
        len as i32,
        buf.as_mut_ptr() as *mut i8,
    );
    if exception_check(env) {
        exception_clear(env);
        return None;
    }
    Some(buf)
}

/// `GetPrimitiveArrayCritical`：pin 住 byte[] 零拷贝读取（调用方必须很快释放）。
pub unsafe fn pin_byte_array(
    env: *mut JniEnvRaw,
    arr: *mut c_void,
) -> Option<(*const u8, i32)> {
    if env.is_null() || arr.is_null() {
        return None;
    }
    let len = array_length(env, arr);
    if len <= 0 {
        return None;
    }
    let f: unsafe extern "system" fn(*mut JniEnvRaw, *mut c_void, *mut JBoolean) -> *mut c_void =
        from_ptr(fptr(env, IDX_GET_PRIMITIVE_ARRAY_CRITICAL));
    let p = f(env, arr, std::ptr::null_mut());
    if p.is_null() || exception_check(env) {
        if exception_check(env) {
            exception_clear(env);
        }
        return None;
    }
    Some((p as *const u8, len))
}

pub unsafe fn unpin_byte_array(env: *mut JniEnvRaw, arr: *mut c_void, ptr: *const u8) {
    if env.is_null() || arr.is_null() || ptr.is_null() {
        return;
    }
    let f: unsafe extern "system" fn(*mut JniEnvRaw, *mut c_void, *mut c_void, i32) =
        from_ptr(fptr(env, IDX_RELEASE_PRIMITIVE_ARRAY_CRITICAL));
    f(env, arr, ptr as *mut c_void, 0);
}

pub unsafe fn new_byte_array(env: *mut JniEnvRaw, data: &[u8]) -> *mut c_void {
    if env.is_null() {
        return std::ptr::null_mut();
    }
    let f: unsafe extern "system" fn(*mut JniEnvRaw, i32) -> *mut c_void =
        from_ptr(fptr(env, IDX_NEW_BYTE_ARRAY));
    let arr = f(env, data.len() as i32);
    if arr.is_null() || exception_check(env) {
        exception_clear(env);
        return std::ptr::null_mut();
    }
    if !data.is_empty() {
        let set: unsafe extern "system" fn(*mut JniEnvRaw, *mut c_void, i32, i32, *const i8) =
            from_ptr(fptr(env, IDX_SET_BYTE_ARRAY_REGION));
        set(
            env,
            arr,
            0,
            data.len() as i32,
            data.as_ptr() as *const i8,
        );
        if exception_check(env) {
            exception_clear(env);
            return std::ptr::null_mut();
        }
    }
    arr
}

pub unsafe fn new_int_array(env: *mut JniEnvRaw, data: &[i32]) -> *mut c_void {
    if env.is_null() {
        return std::ptr::null_mut();
    }
    let f: unsafe extern "system" fn(*mut JniEnvRaw, i32) -> *mut c_void =
        from_ptr(fptr(env, IDX_NEW_INT_ARRAY));
    let arr = f(env, data.len() as i32);
    if arr.is_null() || exception_check(env) {
        exception_clear(env);
        return std::ptr::null_mut();
    }
    if !data.is_empty() {
        let set: unsafe extern "system" fn(*mut JniEnvRaw, *mut c_void, i32, i32, *const i32) =
            from_ptr(fptr(env, IDX_SET_INT_ARRAY_REGION));
        set(env, arr, 0, data.len() as i32, data.as_ptr());
        if exception_check(env) {
            exception_clear(env);
            return std::ptr::null_mut();
        }
    }
    arr
}

pub unsafe fn new_double_array(env: *mut JniEnvRaw, data: &[f64]) -> *mut c_void {
    if env.is_null() {
        return std::ptr::null_mut();
    }
    let f: unsafe extern "system" fn(*mut JniEnvRaw, i32) -> *mut c_void =
        from_ptr(fptr(env, IDX_NEW_DOUBLE_ARRAY));
    let arr = f(env, data.len() as i32);
    if arr.is_null() || exception_check(env) {
        exception_clear(env);
        return std::ptr::null_mut();
    }
    if !data.is_empty() {
        let set: unsafe extern "system" fn(*mut JniEnvRaw, *mut c_void, i32, i32, *const f64) =
            from_ptr(fptr(env, IDX_SET_DOUBLE_ARRAY_REGION));
        set(env, arr, 0, data.len() as i32, data.as_ptr());
        if exception_check(env) {
            exception_clear(env);
            return std::ptr::null_mut();
        }
    }
    arr
}

// ---------------------------------------------------------------------------
// 字符串（modified UTF-8）
// ---------------------------------------------------------------------------

/// 读 Java 字符串。非 BMP 字符在 modified UTF-8 里是 CESU-8，
/// `String::from_utf8_lossy` 会替换成 U+FFFD —— 所以 Kotlin 侧遇到代理对会直接走 fallback。
pub unsafe fn get_string(env: *mut JniEnvRaw, jstr: *mut c_void) -> Option<String> {
    if env.is_null() || jstr.is_null() {
        return None;
    }
    let get: unsafe extern "system" fn(*mut JniEnvRaw, *mut c_void, *mut JBoolean) -> *mut c_char =
        from_ptr(fptr(env, IDX_GET_STRING_UTF_CHARS));
    let p = get(env, jstr, std::ptr::null_mut());
    if p.is_null() || exception_check(env) {
        exception_clear(env);
        return None;
    }
    let s = CStr::from_ptr(p).to_string_lossy().into_owned();
    let rel: unsafe extern "system" fn(*mut JniEnvRaw, *mut c_void, *const c_char) =
        from_ptr(fptr(env, IDX_RELEASE_STRING_UTF_CHARS));
    rel(env, jstr, p);
    Some(s)
}

pub unsafe fn new_string(env: *mut JniEnvRaw, s: &str) -> *mut c_void {
    if env.is_null() {
        return std::ptr::null_mut();
    }
    // NewStringUTF 不接受内嵌 NUL；出现时退化为去掉 NUL（Kotlin 侧本来就只会在无 NUL 时走 Rust）。
    let clean = if s.as_bytes().contains(&0) {
        s.replace('\0', "")
    } else {
        s.to_string()
    };
    let cs = match CString::new(clean) {
        Ok(c) => c,
        Err(_) => return std::ptr::null_mut(),
    };
    let f: unsafe extern "system" fn(*mut JniEnvRaw, *const c_char) -> *mut c_void =
        from_ptr(fptr(env, IDX_NEW_STRING_UTF));
    let r = f(env, cs.as_ptr());
    if exception_check(env) {
        exception_clear(env);
        return std::ptr::null_mut();
    }
    r
}
