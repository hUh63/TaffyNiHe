# 虚拟屏（隐藏 display）：在后台跑 App

塔菲逆核整合了 [MerlinShieh/vdisplay-android](https://github.com/MerlinShieh/vdisplay-android)
的「非 root 虚拟屏后台执行」方案，并补上了 App 内控制台与 MCP 工具。

## 它是什么

一块**隐藏的显示器**（`VIRTUAL_DISPLAY_FLAG_PUBLIC`），尺寸与 DPI 按主屏真实
metrics 自适配。把任意应用 `am start --display <id>` 投上去之后：

- 应用在跑、在联网、在弹通知，但**不占用户正在用的主屏**；
- 通过 `input -d <id>` 可以往它注入点击/滑动/按键/文本；
- 通过 `screencap -d <id>` 可以截它的画面；
- 需要用户接手时，把**同一个任务**整块搬到主屏（`park` 后台停放 / `takeover` 置前）。

> 虚拟屏不是分身、不是沙箱：屏上的 App 就是用户自己的那个 App（同一份数据、同一个账号）。

## 总开关：可以单独启用或关闭（v1.8.43）

设置 → 虚拟屏 页首的状态卡里有 **「启用虚拟屏功能」** 开关（`SettingsStore.virtualDisplayEnabled`，默认开启）。

关闭后：

- 本页只保留开关与关闭提示，轮询 / 自动截图 / 操作按钮全部停用；
- MCP 客户端 `tools/list` 里不再出现 `taffy_vdisplay`（`ToolAdvertise.effectiveDisabled`，
  **不写进** `disabledTools`，重新打开即恢复；工具检索与设置页的「客户端可见 N」同口径）；
- 直接调用 `taffy_vdisplay` 返回 `VDISPLAY_DISABLED`，但查询类与清理类动作
  （`status`/`diag`/`info`/`log`/`templates`/`jobs`/`jobget`/`jobstatus`/`joblog`/`jobstop`/`jobrm`/
  `watchlist`/`watchrm`/`watchtoggle`/`stop`）仍放行，`status` 在关闭态直接返回 `enabled=false/running=false`；
- 后台日志监听线程不再读 logcat（线程保留，打开开关后自动继续）；
- 关闭时会把在跑的脚本与虚拟屏本身停掉，且不做任何特权 shell 调用（`status`/`snapshot` 不会触发部署）。

## 帧流归属与排查（v1.8.46）

- **帧流按 owner 归属**：页面与悬浮小窗共用同一个帧流单例，`start(owner=…)` / `stop(owner)` / `isOwner(owner)`；
  一方暂停/退出只停自己的流，不会把另一方正在用的流掐掉（以前会互相误停）。
- **主线程负载**：「全黑提示」采样（`ScreenLuma.looksBlack`，1024 次 `getPixel`）由每帧计算改为最多 800ms 一次。
- **MCP**：`taffy_vdisplay action=stream` 查询帧流状态（running / fps / mode=mirror|png / error / lastFrameAt）。

## 高帧率实时帧流（v1.8.45）

旧实时是「一帧一个特权 shell 往返 + base64 分块回传」，帧率卡在 1~2fps。v1.8.45 换成**设备侧推流**：

- App 在 127.0.0.1 开临时 ServerSocket；用特权通道后台拉起 `com.soreverse.mcp.core.VdStreamMain`
  （`CLASSPATH=<apk> app_process ...`，shell/root uid）。
- 助手抓帧两条路，自动降级：
  1. **mirror**（优先）：反射 `SurfaceControl.createDisplay` + `setDisplayLayerStack` 把虚拟屏的 layer stack
     镜像到进程内 `ImageReader(RGBA_8888)`，屏幕一更新就能取到帧（理论跟刷新率一致）；
  2. **png**（兜底）：按帧 `screencap -d <id> -p <tmp.png>`（约 4~8fps，仍比旧方式快数倍）。
- 帧在助手侧按 `maxWidth` 下采样并压 JPEG，按 `[4字节长度][JPEG]` 连续写 socket；App 侧解码后主线程回调。
- 页面「实时显示」与悬浮小窗都优先用帧流（帧率显示 `实时 N fps · 镜像/兜底/轮询`），起不来时自动回落旧轮询。
- 实测峰值受设备 GPU/编码影响：镜像路线在小窗尺寸（480~540px 宽、JPEG 75）下可达 30~60fps。

## 自定义视图大小（v1.8.45）

自定义视图除了双指缩放/平移外，新增**宽/高独立调节**：`宽− / 满宽或 Ndp / 宽+`、`高− / Ndp / 高+`、`复位`，
宽 0 = 铺满可用宽度，高度最小 160dp、最大 1600dp（`vd_prefs/view_w`、`view_h` 持久化）。悬浮小窗本身就是
任意宽高可拖拽调节。

## 实时显示 / 自适应视图 / 悬浮小窗（v1.8.44）

- **实时显示**：画面卡片新增「实时显示」开关（与 3s 自动刷新互斥）。采用单飞循环（一帧完成再取下一帧），
  静止画面设备侧只回 md5 相同（不整帧回传、也不硬刷特权 shell），画面变化时立刻下载刷新；
  行内显示实时帧率。整帧传输分块从 160KB 提到 384KB（binder 限额内），往返次数降到 1/3；
  实时帧固定覆盖写 `<shotDir>/live.png`，不产生一堆临时截图。
- **自适应视图 / 自定义**：视图模式 适应（默认，等比完整、留黑边）/ 填满（等比裁切）/ 拉伸（非等比）/
  自定义（双指缩放 50%~600% + 双指拖动平移，另有 −/+/复位 按钮）。映射公式抽成纯函数 `VdView`
  （`core/VirtualDisplayView.kt`，含单测）——页面与悬浮小窗共用，任何适配模式下点按/滑动落点都准确。
- **悬浮小窗**（类似系统小窗模式）：`VirtualDisplayFloatService`（前台服务 + TYPE_APPLICATION_OVERLAY）。
  小窗可拖标题栏移动、拖右下角 ◢ 调节大小、▁ 收起成标题条、⏸ 暂停实时刷新、✕ 关闭；
  画面实时刷新、按画面比例自动定高（手动调过尺寸后不再自动改）；在小窗画面上点按/拖动直接注入 tap/swipe。
  MCP：`taffy_vdisplay action=float floatOn=true|false`。需要「显示在其他应用上层」权限；
  虚拟屏总开关关闭时自动停掉小窗。

## 为什么必须走 root / Shizuku

`DisplayManager.createVirtualDisplay` 只允许屏的 owner（进程 uid）承载其他应用的
Activity，普通应用 uid 没有这个权力，也没有 `PUBLIC` 需要的特权。因此宿主必须在
**shell(uid 2000) 或 root** 身份下运行 —— 塔菲逆核通过既有的
`PermissionManager`（Shizuku UserService 优先，其次 su）启动 `app_process` 跑
`assets/vdisplay/vd.jar`。

## 组成

| 层 | 文件 | 职责 |
|---|---|---|
| 宿主 | `assets/vdisplay/vd.jar`（第三方，MIT，未修改） | 建屏、把被改投到主屏的任务拉回、供 `screencap` 使用 |
| 控制面 | `assets/vdisplay/taffy-vd.sh`（本仓库原创） | 启停、投放、输入注入、截图、停放/接管；输出统一 `KEY=VALUE` |
| 封装 | `core/VirtualDisplay.kt` | 部署（sha 指纹）、命令调用、键值解析、截图分块回传、本地落盘 |
| 工具 | `mcp/VirtualDisplayTool.kt` | `taffy_vdisplay` 单网关（36+ 个 action） |
| 自动化 | `core/VirtualDisplayJob.kt` + `core/VirtualDisplayTemplates.kt` | 脚本持久化、后台串行执行、增量日志、内置模板 |
| 脚本语言 | `core/VirtualDisplayScript.kt` | 变量替换、`repeat` 展开、`assert` 断言（纯函数，可单测） |
| 报告 | `core/VirtualDisplayReport.kt` | 每次运行落一份 Markdown（步骤表 + 截图清单） |
| 画面判据 | `core/ScreenLuma.kt` | 亮度/方差/颜色比较（界面黑屏提示与脚本断言共用） |
| 界面层级 | `core/UiTree.kt` | 无障碍节点解析（`uilist` / `waittext` / `taptext nth`，纯函数可单测） |
| 界面 | `VirtualDisplayPage.kt` + `VirtualDisplayAutomation.kt` | 设置 → 逆向分析 → 虚拟屏：状态、启停、选应用、**截图当遥控器**、录制/脚本/后台日志 |

`/data/local/tmp` 不是 App 能直接读的目录，所以截图用 `screencap` 落到
`/data/local/tmp/.vs/`，再由 shell 以 base64 **分块**回传（每块 160KB 原始字节，
base64 后约 213KB，远小于 binder 事务上限），取走后立即删除 —— 全程不经过
`/sdcard`，不会污染相册。

## 用法

设置 → 逆向分析 → 虚拟屏：

1. 点「启动虚拟屏」（首次会自动部署约 15KB 的宿主到 `/data/local/tmp`）；
2. 输入包名或点列表选一个应用 →「启动到此屏」；
3. 点「截图」，然后在画面上**点一下 = tap、拖一下 = swipe**；返回/Home/文本输入在工具条；
4. 用完「停放」（搬回主屏但不抢前台）→「停止」。

MCP 客户端调 `taffy_vdisplay`：

```json
{"action":"start"}
{"action":"open","pkg":"com.tencent.mm"}          // 一步：启屏 + 投放 + 等首帧 + 截图
{"action":"launch","pkg":"com.tencent.mm"}        // 单独投放
{"action":"shot"}                                 // 返回本地文件路径
{"action":"shot","force":true,"inline":true}      // 跳过去重 + 同时返回 base64（≤512KB）
{"action":"tap","x":360,"y":732}
{"action":"longpress","x":360,"y":732}
{"action":"doubletap","x":360,"y":732}
{"action":"swipe","x1":360,"y1":1200,"x2":360,"y2":400,"durationMs":300}
{"action":"text","text":"hello"}
{"action":"key","keyCode":4}
{"action":"wait","timeoutSec":15}                 // 设备侧等画面变化后才返回
{"action":"tasks"}                                // 虚拟屏上的任务列表
{"action":"parktask","taskId":3105}
{"action":"record","mode":"start","timeoutSec":30}
{"action":"record","mode":"stop"}                 // 返回取回的 mp4 路径
{"action":"park"}
{"action":"takeover"}
{"action":"status"}
```

### 省流量/省往返的两个关键点

1. **截图 md5 去重**：`shot` 默认比较「上一帧的 md5」，画面完全相同就只回
   `{"unchanged":true}`，不产生整帧回传。自动刷新时绝大多数帧是静止的 —— 一帧
   1~1.5MB，去重后静止画面几乎零传输。需要强制取图时传 `force:true`。
2. **设备侧等变化**：`wait` 在设备上轮询（400ms 一次）直到画面变化，只回传变化后
   的那一帧。AI 端「点一下 → 等加载 → 看结果」从 `shot / sleep / shot` 多次往返
   变成一次调用。上限 30s，超时返回 `changed:false`（说明操作没生效或页面是静态的）。

`pkg` 作为可选尾参时，输入注入会**自动跟随**该应用当前所在的显示器（用户把
App 接到主屏后，后续操作自动打在主屏上，不需要重新配置）。

## 绕开限制（能绕的绕，绕不了的说清楚）

| 限制 | 处理 |
|---|---|
| 锁屏 / 息屏时虚拟屏被 Keyguard 盖住 | **可绕**：`screenon`（= `svc power stayon true` + 临时拉长息屏时间，原值记录在设备侧，off/stop 自动恢复）+ `wake`（唤醒并尝试 `wm dismiss-keyguard`，仅无密码时生效）。页面上的「保持亮屏」开关就是它，默认关。 |
| 视频 / 游戏 / DRM 黑屏 | **不可绕**（secure content 只走 secure display）。App 侧做**自动识别**：截图按 32×32 网格采样算亮度均值与方差，几乎全黑时直接提示「建议改前台操作」，避免用户以为是自己点错了。 |
| `input text` 只支持 ASCII | **可绕**：检测当前输入法，若是 ADBKeyboard 则改用 `ADB_INPUT_B64` 广播（UTF-8 base64）；否则返回 `NON_ASCII_INPUT_UNSUPPORTED` 并给出可执行的两条替代路径（ADBKeyboard / 应用深链）。 |
| 每一步都要一次往返 | **可绕**：`snapshot`（状态 + 任务一次取回）、`flow`（一次调用串行执行 ≤20 步），配合上游的 `wait` 与 md5 去重，「点 → 等 → 看」压到 1~2 次往返。 |
| 一份数据、同一账号（不是隔离环境） | **不可绕**，这条不打算绕：涉及支付/发送/删除的动作必须先确认。 |

## 后台自动化：不需要看得见

虚拟屏真正的价值不是「看着它跑」，而是**让 App 在后台被脚本驱动**。这一层由
`core/VirtualDisplayJob` 实现，工具面是 `taffy_vdisplay` 的 `job*` 系列：

| action | 作用 |
|---|---|
| `jobsave` | 保存脚本（`steps` 数组，1~200 步；`jobId` 给了就是覆盖；`vars` 是脚本变量） |
| `jobs` / `jobget` / `jobrm` | 列出 / 取详情 / 删除 |
| `jobrun` | **后台执行**，默认立即返回 `runId`（页面关掉、App 退后台都继续跑）；`waitSec` 可同步等；`template` 可直接跑内置模板 |
| `jobstatus` | 进度（index/total、状态、耗时） |
| `joblog` | **增量**日志（`sinceSeq`，UI 700ms 拉一次，不重复传） |
| `jobstop` | 步骤之间停止（不打断正在执行的那一步，避免留下半截状态） |
| `jobreport` | 取最近一次运行的 Markdown 报告 |

脚本的两种写法：

```json
// A. 直接用虚拟屏 action
[{"action":"start"},
 {"action":"launch","pkg":"com.x"},
 {"action":"until","until":"activity","pkg":"com.x","timeoutSec":20},
 {"action":"until","until":"stable","pkg":"com.x"},
 {"action":"shot","pkg":"com.x","force":true}]

// B. 步骤里调别的工具（这是「深度融合」的关键）
[{"action":"tool","name":"taffy_capture","args":{"action":"sniff_start"}},
 {"action":"launch","pkg":"com.x"},
 {"action":"tool","name":"taffy_logcat_crash","args":{"lines":60}}]
```

步骤级条件等待（把「点 → sleep → 截图 → 再看」压成一次调用）：

| `until` | 判据 | 适用 |
|---|---|---|
| `activity` | `dumpsys activity` 里该包成为前台（或 activity 尾名命中） | 等页面真的起来（最便宜，30~60ms） |
| `stable` | 连续相同帧累计 ≥ `stableMs`（默认 700） | 等「加载完就静止」的页面 |
| `change` | 画面开始变化 | 验证「点下去有没有反应」 |

### 脚本是可编程的

| 能力 | 写法 |
|---|---|
| 变量 | `jobsave(vars={"pkg":"com.x"})`，步骤里 `{{pkg}}`；内置 `{{now}} {{date}} {{lastShot}} {{last}} {{lastOk}}` |
| 赋值 | `{"action":"set","name":"dir","value":"{{lastFile}}"}` |
| 循环 | `{"action":"repeat","count":3,"steps":[...]}`（执行前展开，最多两层、总步数 ≤200） |
| 断言 | `{"action":"assert","type":"file\|size\|text\|pixel\|notBlack\|luma\|ui","path":"...","minBytes":100,"contains":"...","x":10,"y":20,"color":"1E9E5A","tolerance":24,"minLuma":10}` |
| 期望失败 | `{"action":"expect","want":"fail"}`（断言上一步应该失败，用于「点不存在的按钮」这类反例） |

`assert` / `expect` / `set` 由编排层直接处理，**不产生特权调用**：判定失败即整段脚本失败，
并自动补一张失败现场截图。变量替换与循环展开是纯函数（`VirtualDisplayScript`），有单测。

**画面断言**是本版重点 —— 之前只能验证「这一步没报错」，现在能验证「页面真的变了」：

```json
[{"action":"tap","x":540,"y":1800},
 {"action":"until","until":"stable"},
 {"action":"assert","type":"notBlack","path":"{{lastShot}}"},
 {"action":"assert","type":"pixel","path":"{{lastShot}}","x":540,"y":300,"color":"1E9E5A","tolerance":24}]
```

`path` 给文件名（如 `{{lastShot}}`）时按截图目录解析。判据实现统一在 `core/ScreenLuma`
（界面层的「黑屏提示」与脚本断言共用同一套阈值）。

`type=ui` 走设备侧 `uiautomator dump`：**匹配也在设备侧做**，只回 `FOUND=1/0`
（XML 几百 KB，回传再 grep 纯属浪费）。dump 失败会明确报 `UI_DUMP_FAILED`，
不会伪装成「没找到」——这两件事在自动化里必须分开：一个是环境不支持，一个是断言不成立。

### 不写死坐标：`taptext`

```json
[{"action":"until","until":"activity","pkg":"com.x","value":"MainActivity"},
 {"action":"taptext","text":"设置"},
 {"action":"assert","type":"ui","contains":"通用"}]
```

`taptext` 在设备侧 dump 无障碍层级，先精确匹配 `text=` / `content-desc=` / `resource-id=`，
再退化成本地包含，然后**从 bounds 现算中心点**再点。所以换分辨率、换语种、布局下移都不用改脚本。

代价：dump 一次 1~3 秒（比写死坐标慢）。找不到会明确回 `ERROR=not_found`，
dump 不可用回 `dump_failed` —— 这两种情况在自动化里必须分开处理。

虚拟屏页的遥控条上也有「按文字」按钮（手动点 + 自动录进脚本）。

### 重跑与参数覆盖

| 参数 | 作用 |
|---|---|
| `jobrun(retry=1)` | 整段失败后重跑（0~3）。多数失败是冷启动慢，重跑一次比人工盯着有用；日志里会记 `retry 第 N 次`，仍是同一个 runId |
| `jobrun(vars={...})` | 运行期覆盖脚本变量（保存时的 `vars` 作默认值）。同一个脚本跑多个包，不用重存 |

### 运行报告

每次 run 结束写一份 Markdown：`files/vd-jobs/runs/run-<runId>.md`（步骤表 + 耗时 + 截图清单）。
`taffy_vdisplay(action=jobreport, jobId=...)` 取该脚本最近一次报告（读旁边几百字节的
`.meta.json` 定位，不解析完整记录）；UI 脚本行的「文档」按钮直接打开，并可以
**一键送进编辑器**继续批注 —— 脚本在后台跑完时你往往不在页面上，这是它与编辑器/笔记的衔接。

内置模板（`templates`）：`probe`（快检）、`triage`（截图 + 系统日志 + 崩溃日志 + 抓包）、
`cold-start`（停屏 → 起屏 → 启动 → 等前台 → 截图）。模板里的 `{{pkg}}` 由调用方替换。

界面上对应「后台自动化」卡片：**录制我的操作**（手动点几下 → 存成脚本 → 一键重放）、
模板按钮、脚本列表、运行进度与实时日志。录制状态放在进程内对象里，切页不丢。

## 日志触发（事件驱动，v1.8.39）

与周期巡检互补：「有事才跑」。`taffy_vdisplay` 新增 `watchadd / watchlist / watchrm / watchtoggle`：

```json
{"action":"watchadd","jobId":"xxx","keyword":"FATAL EXCEPTION","intervalSec":5,"cooldownSec":30}
```

- 每 `intervalSec` 秒用特权通道取最近 150 行 logcat（`logcat -d -t 150 -v threadtime`，带时间戳才能识别「同一行内容再次出现」）匹配关键字（不区分大小写）；
- 命中**新**行（≠ 上次命中行）、不在冷却期、虚拟屏没脚本在跑 → 自动 `jobrun` 该脚本；
- 新增监听时先把当前最后一条命中行记为基线，不会因尾部历史日志立刻触发；
- 触发状态（次数/时间/上次命中行）存在 `files/vd-jobs/watches.json`；
- App 进程存活期间由 daemon 线程（`taffy-vd-watch`）驱动，`watchlist`/`watchadd` 会确保线程已启动。

虚拟屏页「后台自动化」新增「日志触发」区：列出监听（关键字 → 脚本、间隔、冷却、已触发次数、开关、删除），
「添加」弹窗填关键字 / 间隔 / 冷却并选要跑的脚本。

## 周期运行（v1.8.38）

`jobrun` 支持 `intervalSec`（间隔秒）、`rounds`（总轮数，0 = 不限直到 `jobstop`/`maxSec`）、
`keepGoing`（某轮失败后继续，默认 false 失败即停）：每轮从第一步重新跑，轮间等待按 200ms 切片
轮询 stop，`jobstop` 立刻生效。`jobstatus` 带 `round/rounds/intervalSec/nextRoundAt`。

虚拟屏页「我的脚本」每条脚本多了一个 ⟳ 按钮：弹窗填间隔与轮数即可开始定时巡检
（上限 60 分钟，运行行显示「等待下一轮 · 第 2 轮」，随时可停）。

## 后台脚本进入任务历史（v1.8.37）

后台脚本跑完（或失败/停止）会写进任务列表（`WorkspaceState.recordVirtualDisplayRun`，id=`vd-<jobId>`）：
任务页与首页「最近」出现「虚拟屏 · 脚本名」卡片（kind=`vdisplay`，图标 ▶），
副标题是运行结果摘要（`完成 · 6/6 步 · 4.2s` / `失败 · 停在第 3 步`），
点「打开虚拟屏」回到虚拟屏页。同一脚本重跑只刷新同一条记录，不顶掉当前分析任务。

脚本 `expect` 新增 `want=found` / `want=notfound`：`waittext` / `ui` 超时也是 `ok=true`，
要断言「等到了没有」必须能单独看 `found` 布尔。

## 按文字操作（v1.8.35 / v1.8.36）

- `taptext`：按 text / content-desc / resource-id 点击，坐标由 bounds 现算；`nth` 选第几个，`wait` 先等出现再点。
- `waittext`：等某段文字出现（轮询 dump，超时回 `FOUND=0`；`tap=true` 找到即点）。
- `ui`：带文字 = 断言含该文字；不带文字 = 返回这一屏的节点清单（`text/desc/id/bounds/x/y/label`）。
- 虚拟屏页遥控条「按文字」「元素」两个按钮对应上述能力，手动点击同样会录进脚本。

## 与其它功能的衔接

虚拟屏页里选定应用后，直接有「抓包 / 该 App 日志 / DEX·APK」三个入口 ——
一个 App 的运行时行为（虚拟屏）+ 网络（抓包）+ 日志（logcat）+ 静态（DEX）在同一个上下文里闭环。

多智能体编排新增 **runtime 角色**（工具：`taffy_vdisplay` / `taffy_capture` /
`taffy_logcat_collect` / `taffy_logcat_crash` / `taffy_logcat_capture` /
`taffy_app_info` / `taffy_device_info` / `taffy_file`），
可以直接把「在虚拟屏里跑起来看看」作为编排中的一环 —— 而且可以先用 `jobsave`
把整段操作存成脚本，再让它在后台跑，编排只等结果。

AI 深度分析（`DEEP_TOOL_NAMES`）也加入了 `taffy_vdisplay`：分析结论可以直接在
隐藏屏上跑起来验证，不用切出去手动点。

## 已知限制（不隐瞒）

- **锁屏/息屏**：默认失效（Keyguard 会盖住虚拟屏，截到的只有锁屏时钟）。打开
  `screenon` 后可绕过（保持亮屏 + 唤醒 + 尝试解除无密码锁屏），但设备会一直亮着。
- **部分 App 黑屏**：视频、Unity/UE 游戏、DRM 内容在虚拟屏上渲染不出来。
- **`input text` 只支持 ASCII**：中文需要目标 App 的 intent 直达，或安装 ADBKeyboard。
- **Android 9 及以下不支持 `input -d`**：点击/滑动注入会失败（会返回明确错误）。
- **App 可能自己抢主屏**：宿主会通过任务栈事件把它拉回；日志里能看到回收事件。
- 分辨率/DPI 不写死：换设备、改显示设置都会自动跟随主屏。

## 许可

`vd.jar` 来自上述上游仓库，MIT 许可，原样打包，版权声明见
`app/src/main/assets/vdisplay/NOTICE.md`。

## v1.8.40 虚拟屏实现排查与修复

把「工具层 → 执行器 → 日志触发 → 设备脚本 → 宿主 → 页面」逐个文件过了一遍，修的要点：

- **waittext 失败不再被盖成 ok=true**；`until=activity` 失败统一返回 error 对象。
- **shot inline 缩略图**：PNG > 512KB 时附 ≤540px JPEG（`thumbnailBase64`），模型可以直接看屏。
- **jobreport / jobstatus 重启后可查**：jobreport 从磁盘最新报告兜底；jobstatus 传历史 runId 读 `run-<id>.meta.json`。
- **执行器**：报告「开始」时间补 `startedAt/endedAt`；`expect found` 每步重置 lastFound；joblog 截断后 seq 不再跳日志；
  覆盖保存保留 vars/lastStatus/lastRunAt；job 文件读写加锁 + 原子写（touchJob 与保存不互相覆盖）。
- **日志触发**：prime 失败不算已初始化（不会一上来就误触发历史命中）；读写整段加锁；
  空闲 5s 醒一次、watches.json 未变不解析；**Application 启动就拉起线程**（重启后监听依然生效）；
  老 ROM logcat 无 `-t N` 时回退 `tail -n 150`。
- **taffy-vd.sh**：stop/screenon off 只在真开过「保持亮屏」时恢复（不覆盖用户原有设置）；
  wait / waitstable / waittext 按真实时间计时（dump 1~3s 不再让超时漂移）；launch 兼容全限定 activity 名；
  record 启动后 `kill -0` 校验进程存活；cur_disp / USAGE 补全。
- **录制**：预估 > 48MB 直接拒绝 `record_too_large`；recordStop 返回 `{ok,file,bytes}` 或明确错误码。
- **宿主**：首次截图失败不置 shotSeen（不会因 md5 缓存一直 unchanged）；deploy push 改 tmp+mv 原子落盘。
- **UI**：自动化卡片 scope 随页面销毁取消；跑完/停止后按钮立刻可用（不用先点「收起」）；
  回到页面自动接上后台运行进度；保存录制脚本失败不清空步骤；元素弹窗每次清空旧错误；
  perform/轮询用 runCatchingCancellable；文本输入提示更新（非 ASCII 自动走 ADBKeyboard）。


## v1.8.41 报告内嵌截图 / 触发来源 / 动画加速

- `jobreport` 返回 `shots`（报告里的截图 → 本地路径），报告弹窗横滑显示缩略图；
  `VirtualDisplayReport.shotNames / shotsInMarkdown` 纯函数 + 单测。
- `jobrun note=...` 备注透传到任务历史摘要（日志触发自动带「日志触发「关键字」」）。
- `anim` action：关闭系统动画缩放（0）加速自动化，原值保存，`anim false` 或 `stop` 恢复。
- 虚拟屏页记住上次包名（`vd_prefs/last_pkg`）。

## v1.8.42 虚拟屏「问 AI」+ 控件可点标注

- 应用运行区新增「问 AI」：`uiList` → `UiTree.screenPrompt()` → `ChatBridge.pending` → 切 AI 标签自动发送。
- `ui_nodes` 解析 `clickable`（第 5 列），`UiTree.Node.clickable`，元素弹窗标「可点」。
- 日志触发脚本存在性检查 15s 缓存。

## v1.8.43 虚拟屏总开关 + 广告/后台联动

- `SettingsStore.virtualDisplayEnabled`（默认 true）+ `VirtualDisplay.isEnabled(ctx)`。
- 虚拟屏页状态卡新增「启用虚拟屏功能」开关：关闭时停脚本/停屏、清空状态、不轮询；
  `LaunchedEffect(appFg, enabled)` 与自动截图都带 `enabled` 门控。
- `ToolAdvertise.effectiveDisabled`：关闭时 `taffy_vdisplay` 不广告（不污染 `disabledTools`），
  `McpHttpServer` / `ToolFindTool` / `McpToolListView` / `SettingsServiceConfigPage` 同口径。
- `taffy_vdisplay` 关闭态：查询/清理动作放行，其余返回 `VDISPLAY_DISABLED`；`status` 不再走特权 shell。
- 日志监听：`ensureStarted` 与 `loop` 都看开关，关闭时不读 logcat。

## v1.8.44 实时显示 + 自适应/自定义视图 + 悬浮小窗

- `VirtualDisplay.liveFrame`：设备侧 md5 去重（静止不传整帧），固定覆盖写 live.png；分块 160KB→384KB。
- `VdView` / `VdViewMode` 纯函数映射（FIT/FILL/STRETCH/CUSTOM）+ 单测 `VirtualDisplayViewTest`。
- 页面：实时开关 + 帧率读数、视图模式 chip、自定义 −/+/复位 + 双指缩放平移（remoteTouch 支持双指）。
- `VirtualDisplayFloatService`：悬浮小窗（移动/缩放/收起/暂停/关闭/点按滑动注入/自动定高），
  `taffy_vdisplay action=float`；总开关关闭时停止小窗。

## v1.8.45 高帧率帧流 + 自定义视图宽高

- 新增设备侧帧流助手 `VdStreamMain`（SurfaceControl 镜像 + ImageReader，失败退 screencap PNG）与 App 侧
  `VirtualDisplayStream`；页面实时显示与悬浮小窗优先走帧流，失败自动回落 liveFrame 轮询。
- 实时读数显示帧率与抓帧路线；自定义视图新增宽/高独立调节并持久化。

## v1.8.46 帧流归属修复 + 全黑采样限频 + stream 状态查询

- `VirtualDisplayStream` 增加 owner token（`start(owner)` / `stop(owner)` / `isOwner(owner)`），
  修复页面与悬浮小窗互相误停对方帧流；页面 `looksBlack` 改为 800ms 节流；新增 `taffy_vdisplay action=stream`。

## v1.8.47 帧流画质预设 + 镜像失败原因 + 小窗自关

- 帧流预设 `saver/balanced/sharp`（15fps·360px / 30fps·540px / 60fps·720px），存 `vd_prefs/stream_profile`，
  页面 chips 切换、悬浮小窗共用（宽度上限 540px）；MCP `taffy_vdisplay action=stream streamProfile=...`。
- `VdStreamMain` 镜像失败原因通过握手 `png|<原因>` 回传 → `VirtualDisplayStream.note` 与 `status().note`，页面红字提示。
- 修复：镜像握手后异常不再回落 png 重发握手；兜底 png 路径按端口命名；虚拟屏停止后悬浮小窗自动关闭。

## v1.8.48 后台独占操控（不抢主屏）+ 实时画面触控修复 + 按屏无障碍

### 实时画面里直接操控：两处修复
- **帧流位图是下采样过的**：帧流把画面缩到 maxWidth（360/540/720），触点却按位图尺寸换算 → 只能点到左上角一小块。
  现在 `VdStreamMain` 握手带真实尺寸（`mirror||WxH` / `png|<原因>|WxH`），App 侧记 `VirtualDisplayStream.deviceWidth/deviceHeight`，
  `VdViewMap.toDevice(x, y, bw, bh, dw, dh)` 按真实尺寸换算（页面与悬浮小窗共用；无帧流时 dw=0 退回位图尺寸）。
- **手势不能拿每帧变化的位图当 key**：`pointerInput(bmp, vmMode)` 在实时帧流里每帧重启手势协程（按下还没抬手就被取消）。
  改为 `pointerInput(vmMode)` + `rememberUpdatedState(bmp)`。

### 在虚拟屏里跑后台应用，手机不会被切到该应用前台
- `launch` 只在虚拟屏落任务：主屏已有同包任务时用 `-f 0x10800000`（NEW_TASK|MULTIPLE_TASK）另起一份；
  singleTask/singleInstance 仍复用主屏任务的，先结束主屏那份再投放；还不行的把落在别处的任务 `move-stack` 搬回；回 `ISOLATED=...`。
- 注入类命令（tap/swipe/key/text/taptext/shot/wait*）的 display 只能是虚拟屏自己的 display（`cur_disp` 与 `locate` 排除 0，绝不退回主屏）。
- `stop` 前清理虚拟屏上的任务（避免销毁 display 时任务被系统搬回主屏）；新增 `reclaim [pkg]`（`taffy_vdisplay action=reclaim`）把跑出去的该包任务搬回虚拟屏。

### 按文字操作：读虚拟屏的层级
- `uiautomator dump --windows`（Android 11+）按 `<display id="N">` 输出所有屏；`taptext/waittext/uilist/ui` 只抽目标 display 那一段。
  之前用普通 dump 拿到的一直是主屏（display 0）的树 → 点错位置 / 找不到节点。老系统回退旧行为。

### 其它
- `VdStreamMain` png 兜底 finally 删除的临时文件名与按端口命名后的路径不一致（残留文件）→ 已修；
  png 兜底改为拿到第一帧后再握手。
- `taffy_vdisplay action=stream` 返回 `width/height`。

## v1.8.49 帧流管线降载 + 页面重组隔离 + 补齐 v1.8.48 漏合

- **补齐**：`VirtualDisplayStream` 的握手尺寸解析（`mode|note|WxH` → `deviceWidth/deviceHeight`）、`start()` 重置、
  `status()` 的 `width/height`；`VdStreamMain` png 兜底的「首帧后才握手 + 删当前端口临时文件」。
  （v1.8.48 提交时同文件多处编辑互相覆盖漏合，导致上一版触控坐标换算没真正生效。）
- **助手侧零逐帧分配**：`FrameReader` 复用源位图/紧排缓冲/行缓冲；`FrameEncoder` 复用缩放位图/Canvas/Paint/BAOS，
  `writeTo` 直写 socket。
- **客户端**：读缓冲复用；帧投递 latest-only（主线程忙时丢旧帧，不排队积压位图）。
- **页面重组隔离**：`frame: MutableState<Bitmap?>` + `VdFullViewDialog(frame, zh)`，页面顶层不再在组合期读帧位图。

## v1.8.50 脚本三处修复 + 悬浮小窗双击最大化 + 帧流跳过解码 + trace 缓冲并发修复

- **taffy-vd.sh**：`main_task_pkgs` 只取 Display #0 段（原来把虚拟屏任务当主屏任务）；`stop` 在删 state 前读 stayon（否则「保持亮屏」恢复逻辑恒失效）；
  `stop` 的 while-read 循环里 `cmd`/`am` 加 `< /dev/null`（不再抢循环 stdin）。
- **悬浮小窗**：标题栏双击 → 最大化（屏 94%×86% 居中）/ 还原；折叠态双击先展开；双击后的手势事件吞掉，不误拖窗口。
- **帧流客户端**：主线程还没取走上一帧（drain=true）时，新帧连 JPEG 解码都省掉直接丢（画面始终最新）。
- **unidbg trace**：`LiveSession.traceLock` 保护 `traceEvents`（回调写入 vs MCP 读取/清空）；满 10 万条按批 4096 `subList.clear()`，取代每条 `removeAt(0)`。
- **其它**：`FrameReader` 末行不满时行缓冲尾部清零；`tryPng` 排空缓冲复用；虚拟屏页 `failText` 支持 `error` 对象。

## v1.8.51 state_dump 单次读 + 报告截图异步解码 + 编辑器基线快速路径 + 死代码清理

- `taffy-vd.sh` 的 `state_dump` 改为一次读整份 state 文件（原来 8 次 `kv` = 16 个 fork，每次 `snapshot` 轮询都发生）。
- `VirtualDisplayJob` 注入 `{{pkg}}`（job.pkg 兜底，overrides 优先）。
- 后台自动化「最近一次运行报告」的截图缩略图改 `produceState` + IO 解码（不再在主线程 compose 期 decodeFile）。
- `EditorDiffMarks.latestBackupText` 增加基于上次命中文件的快速路径（mtime/size 未变不扫目录）。
- 清理 `CodeHighlighter` 的 CM6 换芯后遗留的死代码（highlight/highlightWithPack 及配色表，约 250 行）。

## v1.8.52 帧流背压 + 悬浮小窗贴边吸附

- **背压**：App 端 `readLoop` 连续 6 帧因主线程忙被跳过 → socket 写 `'T'`，助手 watchdog 解析后 mirror/png 抓帧循环暂停；
  `deliver` 把上一帧取走时写 `'R'` 恢复（不能放在读循环：降载后助手不再发帧，read 会一直阻塞）。`status()` 多 `throttled` 字段。
- **悬浮小窗**：松手时贴到屏幕左右边缘（≤24dp）自动吸附到边。

## v1.8.53 悬浮小窗长按调透明度 + 节点清单筛选 + trace hex 查表

- 悬浮小窗标题栏长按 550ms → 不透明度循环 100/85/70/55%，持久化 `vd_prefs/float_alpha`；移动/抬手取消，触发后吞掉本次手势。
- 「元素」弹窗节点 > 6 时显示筛选框（label / resource-id，不区分大小写）。
- `HexCodec.hex(ByteArray)` 查表实现，`UnidbgEmulator` TraceRead 事件用它替换逐字节 `"%02x".format`。
- `taffy_vdisplay` 描述补 throttled / 小窗手势。

## v1.8.54 帧流竞态修复 + 推流失败自动重试 + 缩略图/亮度采用采样解码

- **stop→start 竞态**：`cleanup(notify, bySocket)` 只在该 socket 仍是当前流时动共享状态（原来旧 `readLoop` 的 finally 会把新流关掉）；
  读循环条件加 `client === sock`；`deliver` 丢弃非当前流的旧帧。
- **owner 隔离**：`ownedByOther(owner)` —— 另一个 owner（页面 / 悬浮小窗）在推流时本端不抢、也不轮询，等它腾出来。
- **页面推流重试**：实时模式推流失败后，liveFrame 轮询改为有界（约 15s）再回头重试推流（不再永久停在轮询）。
- **采样解码**：inline 缩略图 `inSampleSize`；`assert notBlack/luma` 按 160 宽采样；`ScreenLuma.stats` 整行 `getPixels`（JNI 1024 → ≤32 次）。
- **热路径**：`%02x` 换 `HexCodec.hex`（IappCrypto / R2DecEngine / IappDecryptTool / VirtualDisplay）；base64 去换行改字面量 replace；三个 `toRegex()` 提为常量。
- **稳定性**：隧道启动/停止协程 try/catch + onDone 回主线程。

## v1.8.55 按键名 + 取文件省一次 rm exec + 实时轮询减负

- `taffy_vdisplay` 的 `action=key` 支持 `key` 按键名（back/home/enter/del/tab/space/up/down/left/right/menu/search/recent/power/volume_up/down…或单个字母/数字），keyCode 优先。
- `readRemote(deleteAfter=true)`：最后一块 `dd … | base64 && rm -f` 顺手删设备侧文件；`liveFrame` / `saveRemote` 不再每帧多跑一次 `rm` 特权 exec（失败路径仍清理）。
- （同批）LSP 客户端 Content-Length 改按字节读（含中文不再帧界错位）；McpHttpServer 去掉重复的请求体再编码检查；LogcatTools / CalcEngine 正则预编译；NativeExec.tailLog 跳过 UTF-8 续字节。

## v1.8.56 脚本 sleep 步骤 + 输入动作省一次 snapshot + 原子写

- **`sleep` 步骤**：脚本（`jobrun`）与 `flow` 都支持 `{"action":"sleep","ms":800}` / `{"action":"sleep","sec":2}`（默认 1 秒，上限 60 秒）。
  job 路径走 `sleepInterruptible`（200ms 切片轮询 stop），`jobstop` 立即生效；日志里该步显示「等待 800ms」。
- **页面输入动作不再刷新快照**：`perform()` 对 `tap/swipe/key/text/taptext/wait` 跳过 `refreshStatusNow()` —— 这些动作不改变 status/tasks 快照，
  省掉每次点击的一次特权 `snapshot`。启动/停止/投放/接管/回收等仍会刷新。
- **原子写**：任务历史、编辑器自动保存、检查点索引/正文、工具统计改用 `AtomicWrite`（临时文件 + fsync + rename）。

## v1.8.57 scroll/activity + 失败截图进报告 + safeLaunch 漏网

- **`scroll`**：`taffy_vdisplay action=scroll dir=up|down|left|right [amount=0.5] [times=1] [durationMs=300]`。
  起止点按虚拟屏尺寸（state 的 `size`，缺失退到 `info` 的 `MAIN`）比例现算；`up` = 手指上滑。页面遥控条加「上滑 / 下滑」并按录制记成 `scroll`。
- **`activity`**：`taffy-vd.sh` 新增 `activity` 与公共 `top_on_display()`（`waitact` 复用）；`taffy_vdisplay action=activity` 返回当前前台 `component/package/activity`。
- **失败截图进报告**：`attemptOnce` 失败步骤把 `shot` 名写进日志（`… shot cap-x.png`），`shotNames()` 能抽到，报告「## 截图」段对失败步骤也有内容。
- **failedAt 重置**：每次 attempt 开始清零，不再串轮次。
- **main_size 优先 Override**：`wm size` 的 `Override size:` / `wm density` 的 `Override density:` 优先。
- 脚本定义 / run 记录 / 报告 / meta / watches.json 全部 `AtomicWrite`。


## v1.8.58 去重命名空间/推送分块/repeat 截断 + MCP heavy 死锁

- **shot md5 命名空间**：`taffy-vd.sh shot <pkg> <force> <key>`，md5 文件 `last-<d>-<key>.md5`；`VirtualDisplay.shot(..., md5Key)`（页面 `live`/`ui`，MCP 默认）、`liveFrame` 用 `live` 且不改 `shotSeen`。
- **push 分块**：`push()` 按 48KB base64 分块 `printf | base64 -d >> .tmp` 再 chmod/mv（避开单参数 128KB 上限）。
- **setkv/delkv**：临时文件 `$S.tmp.$$`，并发写不再互相覆盖。
- **repeat**：`expandChecked` 返回是否截断；`start` 截断报 `JOB_TOO_LONG`；`count=0` 展开为空。
- **ui_dump_disp**：`id="N"` 带宽引号精确匹配（不再命中 `id="10"`）。
- **waitStable**：`Frame.reason`，取图失败报 `WAIT_SHOT_FAILED`。
- **报告**：截图目录按 `VirtualDisplay.shotDir(ctx)` 实写。
- **start= / running()**：`start` 写 `start=`、`launch` 不重置；`running()` 校验 `/proc/<pid>/cmdline` 含 `vd.VdMain`。

## v1.8.59 waitgone / 并发与状态修复

- **`waitgone`**：`taffy_vdisplay action=waitgone text=加载中 [timeoutSec=8] [pkg=…]` → 设备侧 `waitgone <needle> <timeoutSec> [pkg]` 轮询无障碍层级直到文字消失（`GONE=1`）；超时 `gone=false`；全程 dump 失败 `dump_failed`。与 `waittext` 成对，替代「等遮罩退场」的固定 sleep。
- **并发等待**：`wait` / `waitstable` 临时帧文件加 `$$`（`w-<d>-<pid>-a.png` 等），同屏多路等待不再互相覆盖。
- **状态判定**：`pid_ok()`（`kill -0` + `/proc/<pid>/cmdline` 含 `vd.VdMain`）供 `running()` 与 `state_dump()` 共用，PID 复用不再误报 `STATE=RUNNING`。
- **`record stop`**：等 screenrecord 退出（最多 4s）再回收 pidfile，未退才 `kill -9`。
- **`ui <needle> [pkg]`**：`action=ui` / `assert type=ui` 透传 `pkg`。
- **`locate`**：同时识别 `topResumedActivity=` 与 `ResumedActivity:{`。
- **`WAIT_SHOT_FAILED`**：`waitFrame` 取图失败带 `reason`，`wait` / `until=change` 区分「没变化」与「取图失败」。

## v1.8.60 waitgone 接入 expect + 报告表格修复

- **`waitgone` 回 `found`**：结果同时带 `found`（= `gone`），脚本里 `waitgone` 后可直接 `{"action":"expect","want":"found"}` 断言「文字已消失」；`expectPass` 文档与 `attemptOnce` 注释同步。
- **报告表格**：步骤说明里的换行压成空格，避免截断 Markdown 表格。

## v1.8.61 until=gone

- **`until=gone`**：`taffy_vdisplay action=until until=gone value=加载中 [timeoutSec=8] [pkg=…]` —— 与 `action=waitgone` 同一实现（返回 `gone` / `found` / `waitedMs`；`value` 亦可写 `contains`）。`until` 四态：`change` / `stable` / `activity` / `gone`。

## v1.8.62 读帧空转 / 监听缓存 / 部署重推 / 模板替换

- **`materialize`**：模板占位符改结构化替换（`VirtualDisplayScript.substitute`），包名里带引号不再把 JSON 弄坏；`probe/triage/cold-start` 的步骤结构与返回字段不变。
- **`VirtualDisplayWatch`**：写入世代号 `saveGen` 参与缓存判定（`mtime + gen`），同一秒内 add/toggle/touch 后 loop 立刻看到新列表。
- **`VdStreamMain` mirror**：读帧返回 null 时 4ms 退避并计连续失败，>30 帧结束镜像路线（交客户端重连/回落），不再无 pace 空转。
- **`deploy()`**：`vd_prefs/deploy_stamp` 记住已部署指纹；冷启动同指纹只做 1 次 `test -s` 校验，不重推 44KB 脚本。
- **`readRemote`**：单块预分配 + 单遍 base64 去空白；块读不满直接失败（不再 skip 错位读花数据）。
- **页面**：`askAi` / `launchRun` 的 busy 改 `finally` 复位。

## v1.8.63 增量日志 / waitact 计时 / 像素断言内存 / ui 断言错分类

- **`joblog`**：`sinceSeq > 0` 时取 `sinceSeq` 之后最早的 `limit` 条（旧实现取最后 `limit` 条 → 一次新日志超限时中间被永久跳过）；`sinceSeq = 0` 仍取最近 `limit` 条。
- **`waitact`**：设备侧按「累计睡眠 vs 墙钟」取大值计时，不再被每轮 dumpsys 拖长超时。
- **`assert type=pixel`**：`BitmapRegionDecoder` 只解 1×1 区域（回落整图），不再为 1 个像素解 10MB 位图。
- **`assert type=ui`**：仅 `dump_failed` / `dump_empty` 报 `UI_DUMP_FAILED`，`no_display` / `no_privileged_channel` 按真实错误码返回。

## v1.8.71 / v1.8.72 审计修复（坐标换算 / 录制状态 / 停放复核 / 停流）

- **帧尺寸跟帧走**：页面 `frameDw/frameDh`、小窗 `frameDw/frameDh` 与位图一起更新（流帧记握手尺寸，全尺寸帧记 0），
  触控时不再读 `VirtualDisplayStream.deviceWidth` —— 它是进程级静态量、停流即清零，仍拿着旧下采样帧时会被按位图尺寸换算，点击缩到左上 1/4。
- **录制状态**：`VirtualDisplayRecord.recording/recPath` 放进程级；进页面用 `record state` 与设备侧对齐（App 重启后仍显示「停止录制」）；
  设备侧 `record start` 拒绝已有录制（`already_recording`）；`record start` 写 `rec.path`，`record stop` 只认 `rec.path`（不再 `ls -t | head -1` 把上一轮遗留文件当本次录像）。
- **`taffy-vd.sh` `wait`** 补 `mkdir -p "$SHOT_DIR"`（首条命令就是 wait 时不再误报 shot_failed）。
- **`park` / `parktask` / `takeover`**：`move-stack` 后用 `task_on <id> 0`（dumpsys 复核）判定，没搬动回 `move_failed`（不再写错 `.restore` 并清 task/pkg）。
- **`stop`**：恢复系统设置（stayon / screen_off_timeout / 动画缩放）前移到清任务之前；App 侧超时 25s → 45s。
- **`setkv`/`delkv`**：`mkdir "$S.lock"` 互斥锁串行化读-改-写（并发写不再丢键 → 不再偶发 `no_display`）。
- **`recordStop`** 空文件/超限早退分支删掉设备侧 mp4；`record state` 暴露为 MCP `action=record mode=state`。
- **`VirtualDisplayWatch`**：`-v threadtime`（同一行内容重复出现也能再次触发，cooldown 生效）。
- **页面 `liveMode="other"`**（悬浮小窗在推流）：忽略本页画面触摸（旧帧不再能点到别处）。
- **`VirtualDisplay.swipe`**：缺坐标回 `invalid_coordinates`。
- **`VirtualDisplayStream.cleanup`**：复位 `deviceWidth/Height/mode/note/lastFrameAt`。
- **`VirtualDisplayScript.expandChecked`**：深层 repeat / 缺 steps 报 overflow；`jobrun` 回 `JOB_TOO_LONG`。

## v1.8.73 虚拟屏第三轮审计修复

- **`action=tasks` 不再把失败当空列表**：新增 `VirtualDisplay.tasksResult(ctx)` 保留 `ERROR`（`ok=false + error=<code>`），
  tool 改走 `reply(...)`（原来 `ok(tasksJson)` 强包 → 屏没起来也回 `ok=true, count=0`）。
- **`jobrun rounds` 负数**：tool 层直接 `INVALID_ARGUMENT`；`VirtualDisplayJob.start` 兜底把负数按 1 处理（旧实现 `coerceAtLeast(0)` → 无限轮跑到 maxSec）。
- **`autoStop` 与周期运行**：改为 `Run.autoStop`，由 `execute` 的 `finally` 在所有轮次结束后统一补一步 stop
  （旧实现追加到 steps 末尾 → 每轮末都关屏，第 2 轮第一步 `no_display`）。
- **报告表格**：`action` 列与 `msg` 一样转义 `|` 与换行（`jobsave` 不校验 action 取值，带竖线会让整张表错列）。
- **`.meta.json` 补 `index/round/rounds/intervalSec`**：进程重启后 `jobstatus(runId)` 不再把周期运行显示成单次、进度 0/N。
- **`VirtualDisplayScript.interpolate` 单遍扫描**（Kotlin fallback 与 Rust `vscript` 两处）：变量值里的 `{{x}}` 不再被二次展开（旧实现结果依赖 map 顺序）。
- **设备侧 `shot` / `wait` / `waitstable` 失败分支 `rm -f` 临时 png**（`/data/local/tmp/.vs` 不再堆积半截文件）。
- **帧尺寸随帧回调**：`VirtualDisplayStream.start(onFrame: (Bitmap, Int, Int) -> Unit)`，
  握手尺寸作为局部快照随帧带上；页面 / 悬浮小窗不再在回调里现读停流即清零的 `deviceWidth/Height`。

## v1.8.74 虚拟屏第四轮审计修复

- **设备侧 png 兜底把旧帧当新帧无限重发**：`tryPng` 原来不清旧文件、不查 `screencap` 退出码 —— 截屏失败时 `decodeFile` 仍解出上一帧 PNG，
  `fails` 归零、以 maxFps 重发同一张过期画面（流看着健康实际冻结）。改为每轮先删旧文件、`exit==0` 才解码。
- **md5 去重命名空间缺「本进程首帧强制」**：`last-<d>-<key>.md5` 跨进程保留不清理，App 重启后页面（`ui` / `live`）首张若与上次末帧相同会恒回
  `UNCHANGED` → 页面永久空白。`shotSeen` 改为按命名空间的已见集合（`""` / `"ui"` / `"live"` 各自本进程第一次强制取图）。
- **`ui_dump_disp` 兜底不校验屏归属**：`--windows` 输出非 `<displays>` 包裹、或老系统回落主屏 dump 时，可能拿主屏 bounds 去点虚拟屏。
  现在只有 XML 自证 `<display id="$UD"` 才接受，否则 `UI_ERR=dump_unsupported`（调用方 `ERROR=${UI_ERR:-dump_failed}`，工具报 `UI_DUMP_FAILED`）。
- **`readRemote` 的 `&& rm -f` 依据错误的管道退出码**：sh 管道取最后一个命令（base64 恒 0）→ dd 失败也删文件。
  改为全部块解码成功后再单独 `rm -f`。
- **悬浮小窗暂停态仍注入点击**：`ScreenTouchListener.onTouch` 开头 `if (paused.get()) return false`（暂停 = 画面冻结，不能再盲点）。
- **暂停态不检测虚拟屏已停**：每 1.5s 看一次 `VirtualDisplay.status().running`，为 false 时 `stopSelf()`。
- **`toggleMaximize` 还原无条件 `userResized=false`**：改为进最大化前记录 `userResizedBeforeMax`，还原时恢复。
- **握手长度按字符/字节口径不一致**：设备侧 `take(200)` 是字符数（中文 3 字节 → 600B）而 App 侧按字节 256 判 `bad handshake` 直接断流。
  设备侧改为按 UTF-8 字节截到 ≤180（清竖线/换行），App 侧上限放宽到 1024。
- **背压抖动漏回收位图**：`latest.set(bmp)` 被替换的未消费帧从不 recycle（540×1200 ≈ 2.6MB/帧）。改 `getAndSet` 后回收旧图。
- **`VirtualDisplayStream.start()` 无条件 `stop()` 的 owner TOCTOU**：持 `startLock` 复核当前 owner，别的 owner 在推流时返回 false（`owned_by_other`）走回落。
- **`waittext` 的 NTH 未 clamp 到 ≥1**：`nth=0` 会让 `ui_find` 恒空、白跑满超时；补 `[ "$NTH" -lt 1 ] && NTH=1`（与 `taptext` 对齐）。

## v1.8.75 虚拟屏第五轮审计修复

- **`keepGoing` 轮间等待期状态仍是 "failed"（高）**：`attemptOnce` 单步失败即写 `status="failed"`，走 `NEXT_AFTER_FAIL` 时没复位
  → 轮间 `sleepInterruptible`（最长 3600s，默认 30s）里 `running()` 为 false：`start()` 的互斥闸门失效（可并发起第二个脚本）、
  `stop()` 找不到旧 run、`VirtualDisplayJob.isRunning()` 让 logcat 监听抢占触发、UI/`jobrun` 以为已结束。
  修复：进入轮间等待前把 `status` 复位为 `"running"`；`start()` 的互斥判据改成「`current != null`」（`current` 只在 `finally` 按身份清除）。
- **`pruneRuns` 把 `.meta.json` 也当一次运行计数（中）**：每个 run 有 `.json` / `.md` / `.meta.json` 三份，`.meta.json` 也以 `.json` 结尾 →
  计数虚高一倍（保留量砍半），且给它算 base 得到 `run-x.meta` → 原 run 的三个文件都删不掉。抽纯函数 `pruneBases(entries, max)` 并单测。
- **`VirtualDisplayStream.cleanup()` 非原子（中）**：读线程 `finally` 的 `cleanup(true, sock)` 不在 `startLock` 内，
  「`client === bySocket` 判定」通过后被新 `start()` 插队 → 旧流收尾把刚建立的新流整个清掉（关新 socket、清 owner/回调）。整个函数改在 `synchronized(startLock)` 内。
- **页面实时回落与悬浮小窗回落共用 `"live"` md5 命名空间 + 固定 `live.png.tmp`（中）**：回落轮询（帧流出不来时）不互斥，
  两者抢同一 `last-<d>-live.md5` → 谁先到谁更新、另一方拿 `UNCHANGED` 随机丢帧；临时文件固定名并发写会互相截断。
  `liveFrame(..., md5Key)` 支持命名空间（页面 `"live"` / 小窗 `"livef"`），落盘 `live-<key>.png`、临时文件名唯一。
- **`repeat.count` 越界静默（中低）**：`count.coerceIn(0, 50)` 把 `-3` 变成 0 步、`10000` 变 50 份且仍报 done。改为越界 → `overflow=true`（与超 `maxSteps` 同一出口），`count=0` 仍允许（显式空循环）。
- **失败现场截图（`withCrashShot`）复用默认 md5 空间且带 `force=1`（低）**：会把 `last-<d>.md5` 刷成当前画面 → 紧接着脚本下一步 `shot` / MCP `action=shot`（无 force）
  在画面未变时恒回 `UNCHANGED` 拿不到图。改独立命名空间 `md5Key="crash"`。
- **设备侧 `wait` / `waitact` / `waitstable` / `record` 数字参数无非数字兜底（低）**：`[ "$T" -gt 30 ]` 比较失败保留原值，
  在 `$((T * 1000))` 里按 0 处理 → 立刻返回假结果；补同款 `case ''|*[!0-9]*)` 默认值，`record` 的 `BR` 再加 500000 下限、`TL` 下限 1。
