pluginManagement {
    // 太墟移植：convention 插件（taixu.android.library / taixu.jvm.library …）
    includeBuild("build-logic")
    repositories {
        // 插件解析维持「官方优先」：把 aliyun gradle-plugin 镜像提到最前会让 KSP 这类
        // 只在 gradlePluginPortal / google 上有的插件标记被镜像的 404 干扰，
        // 2026-12-06 实测报 Plugin [id: 'com.google.devtools.ksp'] was not found。
        // 需要镜像兜底的依赖解析在 dependencyResolutionManagement 里单独调整。
        google()
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/public")
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/central")
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // 太墟移植：本地仓库托管第三方预编译 AAR（termux terminal-emulator / terminal-view）
        maven { url = uri(rootDir.resolve("repo")) }
        // jitpack 必须排在 aliyun 之前：APKEditor / smali 这类 com.github.* 依赖只有 jitpack 有，
        // 而 aliyun 镜像偶发 5xx 时 Gradle 会把该仓库 disabled 并整体失败（2026-11-16 实测过一次）。
        maven("https://jitpack.io")
        // 镜像优先、官方兜底（原因同上：runner 直连 maven central 会整次失败，不会自动回落）。
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/public")
        maven("https://maven.aliyun.com/repository/central")
        google()
        mavenCentral()
    }
}

rootProject.name = "SoReverseNativeMcp"
include(":app")

// 终端模块化（对标 Xed-Editor 的 terminal-emulator / terminal-view 两个独立 module）：
//  - :terminal-emulator 终端内核（会话进程管理 + ANSI 过滤），无 Compose 依赖
//  - :terminal-view     终端 Compose 视图（TerminalScreen），依赖前者
include(":terminal-emulator")
include(":terminal-view")

// ===== 太墟（wkbin/taixu）模块树移植：全量模块树（core / runtime / tools / plugin / harness / feature） =====
include(":core:model")
include(":core:common")
include(":core:database")
include(":core:datastore")
include(":core:network")
include(":core:security")
include(":core:browser")
include(":runtime")
include(":runtime:browser")
include(":tools")
include(":plugin:api")
include(":plugin:runtime")
include(":plugin:packages")
include(":plugin:cli")
include(":plugin:ui")
include(":project-template")
include(":termux-terminal-emulator")
include(":feature:theme")
include(":feature:components")
include(":harness")
include(":harness:core")
include(":showerclient")
include(":feature:home")
include(":feature:chat")
include(":feature:terminal")
include(":feature:workspace")
include(":feature:workflow")
include(":feature:settings")
include(":feature:developer")
include(":feature:custom_iteration")
include(":feature:onboarding")
include(":feature:navigation")
include(":feature:git")
include(":feature:bot")
include(":feature:a2uipoc")
include(":feature:browser")
include(":taixu")
