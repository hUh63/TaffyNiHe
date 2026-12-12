# 第三方组件

## assets/vdisplay/vd.jar

- 来源：https://github.com/MerlinShieh/vdisplay-android 的 `skills/virtual-display/assets/vd.jar`
- 许可：MIT（Copyright (c) 2026 Merlin）
- 用途：以 shell 身份（uid 2000，经 Shizuku UserService 或 root）通过 `app_process`
  创建一个 `VIRTUAL_DISPLAY_FLAG_PUBLIC` 隐藏显示器（尺寸/DPI 按主屏真实 metrics
  自适配），并把被改投到主屏的任务拉回该显示器。
- 是否修改：**未修改**，原样打包。塔菲逆核只在其外部提供控制面
  （`assets/vdisplay/taffy-vd.sh`，本仓库原创）与 App 侧封装、MCP 工具、UI。

MIT 许可要求保留版权与许可声明，本文件即为该声明。

## 为什么不直接调用 App 进程内 API

`VirtualDisplay` 只有 owner（进程 uid）能承载其他应用的 Activity，且需要
`VIRTUAL_DISPLAY_FLAG_PUBLIC`。普通应用进程没有该特权，必须由 shell/root 身份
的独立进程建屏 —— 这就是上面这个 jar 存在的全部意义。
