#!/bin/sh
# ==============================================================================
# TaiXu (LinuxAIRuntime) - JADX-CLI Reverse Engineering Suite Setup
# 加固版：多镜像重试下载、解包产物完整性校验（bin + lib）、Java 运行时预检。
# ==============================================================================
set -e

# 发行 tag 带前缀 v（v1.5.0），zip 资源名不带 v（jadx-1.5.0.zip）。
# 不能把 tag 原样拼进文件名：资源名必须是 jadx-<版本>.zip，版本号不含 tag 前缀。
JADX_RELEASE_TAG="v1.5.0"
JADX_VERSION="${JADX_RELEASE_TAG#v}"
JADX_ASSET="jadx-${JADX_VERSION}.zip"
JADX_URLS="
https://mirror.ghproxy.com/https://github.com/skylot/jadx/releases/download/${JADX_RELEASE_TAG}/${JADX_ASSET}
https://gh-proxy.com/https://github.com/skylot/jadx/releases/download/${JADX_RELEASE_TAG}/${JADX_ASSET}
https://github.com/skylot/jadx/releases/download/${JADX_RELEASE_TAG}/${JADX_ASSET}
"

# 无网络回归入口：打印下载循环实际使用的 URL 后退出，不建目录、不下载。
if [ "${1:-}" = "--print-urls" ]; then
    for url in $JADX_URLS; do
        printf '%s\n' "$url"
    done
    exit 0
fi

echo "==> [TaiXu] 正在初始化 JADX-CLI 逆向审计工具包..."

mkdir -p /opt/jadx /usr/local/bin /usr/bin /tmp 2>/dev/null || true

# Use the APK-bundled JDK-jar unzip adapter when the rootfs has no native
# unzip/BusyBox. This keeps reverse-engineering setup independent of dpkg.
if ! command -v unzip >/dev/null 2>&1 && [ -x "${TAIXU_TOOL_DIR:-/opt/taixu/tools}/unzip" ]; then
    ln -sf "${TAIXU_TOOL_DIR:-/opt/taixu/tools}/unzip" /usr/local/bin/unzip 2>/dev/null || true
    export PATH="/usr/local/bin:/usr/bin:$PATH"
fi

# Java 运行时预检（jadx 是 Java 程序，无 JVM 时给出明确指引而非静默失败）
JAVA_OK=0
if command -v java >/dev/null 2>&1 || [ -x /usr/lib/jvm/java-17-openjdk-arm64/bin/java ] || [ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    JAVA_OK=1
fi
if [ "$JAVA_OK" -ne 1 ]; then
    echo "==> [TaiXu] ⚠️ 未检测到 Java 运行时，JADX 需要 JVM 才能运行。"
    echo "==> [TaiXu] 💡 请确保已装配「Android & 移动全栈开发套件 → Android 核心基础环境」(OpenJDK 17)。"
fi

# 下载 + 解压（含产物校验，失败自动重试一轮）
download_and_extract() {
    rm -f /tmp/jadx.zip
    for url in $JADX_URLS; do
        echo "==> [TaiXu] 正在拉取 JADX-CLI ${JADX_VERSION} ($url)..."
        if curl -fsSL -m 300 "$url" -o /tmp/jadx.zip 2>/dev/null && [ -s /tmp/jadx.zip ]; then
            echo "==> [TaiXu] 下载完成 ($(wc -c < /tmp/jadx.zip) 字节)，正在解压到 /opt/jadx/..."
            rm -rf /opt/jadx/bin /opt/jadx/lib
            if (unzip -qo /tmp/jadx.zip -d /opt/jadx/ 2>/dev/null || \
                python3 -c 'import zipfile; zipfile.ZipFile("/tmp/jadx.zip").extractall("/opt/jadx/")' 2>/dev/null || \
                busybox unzip /tmp/jadx.zip -d /opt/jadx/ 2>/dev/null || true); then
                # 完整性校验：必须同时存在启动脚本与 lib 下的核心 jar
                if [ -f /opt/jadx/bin/jadx ] && ls /opt/jadx/lib/jadx-*.jar >/dev/null 2>&1; then
                    rm -f /tmp/jadx.zip
                    return 0
                fi
                echo "==> [TaiXu] ⚠️ 解压产物不完整 (缺少 bin/jadx 或 lib/jadx-*.jar)，尝试下一个镜像..."
            fi
            rm -f /tmp/jadx.zip
        fi
    done
    return 1
}

if [ ! -x /opt/jadx/bin/jadx ] || ! ls /opt/jadx/lib/jadx-*.jar >/dev/null 2>&1; then
    if ! download_and_extract; then
        echo "==> [TaiXu] ❌ JADX 下载失败：所有镜像均不可用，请检查网络后重新装配（可稍后在终端执行 /bin/sh /opt/taixu/scripts/setup_jadx.sh 重试）"
        exit 1
    fi
fi

# 建立全局软链接
if [ -f /opt/jadx/bin/jadx ]; then
    chmod +x /opt/jadx/bin/jadx 2>/dev/null || true
    ln -sf /opt/jadx/bin/jadx /usr/local/bin/jadx 2>/dev/null || true
    ln -sf /opt/jadx/bin/jadx /usr/bin/jadx 2>/dev/null || true
    echo "==> [TaiXu] JADX-CLI 软链接配置就绪 ($(ls /opt/jadx/lib/jadx-*.jar 2>/dev/null | head -1))"
fi

echo "==> [TaiXu] ✅ JADX 逆向分析工具包配置完成！"
