#!/usr/bin/env bash
# 构建 Rust 核心库 libtaffy_core.so 并放进 app/src/main/jniLibs/<abi>/。
#
# 用法:
#   bash rust/build-android.sh [arm64-v8a|armeabi-v7a|x86|x86_64|all] [--test]
#
# 设计要点:
#  - crate 零外部依赖 ⇒ 不需要访问 crates.io（历史上依赖解析抖动多次卡 CI）；
#  - 只需要 rustup + NDK clang 做 linker；
#  - 链接参数带 -Wl,-z,max-page-size=16384（Android 15 16 KiB 页，tools/check-elf-align.py 硬门禁）；
#  - --test 会先跑 `cargo test --release`（宿主机纯逻辑单测）作为质量门。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

ABI="${1:-arm64-v8a}"
shift || true
DO_TEST=0
for a in "$@"; do
  [ "$a" = "--test" ] && DO_TEST=1
done

if ! command -v cargo >/dev/null 2>&1; then
  echo "cargo 未安装，rustup 安装 minimal 稳定工具链..."
  curl -sSf https://sh.rustup.rs | sh -s -- -y --profile minimal --default-toolchain stable
  export PATH="$HOME/.cargo/bin:$PATH"
fi
echo "rustc: $(rustc --version)"

if [ "$DO_TEST" = "1" ]; then
  echo "== cargo test --release（宿主机纯逻辑门禁）"
  cargo test --manifest-path rust/Cargo.toml --release --locked
  # 收益基线：把各算法的实测吞吐打进 CI 日志，便于每轮对比是否退化（失败不影响构建）
  echo "== cargo run --release --example bench（收益基线）"
  cargo run --manifest-path rust/Cargo.toml --release --locked --example bench || true
fi

find_ndk() {
  for d in "${ANDROID_NDK_HOME:-}" "${ANDROID_NDK_ROOT:-}" \
           ${ANDROID_HOME:-/usr/local/lib/android/sdk}/ndk/* \
           ${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}/ndk/*; do
    if [ -n "$d" ] && [ -d "$d/toolchains/llvm/prebuilt" ]; then
      echo "$d"
      return 0
    fi
  done
  return 1
}
NDK_DIR="$(find_ndk || true)"
if [ -z "$NDK_DIR" ]; then
  SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
  SDKMGR="$(ls "$SDK"/cmdline-tools/*/bin/sdkmanager 2>/dev/null | head -1 || true)"
  if [ -z "$SDKMGR" ]; then
    echo "::error::找不到 NDK，也没有 sdkmanager（ANDROID_HOME=$SDK）"
    exit 1
  fi
  echo "安装 NDK 30.0.16248370..."
  "$SDKMGR" --install "ndk;30.0.16248370" >/dev/null 2>&1 || true
  NDK_DIR="$(find_ndk || true)"
  [ -n "$NDK_DIR" ] || { echo "::error::NDK 安装失败"; exit 1; }
fi
echo "NDK: $NDK_DIR"

HOST_TAG="linux-x86_64"
[ -d "$NDK_DIR/toolchains/llvm/prebuilt/$HOST_TAG" ] || \
  HOST_TAG="$(ls "$NDK_DIR/toolchains/llvm/prebuilt" | head -1)"
TOOLCHAIN="$NDK_DIR/toolchains/llvm/prebuilt/$HOST_TAG/bin"
API=29   # 与 app 的 minSdk 对齐

triple_of() {
  case "$1" in
    arm64-v8a)   echo "aarch64-linux-android" ;;
    armeabi-v7a) echo "armv7-linux-androideabi" ;;
    x86)         echo "i686-linux-android" ;;
    x86_64)      echo "x86_64-linux-android" ;;
    *) echo "未知 ABI: $1" >&2; return 1 ;;
  esac
}
clang_of() {
  case "$1" in
    arm64-v8a)   echo "aarch64-linux-android${API}-clang" ;;
    armeabi-v7a) echo "armv7a-linux-androideabi${API}-clang" ;;
    x86)         echo "i686-linux-android${API}-clang" ;;
    x86_64)      echo "x86_64-linux-android${API}-clang" ;;
  esac
}

build_one() {
  local abi="$1" triple linker envname out
  triple="$(triple_of "$abi")"
  linker="$TOOLCHAIN/$(clang_of "$abi")"
  if [ ! -x "$linker" ]; then
    echo "::error::缺少 linker $linker"
    exit 1
  fi
  rustup target add "$triple" >/dev/null 2>&1 || true
  envname="CARGO_TARGET_$(echo "$triple" | tr 'a-z' 'A-Z' | tr '-' '_')_LINKER"
  echo "== 构建 $abi ($triple)"
  env "$envname=$linker" \
      RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384" \
      cargo build --manifest-path rust/Cargo.toml --release --locked --target "$triple"
  out="rust/target/$triple/release/libtaffy_core.so"
  [ -s "$out" ] || { echo "::error::未产出 $out"; exit 1; }
  mkdir -p "app/src/main/jniLibs/$abi"
  cp "$out" "app/src/main/jniLibs/$abi/libtaffy_core.so"
  ls -lh "app/src/main/jniLibs/$abi/libtaffy_core.so"
}

if [ "$ABI" = "all" ]; then
  for a in arm64-v8a armeabi-v7a x86 x86_64; do
    build_one "$a"
  done
else
  build_one "$ABI"
fi
echo "Rust 核心库完成。"
