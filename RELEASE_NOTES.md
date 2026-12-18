## 塔菲逆核 v1.8.46 —— 帧流归属修复 + 实时画面主线程降载 + stream 状态查询 + 全仓系统性排查

### 修复：页面与悬浮小窗共用帧流时的互相误停
- `VirtualDisplayStream` 新增归属 token：`start(..., owner = …)` / `stop(owner)` / `isOwner(owner)`；
  - 以前任一方退出/暂停都会无差别 `stop()` 把另一方的帧流也掐掉（另一方停在「以为还在跑」的状态，
    甚至把自己的无主 `stop()` 落在一段刚起的新流上）。现在只停自己持有的流，另一方的新流不受影响。
- 页面（`streamOwner = remember { Any() }`）与悬浮小窗（`streamOwner = Any()` 字段）全部改为带 owner 的调用；
  流存活判断也改用 `isOwner(owner)`，被别人接管时立即感知并回落轮询。

### 性能：实时画面主线程降载
- 实时帧流回调里每帧都会调用 `ScreenLuma.looksBlack`（32×32 网格 = 1024 次 `getPixel`）——
  30~60fps 下等于主线程每秒 3~6 万次像素采样。现改为最多每 800ms 采样一次（黑屏提示不需要逐帧刷新）。

### MCP：帧流状态可查询
- `taffy_vdisplay action=stream`：返回 `{running, fps, mode, error, lastFrameAt}`（mode 为 mirror / png），
  虚拟屏总开关关闭时仍允许查询（只读）；工具描述与 schema 同步。

### 全仓系统性源码级排查（405 个文件，6.6MB）
- 新增规则扫描并逐条核对：
  - `LaunchedEffect(Unit)` 闭包内引用 composable 参数（过期捕获）→ 1 处（设置页「打开编辑器」路由），属预期；
  - `onClick = {}` 假可点 → 1 处（`TypeChip` 已显式 `enabled=false` 并指回配色），1 处设计稿示例按钮，其余是注释；
  - `URL.openConnection/openStream` 无超时 → 0 处（项目统一走 OkHttp/自有客户端）；
  - 函数内新建 `OkHttpClient()` → 0 处；
  - composable 内非 remember 的 `getSharedPreferences` → 6 处均为事件回调 / `LaunchedEffect` 内部一次性读取，不在重组路径上。
- 结论：本轮扫描无新增确凿 bug。

---
## 塔菲逆核 v1.8.45 —— 高帧率虚拟屏帧流（镜像/兜底）+ 自定义视图宽高 + 全仓同类问题复核

### 高帧率实时显示：设备侧推流（不再是「一帧一次 shell 往返」）
- 新增 `core/VdStreamMain`（设备侧助手，app_process 以 shell/root uid 运行）：
  - **mirror 路线**：反射 `SurfaceControl.createDisplay/setDisplaySurface/setDisplayProjection/setDisplayLayerStack`
    把虚拟屏 layer stack 镜像到进程内 `ImageReader(RGBA_8888)`，屏幕更新即出帧（理论跟刷新率一致），
    `acquireLatestImage` 自动丢旧帧保低延迟；
  - **png 兜底**：镜像不可用时退回逐帧 `screencap -d <id> -p <tmp.png>`（约 4~8fps，仍远快于旧方式）；
  - 帧在设备侧下采样到 maxWidth（默认 540，小窗 480）并压 JPEG（质量 75），按 `[4字节长度][JPEG]` 写回。
- 新增 `core/VirtualDisplayStream`（App 侧）：127.0.0.1 临时 ServerSocket + 特权通道后台拉起助手
  （`sh -c "setsid sh -c \"CLASSPATH=<apk> app_process ...\" ... &"`，兼容 ShizukuUserService 的
  `sh -c` 解析与 RootShell 的 su 会话），读帧解码后主线程回调 Bitmap；握手回报当前路线
  （mirror / png），可测帧率，异常自动收尾。
- 页面「实时显示」：优先帧流（状态行显示 `实时 N fps · 镜像/兜底`），帧流起不来回落原 liveFrame 单飞轮询
  （显示 `实时 · 轮询`）；关闭开关/离开页面/切后台都会停流并关掉助手进程。
- 悬浮小窗同样接入帧流（`maxWidth=480`，暂停时断流省资源，恢复重连；流断自动回落 liveFrame 轮询）。
- ProGuard 保 `VdStreamMain` 类与 `main` 方法（R8 裁剪/改名会让 app_process 找不到入口）。

### 自定义视图大小（不只是比例）
- 自定义模式新增**视图宽高独立调节**：`宽−` / 当前宽度（或「满宽」）/ `宽+`、`高−` / 当前高度 / `高+`、`复位`；
  宽度 0 = 铺满可用宽度，宽 160~1200dp、高 160~1600dp，`vd_prefs/view_w`、`view_h` 跨次记住。
- 自定义模式框体因此变成用户指定尺寸（BoxWithConstraints 居中），双指缩放/平移与单指点按/滑动映射不变。

### 全仓同类问题复核
- 重新抓取 403 个源文件（7.2MB）跑模式扫描：
  - suspend 函数内 `catch(Exception|Throwable)` 吞取消：仅剩 SSE/网关写心跳失败等 6 处「观察者回调」，
    均非可取消挂起链，无同类漏洞；
  - `runCatching` 内挂起调用：6 处均为非挂起工具函数/`runBlocking` 包装，误报；
  - 单引用函数（「写了没接线」特征）：10 处均为历史已登记保留或测试引用，本轮不盲删。

---
## 塔菲逆核 v1.8.44 —— 虚拟屏实时显示 + 自适应/自定义视图 + 悬浮小窗（小窗模式）

### 实时显示
- 画面卡片新增 **「实时显示」** 开关（与 3s「自动」刷新互斥）：
  单飞循环「一帧取完再取下一帧」；静止画面设备侧只回 `UNCHANGED=1`（不整帧回传，也不会把特权 shell 打满），
  画面一变立刻下载并刷新；开启时行内显示实时帧率（`实时 N fps`）。
- 新增 `VirtualDisplay.liveFrame(ctx, pkg)`：设备侧 md5 去重 + 固定覆盖写 `<shotDir>/live.png`
  （不产生一堆临时截图、不进 pruneShots 计数）。
- 截图分块 `CHUNK` 160KB → 384KB（base64 约 512KB，仍在 binder 1MB 限额内）：
  一帧整帧下载的 shell 往返次数降到 1/3，实时与普通截图都受益。

### 自适应视图与自定义视图
- 新增纯函数 `core/VirtualDisplayView.kt`（`VdViewMode` / `VdViewMap` / `VdView.mapFor`）：
  - **适应**（自适应，默认）：等比完整显示、居中留黑边；
  - **填满**：等比裁切铺满视图框；
  - **拉伸**：非等比拉满；
  - **自定义**：在适应基础上缩放 50%~600% + 平移（双指缩放/双指拖动，另有 − / + / 复位 按钮）。
- 点击/滑动落点映射统一走 `VdView.mapFor().toDevice()`（裁剪/拉伸/缩放下都准确定位到设备画面像素）；
  视图模式跨次打开记住（`vd_prefs/view_mode`）。
- `remoteTouch` 支持多指：双指（仅自定义模式）缩放平移并吞掉事件，单指仍是 tap/swipe。
- 新增单测 `VirtualDisplayViewTest`（7 条：模式回退/各模式映射/裁剪/缩放平移/越界夹紧/零输入安全）。

### 悬浮小窗（类似系统小窗模式）
- 新增 `service/VirtualDisplayFloatService`（前台服务，`TYPE_APPLICATION_OVERLAY`，specialUse）：
  - 实时刷新虚拟屏画面（复用 `liveFrame`）；首次拿到画面按比例自动定高（手动调过尺寸后不再自动改）；
  - 标题栏拖动移动（带屏幕边界夹紧）；右下角 ◢ 拖动调节大小（120dp~92% 屏宽/高）；
  - ▁ 收起成标题条（再点恢复原高度）；⏸ 暂停/继续实时刷新；✕ 关闭；
  - 在小窗画面上点按/拖动 = 直接向虚拟屏注入 tap/swipe（与页面共用 `VdView` 映射公式）；
  - 虚拟屏总开关关闭时自动停止小窗。
- 页面：画面卡片新增「悬浮窗」开关（无悬浮窗权限时提示并跳到系统授权页）；关闭虚拟屏总开关时一并关小窗。
- MCP：`taffy_vdisplay action=float floatOn=true|false`（未授权返回 `overlay_permission_required`）。
- Manifest 注册 `VirtualDisplayFloatService`（specialUse 子类型说明）。

### 维护
- 清理 GitHub 旧 Release / 旧 tag（只保留最新版）。

---
## 塔菲逆核 v1.8.43 —— 虚拟屏总开关（单独启用/关闭）+ 广告/后台/MCP 联动 + 全仓同类问题排查

### 虚拟屏可以单独启用或关闭（深度融合）
- 新增设置项 `SettingsStore.virtualDisplayEnabled`（默认开启）与 `VirtualDisplay.isEnabled(ctx)`。
- 虚拟屏页（设置 → 虚拟屏）状态卡新增 **「启用虚拟屏功能」** 开关：
  关闭后本页只保留开关与提示（轮询 / 自动截图 / 操作按钮全部停用），并停掉正在跑的后台脚本与虚拟屏本身；
  关闭态不做任何特权 shell 调用（直接清空界面状态，`status` 不让它触发部署）。
- 与 MCP 工具广告联动：`ToolAdvertise.effectiveDisabled(base, virtualDisplayEnabled)` 把 `taffy_vdisplay`
  视为禁用（**不写进** `settings.disabledTools`，重新打开开关立即恢复）。服务端 `tools/list`、统一模式清单、
  `taffy_tool_find` 的 advertised 标注与 `advertisedCount`、工具清单页与设置页的「客户端可见 N」全部走同一份口径；
  会话缓存键也带上开关状态（关/开后立即刷新，不会返回旧列表）。
- `taffy_vdisplay` 关闭态调用：查询与清理动作仍放行（`status`/`diag`/`info`/`log`/`templates`/`jobs`/`jobget`/
  `jobstatus`/`joblog`/`jobstop`/`jobrm`/`watchlist`/`watchrm`/`watchtoggle`/`stop`），其余返回 `VDISPLAY_DISABLED`
  并附 nextActions；`status` 在关闭态直接返回 `{enabled:false, running:false}`，不触发脚本部署。
- 后台日志监听：`ensureStarted` 与 `loop` 两处都看开关 —— 关闭时线程不读 logcat（保留线程，重新打开自动继续）。
- 设置快照 / 配置补丁 / `flatKeys` 都支持 `virtualDisplayEnabled`。

### 测试
- `ToolAdvertiseTest` 新增 `virtualDisplaySwitchHidesToolWithoutMutatingUserDisabled`：
  关闭时不修改原始禁用集合、重新打开恢复、与手动禁用叠加不重复。

### 全仓同类问题排查（源码级）
- 复核历史已修 bug 类型的同类模式：
  - `suspend fun` 内 `catch(Exception|Throwable)` 吞取消 —— 61 处逐一核对，`GitHubUpdateManager`/`FullBackup`
    等均已显式 rethrow `CancellationException`；
  - `runCatching { ... }` 内调用挂起函数 —— 6 处均为非挂起工具函数或 `runBlocking` 包装，误报；
  - `listFiles()` 未判空、`readText()/readBytes()` 无上限、共享 `SimpleDateFormat` —— 自有代码无新增命中
    （`StreamLimits` 已有统一有界读入口）；
  - 分析页视图仍由 `key(tools.sharedWorkspaceId)` 包裹，跨文件状态不会串。

### 文档
- `docs/virtual-display.md` 新增「总开关：可以单独启用或关闭」章节。

---
## 塔菲逆核 v1.8.42 —— 虚拟屏「问 AI」闭环 + 控件可点标注

### 虚拟屏 → AI 对话（深度融合）
- 虚拟屏页面（应用运行区）新增 **「问 AI」** 按钮：拉一次当前屏的 `uiList`（前 40 个节点，含坐标与是否可点），
  连同包名 / 显示器号 / 最近截图路径，拼成一段「当前画面」提示词，投进 AI 对话页并自动发送
  （切到 AI 标签后直接开始回答，不需要复制粘贴）。
- 新增跨页通道 `ChatBridge.pending`：ChatPage 进入组合后消费并按原样送入现有的发送流程；
  若模型正在流式输出，最多等 20s 再发（避免用户消息被丢弃）；首次进入的会话恢复不会覆盖刚发的消息。
- 提示词构建抽成纯函数 `UiTree.screenPrompt(pkg, displayId, nodes, shotPath)`，新增单测。

### 控件层级：可点标注
- `taffy-vd.sh` 的 `ui_nodes` 额外解析 XML 的 `clickable` 属性（第 5 列 0/1）；
  `UiTree.Node` 新增 `clickable` 字段并写进 `uilist` JSON；元素弹窗里可点节点标「可点」。
- `UiTreeTest` 覆盖：第 5 列解析、clickable→JSON、screenPrompt 输出格式（含 [可点] 标记）。

### 负载
- 日志触发监听：脚本是否存在改为 15 秒缓存一次（原来每个监听每一跳都读一次 job 文件）。

---
## 塔菲逆核 v1.8.41 —— 虚拟屏报告内嵌截图 + 触发来源透传 + 动画加速开关 + 全仓取消安全收口

### 虚拟屏
- **运行报告内嵌截图**：`jobreport` 新增 `shots` 数组（报告中引用的截图 → 本地路径/大小，文件存在才给），
  「最近一次运行报告」弹窗里直接横滑显示缩略图（原来只有文件名）。
  报告生成与解析抽成纯函数 `VirtualDisplayReport.shotNames / shotsInMarkdown`，新增单测覆盖。
- **触发来源透传**：`jobrun` 支持 `note` 备注（≤120 字），日志触发自动填「日志触发「关键字」」；
  备注经 `Run` → `RunSummary` 写入任务历史摘要（任务页 / 首页「最近」一眼看出这次是谁触发的）。
- **动画加速开关（`anim`）**：把系统窗口/过渡/动画时长缩放设为 0（自动化更稳更快），原值存设备侧
  `.orig_anim`，`anim animOn=false` 或 `stop` 时自动恢复。对应 `taffy_vdisplay` 的 action=anim。
- **记住上次包名**：虚拟屏页面的包名存 `vd_prefs`，重开 App / 重进页面自动填上次的应用。

### 全仓取消安全
- 扫描全仓 `runCatching { withContext(Dispatchers.IO) ... }` 类「把协程取消吞成业务失败」的写法，
  把 11 处换成 `runCatchingCancellable`（LogsTab / SettingsBackupRestorePage ×4 / SettingsEditorPage ×2 /
  SettingsExtensionsPage / SettingsStatsPages ×2）：页面切走/退出时取消会正确上抛，不再继续写已销毁的 UI 状态。

---
## 塔菲逆核 v1.8.40 —— 虚拟屏实现完整排查：16 处修复 + 后台自动化收口

这一版把虚拟屏整条链路（工具层 → 执行器 → 日志触发 → 设备脚本 → 宿主 → 页面）逐文件过了一遍，
修掉的是「会让你以为它成功了 / 数据会被悄悄改掉 / 后台其实没在跑」这一类问题。

### 工具层（taffy_vdisplay）
- **waittext 失败不再被盖成 ok=true**：改走统一 reply() 收口（dump_failed / no_display 现在如实报错）；
  until=activity 的失败也不再返回裸字符串 error。
- **shot inline 大图也能"看见"**：PNG 超过 512KB 时附一张 ≤540px 的 JPEG 缩略图
  （thumbnailBase64 / thumbnailWidth / thumbnailHeight / thumbnailMime），模型不用先读文件就能看这一屏。
- **jobreport / jobstatus 重启后仍可查**：jobreport 不传 runId 时从磁盘上最新报告兜底；
  jobstatus 传历史 runId 时从 run-<id>.meta.json 还原状态（fromDisk=true）。
- flow 超过 20 步时返回 truncated 计数（不再静默截断）。

### 执行器（VirtualDisplayJob）
- **报告头部「开始」不再永远是「-」**：statusOf 补 startedAt / endedAt。
- **expect found / notfound 不再沿用旧值**：每步都会重置 lastFound（上一步没有 found 字段就是 false）。
- **增量日志不再丢条目**：joblog 截断到 limit 时 seq 取「最后一条已返回日志」的序号，
  下次从那里继续拉；原来会直接跳过没展示的部分。
- **覆盖保存不丢元数据**：jobsave 覆盖已有脚本时保留 vars / lastStatus / lastRunAt。
- **脚本文件读写加锁 + 原子写**：save / touchJob / remove 共用一把锁，touchJob 也走 tmp+rename，
  与 UI 编辑保存并发不再互相覆盖。

### 日志触发（VirtualDisplayWatch）
- **无通道 / 取日志超时不再让监听一上来就误触发**：prime 失败不算已初始化，下一次再建基线。
- **读改写整段加锁**：add / remove / toggle / touch 并发不再丢监听、丢计数。
- **空闲近零开销 + 重启后继续生效**：没启用的监听时 5 秒才醒一次，watches.json 没变不重新解析；
  后台线程在 Application 启动时就拉起（不用先进虚拟屏页）。
- 老 ROM 的 logcat 不支持 `-t N` 时回退 `logcat -d -v brief | tail -n 150`。

### 设备端脚本（taffy-vd.sh）
- **stop / screenon off 只在真的开过「保持亮屏」时恢复**：不再把用户原本的充电常亮 / 息屏时间改掉；
  恢复 screen_off_timeout 前校验是数字（settings 返回 null 不会写坏）。
- **等待按真实时间计时**：wait / waitstable / waittext 原来按固定步长累加，
  dump 要 1~3s 时实际等待会远超 timeoutSec（waittext 甚至会被上层超时杀掉）——现在都按 date +%s 计时。
- **launch 的 activity 容错**：`.MainActivity`、`com.pkg.MainActivity`、裸类名都能正确定位。
- **record 启动校验进程存活**：screenrecord 立刻失败不再假报 OK=true。
- cur_disp 在包名命中但 display 为空时继续走 locate 兜底；USAGE 串补全。

### 录制（record）
- recordStart 预估体积超过 48MB 回传上限时直接明确拒绝 `record_too_large`（带预估/上限/hint），
  而不是录完拿不回来；recordStop 返回 {ok,file,bytes} 或明确错误码
  （no_recording / record_empty / record_too_large / record_fetch_failed）。

### 宿主（VirtualDisplay.kt）
- 首次截图失败不再把 shotSeen 置位（之前失败后因设备侧 md5 缓存可能一直返回 unchanged，界面永远空白）。
- deploy 的 push 改成临时文件 + mv 原子落盘（写一半失败不留残缺 jar）。

### 页面 UI
- 自动化卡片的协程 scope 随页面销毁取消（原实现每次进出泄漏一个永不取消的 scope）；
- **跑完/停止后按钮立刻可用**（原来必须点「收起」才能再跑）；回到页面自动接上正在后台跑的脚本进度；
- 保存录制脚本失败不再清空录制步骤（错误会显示出来）；
- 元素弹窗每次打开清空上次错误；perform / 状态轮询改用 runCatchingCancellable（取消不再被当成失败）；
- 文本输入提示更新（非 ASCII 会按当前输入法走 ADBKeyboard 广播）；启动后统一由 perform 首次截图（去掉被 busy 挡掉的无用 takeShot）。

---
## 塔菲逆核 v1.8.39 —— 日志触发：有事才跑

### `watchadd / watchlist / watchrm / watchtoggle`

周期巡检是「到点跑」，日志触发是「有事才跑」：

```json
{"action":"watchadd","jobId":"xxx","keyword":"FATAL EXCEPTION","intervalSec":5,"cooldownSec":30}
```

- 每 `intervalSec`（2~300s）取最近 150 行 logcat 匹配关键字（不区分大小写）；
- 命中**新**行（与上次命中行不同）+ 不在冷却期（`cooldownSec`）+ 虚拟屏没有脚本在跑 → 自动 `jobrun` 指定脚本；
- 新增监听先记下「当前最后一条命中行」作基线，不会因尾部历史日志一上来就触发；
- 触发次数 / 上次触发时间 / 上次命中行落盘 `files/vd-jobs/watches.json`，进程重启不丢；
- 后台 daemon 线程（`taffy-vd-watch`）1 秒一跳，按每条监听自己的间隔取日志；
  App 进程存活期间生效，`watchlist` / `watchadd` 自动确保线程已启动。

### 虚拟屏页「日志触发」区

「后台自动化」卡片里新增一段：列出所有监听（关键字 → 脚本、检查间隔、冷却、已触发次数、开关、删除），
点「添加」弹窗填关键字 / 间隔 / 冷却并横向选一条脚本。

### 可测性

- 命中匹配抽成纯函数 `VirtualDisplayScript.pickHit(lines, keyword)`（取最后一条命中、忽略大小写、
  空关键字/空列表返回 null），新增单测覆盖。

## 塔菲逆核 v1.8.38 —— 周期巡检：脚本自己按时跑

### `jobrun` 周期运行（intervalSec / rounds / keepGoing）

不用再每次手点「运行」——一条脚本可以按间隔自己反复跑：

```json
{"action":"jobrun","jobId":"xxx","pkg":"com.demo","intervalSec":30,"rounds":0,"keepGoing":true,"maxSec":1800}
```

- `intervalSec`：轮间间隔秒；`rounds`：总轮数（`0` = 不限，直到 `jobstop` / `maxSec`）；
- `keepGoing`：某一轮失败后是否继续下一轮（默认 `false` = 失败即停）；
- 每轮都从第一步重新跑（变量重置、内置变量刷新），`joblog` 会记「第 N 轮结束，Xs 后开始第 N+1 轮」；
- 轮间等待按 200ms 切片轮询 stop → `jobstop` 立刻生效，不等满整个间隔；
- `jobstatus` 新增 `round / rounds / intervalSec / nextRoundAt`。

### 虚拟屏页：脚本行多了「⟳ 周期运行」

点 ⟳ 弹窗填间隔（秒）、轮数（0=不限）、「某一轮失败后继续」开关 → 开始巡检。
运行行会显示「等待下一轮 · 第 2 轮」，进度、日志、停止按钮照旧；巡检上限 60 分钟。

### 一并修掉 / 加固

- 周期运行的一轮「跑完之后做什么」抽成纯函数 `VirtualDisplayScript.nextRound`（DONE / FAIL /
  NEXT / NEXT_AFTER_FAIL），有单测覆盖成功、失败、keepGoing、无限轮次四种边界；
- 结束报告与 `onRunFinished` 回调在周期模式下只在**整段运行结束**时发一次（不是每轮一条任务记录），
  任务历史仍是一条「虚拟屏 · 脚本名」卡片，摘要带最终轮次的状态。

## 塔菲逆核 v1.8.37 —— 后台脚本进任务历史 + `expect found`

### 深度融合：虚拟屏脚本运行 = 任务记录

后台脚本（无论 UI 跑的、MCP 跑的、还是多智能体编排跑的）结束时会写进任务历史：

- 任务页 / 首页「最近」出现「虚拟屏 · 脚本名」卡片（kind=`vdisplay`，图标 ▶，标签 `VD`），
  副标题是运行结果摘要：`完成 · 6/6 步 · 4.2s` / `失败 · 停在第 3 步 · 1.8s` / `已停止 · 2/6 步`；
- 同一脚本（jobId）复用同一条记录（id=`vd-<jobId>`），重跑只刷新结果与时间，不堆重复卡；
- **不设 currentTaskId** —— 虚拟屏脚本不会顶掉用户当前正在分析的文件；
- 卡片「打开虚拟屏」直接回到虚拟屏页（脚本都在那里，可一键再跑）；
- 桥接在 `VirtualDisplayTaskBridge`（root 包）：core 层只暴露 `VirtualDisplayJob.onRunFinished`
  回调，运行线程 → 主线程写入，回调异常不影响执行器。

### 脚本语言：`expect want=found / notfound`

`waittext` / `ui` 这类「等到了没有」的步骤超时也是 `ok=true`（`found=false`），
原来只能 `expect ok` 判不出来。现在：

```json
[{"action":"waittext","text":"首页","timeoutSec":8},
 {"action":"expect","want":"found"}]
```

`ok/fail` 看步骤成败，`found/notfound` 看上一步的 `found` 布尔（判定抽到
`VirtualDisplayScript.expectPass`，有单测）。

### 一并修掉

- `VirtualDisplayJob.start` 的「占位 + 查忙」原来不在锁里：MCP 线程与 UI 线程同时点运行
  可能两边都看到「空闲」→ 两个脚本抢同一块屏。现在同一把锁内完成，必有一个拿到 `JOB_BUSY`。
- 多智能体 runtime 角色的提示词补上「不写死坐标」：`ui` 取节点清单、`taptext` / `waittext`
  按文字操作，脚本跑完会进任务历史。

## 塔菲逆核 v1.8.36 —— 等文字、看元素：自动化从「盲点」变成「看懂这一屏」

### `waittext`：等某段文字出现（可找到即点）

自动化里最常用的等待其实是「等按钮出来」。原来只能靠 `until stable` 看画面猜，
现在直接按无障碍层级判：

```json
{"action":"waittext","text":"允许","timeoutSec":8,"nth":1,"tap":true}
```

- 设备侧轮询 dump（间隔 0.6s，上限 30s），找到回 `FOUND=1` + `BOUNDS`，坐标由 bounds 现算；
- `tap=true` 找到就地点击 —— 「等出现再点」变成**一次调用**；
- 超时回 `FOUND=0`（不是错误）；全程 dump 不可用才回 `ERROR=dump_failed` —— 两者分清；
- 脚本步骤的 `taptext` 也支持 `wait`（秒）：`{"action":"taptext","text":"确定","wait":6}`。

### `ui` 不带文字 = 这一屏上有什么（`uilist`）

```json
{"action":"ui","limit":60}
```

返回当前页面有文字/描述的节点清单：`text / desc / id / bounds / x / y / label`
（设备侧把几百 KB 的 XML 整理成 `NODE1=…` 键值行再回传，XML 不出设备）。

- 虚拟屏页遥控条新增「元素」按钮：列出这一屏的可读节点，**点一行直接点那个位置**（并录进脚本）；
- 人和 AI 都不用再先截图「猜哪个位置是按钮」；
- 解析逻辑抽到 `core/UiTree.kt`（纯函数，便于单测：bounds 的两种写法、坏行跳过、label 回退）。

### `taptext` 支持 `nth`

同名控件出现多次（列表第 2 个条目等）时用 `nth` 选第几个，默认 1；
dump 匹配改为 `tr` 按节点拆分后再 `sed -n "${N}p"`，不再只能命中第一处。

### 重要修复：工具层把所有失败都盖成了 `ok=true`

`VirtualDisplay` 层用 `ok=false + error=<code>` 表示失败，但 `taffy_vdisplay` 的各个 action
都直接 `ok(...)` 包了一层，`ok()` 会无条件写 `ok=true` —— 后果是：
脚本步骤里的 `taptext` / `tap` / `launch` 失败不会被判失败（脚本静默继续走），
`expect ok` 判断失效、失败现场截图（`withCrashShot`）也永远不触发。
现在统一走 `reply()`：失败原样保留 `ok=false`，并把 `error` 字符串收口成协议要求的对象
（`code/message/severity`）。`deploy` 与 `open` 的分阶段失败同样如实上报。

### 一并修掉 / 加固

- `call()` 遇到 `unknown_action`（应用升级后设备上还是旧脚本）自动重新部署并重试一次，
  而不是把「未知命令」丢给用户；
- `taptext` / `waittext` / `ui` 共用 `ui_find` / `ui_bounds_xy` / `ui_nodes` 三个设备侧助手，
  不再各写一份匹配逻辑（原来 `taptext` 的「第 N 个」永远命中第一处）。

## 塔菲逆核 v1.8.35 —— 不写死坐标：按文字点击

### `taptext`：坐标由无障碍层级现算

写死坐标是虚拟屏脚本最脆弱的地方 —— 换分辨率、换语种、布局下移 20dp 就整段失效。

```json
[{"action":"taptext","text":"设置"}]
```

- 设备侧先精确匹配 `text=` / `content-desc=` / `resource-id=`，再退化成本地包含；
- 从节点的 `bounds` 现算中心点再 `input tap`，所以布局变化不影响脚本；
- 找不到明确回 `ERROR=not_found`，dump 不可用回 `dump_failed`（两者必须分开处理）。

代价是 dump 一次 1~3 秒 —— 它适合放在 `until activity/stable` 之后当「确认页面到了就点」，
不适合每一步都用。

虚拟屏页遥控条新增「按文字」按钮：手动输入文字 → 直接点，并**自动录进脚本**
（录下来的步骤是 `taptext` 而不是坐标，重放同样不写死）。

### 报告能进编辑器

- `jobreport` 支持 `jobId`：取**该脚本**最近一次运行（之前只能取「最近一次全局运行」，
  点 A 脚本可能看到 B 的报告）；
- 定位靠每个 run 旁边的 `.meta.json`（几百字节），不解析含全部步骤的完整记录；
- 报告弹窗新增「编辑器打开」——md 直接进编辑器可以继续批注，而不是在弹窗里看截断片段。

### 一并修掉

- `pruneRuns` 清理时连带删 `.meta.json`（否则元信息会越积越多）。

## 塔菲逆核 v1.8.34 —— 断言到「界面文字」+ 整段重试 + 运行期变量

### `assert type=ui`：断言界面里真有这段文字

前三种画面判据看的是像素，遇到「按钮文案对不对」就无能为力。这一版接了设备侧
`uiautomator dump`：

```json
[{"action":"until","until":"activity","pkg":"com.x","value":"MainActivity"},
 {"action":"assert","type":"ui","contains":"设置"}]
```

- **匹配在设备侧做**，只回 `FOUND=1/0`（层级 XML 几百 KB，回传再 grep 是浪费）；
- dump 失败明确报 `UI_DUMP_FAILED`（`uiautomator` 需要可用的 Accessibility，
  部分 ROM 在虚拟屏上不支持）—— 和「没找到」是两件不同的事，不能混；
- 单次 dump 约 1~3s，适合放在 `until stable` 之后当「最终校验」，不要每步都用。

### 整段重试（`jobrun(retry=N)`）

失败往往是冷启动慢/动画没结束，重跑一次就好了。现在可以让脚本自己重来：

- `retry` 0~3，**整段重跑**但保留同一个 `runId` 与日志（用户看到的是一次运行里的两次尝试）；
- 日志里有 `retry 第 N 次`，报告里也能看到，不会被误当成「一次就成功」。

### 运行期变量覆盖（`jobrun(vars={...})`）

保存时的 `vars` 作默认值，运行时可以覆盖：

```json
{"action":"jobrun","jobId":"abc","vars":{"pkg":"com.other.app"}}
```

同一个脚本跑多个包，不用重存一份。`pkg` 参数也会自动注入为变量（不覆盖显式 `vars`）。

### 失败现场统一

`tool` 步骤失败原来不补截图，现在与普通步骤一致：失败自动截一张附在结果里
（`shot` / `ui` / `log` / `status` 这类本身没有画面意义的步骤除外）。

### 工具面

`taffy_vdisplay` 共 33 个 action（新增 `assert` / `ui`）。`assert` 的 7 种类型里，
`file/size/text/pixel/notBlack/luma` 全在本地判定（零特权调用），只有 `ui` 走设备。

## 塔菲逆核 v1.8.33 —— 脚本能「看见」了：画面断言 + 首页后台状态

### 画面断言（真正验证「页面变了」）

之前脚本只能验证「这一步没报错」，点了没反应也算成功。现在有三条画面判据：

| 类型 | 判据 | 用在哪 |
|---|---|---|
| `notBlack` | 截图不是「几乎全黑」（均值 ≥10 或方差 ≥40） | 视频/DRM 黑屏、白屏未加载时立刻失败 |
| `pixel` | `(x,y)` 的颜色接近 `color`（容差 `tolerance`，默认 24） | 「按钮变绿了」「选中的标签变色了」 |
| `luma` | 亮度均值 ≥ `minLuma`（默认 10） | 「页面确实亮了/暗了」 |

```json
[{"action":"tap","x":540,"y":1800},
 {"action":"until","until":"stable"},
 {"action":"assert","type":"notBlack","path":"{{lastShot}}"},
 {"action":"assert","type":"pixel","path":"{{lastShot}}","x":540,"y":300,"color":"1E9E5A"}]
```

`path` 给文件名（如 `{{lastShot}}`）时按截图目录解析 —— 之前 `new File("cap-x.png")`
会落到 App 的 cwd（`/`），永远读不到。

### 判据统一（精简）

界面层「看起来全黑 → 提示视频/DRM 不可截」的判据原来是 `VirtualDisplayPage` 里的私有函数，
脚本层又要一份 —— 现在统一到 `core/ScreenLuma`，纯计算部分（颜色解析/比较）带 3 条单测。

### 首页「后台脚本运行中」

首页新增一条提示（有脚本在跑才出现）：名称 + `3/8` + 进度条，点击进虚拟屏页。
读的全是进程内状态，**零特权调用**；空闲时 4s 一次、运行中 1.5s 一次。

> 顺手修掉一个自己挖的坑：最初写成「没在跑就退出循环」，但用户从虚拟屏页返回首页时
> `appFg` 没变、`LaunchedEffect` 不会重跑，卡片永远不出现。改为低频常驻轮询。

### 工具面

`taffy_vdisplay` 仍 31 个 action；`assert` 的类型从 3 种扩到 6 种，全部由编排层处理（零特权调用）。

## 塔菲逆核 v1.8.32 —— 后台脚本可见性 + 轮询降载

### 脚本列表显示上次运行

脚本是长期存在的东西，用户需要一眼看出「上次跑成功没有」，而不是每次点开报告才知道：

- 每个脚本副标题追加「上次 完成/失败/已停止 · 3 分钟前」，失败标红；
- 状态写回脚本文件（`lastStatus` / `lastRunAt`），重启后仍在；
- 失败现场截图与完整报告仍留在 `files/vd-jobs/runs/`。

### 提示更准确

`open` / `launch` 这类多阶段动作把失败原因放在 `result` 里，外层只有 `stage`，
原来会退化成「操作失败」——现在显示「「start」阶段失败（原因见下方日志）」，
并会去 `result` 里取真正的原因。

### 降载

- 虚拟屏页状态轮询 2.5s/8s → **4s/10s**：状态是分钟级事件，每次轮询都是一次特权 shell。

## 塔菲逆核 v1.8.31 —— 虚拟屏脚本可编程：变量 / 循环 / 断言 / 报告

### 脚本从「线性步骤」变成「可编程」

| 能力 | 写法 | 说明 |
|---|---|---|
| 变量 | `jobsave(vars={"pkg":"com.x"})` + `{{pkg}}` | 内置 `{{now}} {{date}} {{lastShot}} {{last}} {{lastOk}}` 每步刷新 |
| 赋值 | `{"action":"set","name":"dir","value":"{{lastFile}}"}` | 把上一步产物的路径带进下一步 |
| 循环 | `{"action":"repeat","count":3,"steps":[...]}` | **执行前展开**，最多两层、总步数 ≤200 —— 不会「脚本把自己跑爆」 |
| 断言 | `{"action":"assert","type":"file|size|text",...}` | 判定失败即整段脚本失败，并自动补失败现场截图 |
| 期望失败 | `{"action":"expect","want":"fail"}` | 断言上一步**应该**失败（「点不存在的按钮」这类反例） |

`set` / `assert` / `expect` 由编排层直接处理，**不产生特权调用**，也不受通道可用性影响。
变量替换与循环展开是纯函数（`core/VirtualDisplayScript`），带 5 条单测。

### 运行报告（与编辑器/笔记的衔接）

每次 run 结束落一份 Markdown：`files/vd-jobs/runs/run-<runId>.md`，
含步骤表（action / 结果 / 耗时 / 说明）、截图清单、状态与耗时。

- 新 action `jobreport`：取最近一次（或指定 runId）的报告；
- UI 脚本行的「文档」按钮直接打开 —— 脚本在后台跑完时你往往不在页面上，
  这份报告就是「后台执行」与「事后复盘」之间的桥。

### 顺带修掉 / 收紧

- `flow` 里禁止嵌套 `jobrun/jobstop/jobsave/jobrm/jobs`（与脚本步骤的禁令对齐），
  避免出现「谁在跑」无法解释的状态。
- `pruneRuns` 改为按 `.json` 计数并连带删同名 `.md` —— 原来 json+md 混着数，
  实际只保留了半数的运行记录。
- 可启动应用清单缓存 5 分钟 → 30 分钟（应用安装是低频事件，模型却会反复问「有哪些应用」）。

### 工具面

`taffy_vdisplay` 共 31 个 action。

## 塔菲逆核 v1.8.30 —— 虚拟屏「后台自动化」：不再需要看得见

### 核心变化：脚本化 + 后台执行

虚拟屏现在可以不看了。一整段操作可以存成**脚本**，在后台串行跑完：

| action | 作用 |
|---|---|
| `jobsave` | 存脚本（1~200 步；`jobId` 给了就是覆盖） |
| `jobrun` | **后台执行**，立即返回 `runId`（页面关掉、App 退后台都继续跑）；`waitSec` 可同步等、`template` 直跑模板、`autoStop` 跑完自动停屏 |
| `jobstatus` / `joblog` | 进度与**增量**日志（`sinceSeq`，只传新增） |
| `jobstop` / `jobs` / `jobget` / `jobrm` | 停止（步骤之间生效）/ 列表 / 详情 / 删除 |

脚本两种写法：

```json
[{"action":"start"},
 {"action":"launch","pkg":"com.x"},
 {"action":"until","until":"activity","pkg":"com.x","timeoutSec":20},
 {"action":"until","until":"stable"},
 {"action":"shot","force":true}]
```

```json
[{"action":"tool","name":"taffy_capture","args":{"action":"sniff_start"}},
 {"action":"launch","pkg":"com.x"},
 {"action":"tool","name":"taffy_logcat_crash","args":{"lines":60}}]
```

`action=tool` 是融合的关键：脚本里能调**任何**工具（日志 / 抓包 / 文件 / 导出），
所以「起屏 → 开抓包 → 跑一会儿 → 收包 → 拉崩溃日志」是一条脚本，而不是五轮对话。

### 条件等待：一次调用替掉「sleep + 截图 + 再看」

| `until` | 判据 | 成本 |
|---|---|---|
| `activity` | `dumpsys activity` 里该包成为前台（可指定 Activity 尾名） | 30~60ms/次 |
| `stable` | 连续相同帧累计 ≥ `stableMs`（默认 700） | 一次截图/轮 |
| `change` | 画面开始变化 | 一次截图/轮 |

设备侧新增 `waitact` / `waitstable`（`taffy-vd.sh`），轮询在 shell 里做，
App 侧不再反复起 shell。加载慢时不误判、加载快时不多等。

### 内置模板（`templates`）

- **probe**：起屏 → 启动 → 等前台 → 等稳定 → 截图 → 启动日志
- **triage**：开抓包 → 启动 → 截图 → 系统日志 → 崩溃日志 → 收包
- **cold-start**：停屏 → 起屏 → 启动 → 等前台 → 截图

模板里的 `{{pkg}}` 由调用方替换，`jobrun(template=..., pkg=...)` 一句就能跑。

### 界面

虚拟屏页新增「后台自动化」卡片：

- **录制我的操作** → 手动点几下 → 保存成脚本 → 一键重放（录制状态放进程内，切页不丢）
- **脚本列表**：编辑（直接改步骤 JSON）/ 运行 / 删除
- **模板按钮**：选好应用后一键跑
- 运行进度 + 实时日志（最近 8 条），页面顶部状态条也会显示「脚本 3/8」

### 修复

- **首帧截图拿不到**：设备侧 md5 缓存跨进程保留，App 重启后第一张如果恰好和上一轮
  最后一张相同会被判 `UNCHANGED`。改为进程内首帧强制取图。
- **自动化卡片只在「运行中」显示**：未起屏时也能管理脚本与模板。
- **步骤失败只给错误码**：现在自动补一张失败现场截图，事后能看出卡在哪一屏。
- **`JOB_BUSY`**：已有脚本在跑时直接接管那个 run，不再只丢一个错误码。

### 深度融合

- AI 深度分析（`DEEP_TOOL_NAMES`）加入 `taffy_vdisplay`：分析结论能直接在隐藏屏上验证。
- 多智能体 runtime 角色补 `taffy_logcat_capture`，并明确「可以先 jobsave 再 jobrun 后台跑」。
- 文档 `docs/virtual-display.md` 全部重写这一层。

### 工具面

`taffy_vdisplay` 现共 30 个 action。新增单元测试覆盖模板占位符替换与工具步骤。

## 塔菲逆核 v1.8.29 —— 虚拟屏：绕过限制 + 与抓包 / 日志 / DEX / 编排融合

### 绕过限制（能绕的绕，绕不了的说清楚）

- **锁屏 / 息屏**：新增「保持亮屏」开关 —— `svc power stayon true` + 临时把
  `screen_off_timeout` 拉到最大（原值记录在设备侧，关闭或 `stop` 时自动恢复），
  配合新增的 `wake`（`KEYCODE_WAKEUP` + `wm dismiss-keyguard`，无密码时生效）。
  这是「锁屏时虚拟屏被 Keyguard 盖住」唯一不需要改系统的绕过方式。
- **非 ASCII 输入**：`text` 现在先看当前输入法 —— 是 ADBKeyboard 就走
  `ADB_INPUT_B64` 广播（UTF-8），中文可以直接输入；不是则返回
  `NON_ASCII_INPUT_UNSUPPORTED` 并给出两条可执行路径，不再静默失败。
- **视频 / 游戏 / DRM 黑屏**：不可绕（secure content 只走 secure display），
  但会**自动识别**：截图按 32×32 网格采样算亮度均值与方差，几乎全黑时直接提示
  「建议改前台操作」，避免误以为是自己点错了。

### 少一次调用

- **`snapshot`**：状态 + 任务一次取回 —— 页面轮询从「两次特权 shell」降到一次。
- **`flow`**：一次调用串行执行 ≤20 步（单步失败不中断，返回 `failedAt` 与每步关键结果），
  配合截图 md5 去重与 `wait`，「点 → 等 → 看 → 再点」压到 1~2 次往返。
- 保持亮屏状态改为**设备侧回读**（`STAYON=`），页面重建 / 切页回来不会显示成「关」。

### 与其它功能融合

- 虚拟屏页选定应用后，直接有 **抓包 / 该 App 日志 / DEX·APK** 三个入口 ——
  运行时（虚拟屏）+ 网络（抓包）+ 日志（logcat）+ 静态（DEX）在同一个上下文闭环。
- 多智能体编排新增 **runtime 角色**（`taffy_vdisplay` / `taffy_capture` /
  `taffy_logcat_collect` / `taffy_logcat_crash` / `taffy_app_info` /
  `taffy_device_info` / `taffy_file`），`plan` 新增 `n6-runtime` 节点（依赖 recon，
  汇总节点自动聚合）—— 「在虚拟屏里跑起来看看」可以成为编排中的一环。

### 工具面

`taffy_vdisplay` 现在 28 个 action：
status / snapshot / start / stop / open / launch / tap / longpress / doubletap /
swipe / key / text / shot / wait / tasks / parktask / park / takeover / where /
apps / screenon / wake / ime / record / info / diag / log / deploy。

## 塔菲逆核 v1.8.28 —— 虚拟屏第二轮：任务栈 / 等画面变化 / 录屏 / 全屏预览

### 省流量、省往返（本轮重点）

- **截图 md5 去重**：`shot` 默认比较上一帧的 md5，画面完全相同只回 `{"unchanged":true}`，
  不再回传整帧（一帧 1~1.5MB）。自动刷新时绝大多数帧是静止的 —— 静止画面几乎零传输。
  需要强制取图时传 `force:true`。
- **新增 `action=wait`**：在设备上轮询（400ms）直到画面变化，只回传变化后的那一帧。
  AI 端「点一下 → 等加载 → 看结果」从 `shot / sleep / shot` 多次往返变成一次调用，
  上限 30s，超时返回 `changed:false`（说明操作没生效或页面是静态的）。
- 轮询自适应：运行中 2.5s、已停止 8s；任务列表 6s 且只在运行 + 前台时跑。

### 能力

- **`tasks` / `parktask`**：列出虚拟屏上的全部任务，可逐个搬回主屏
  （以前只能整屏 park）。
- **`longpress` / `doubletap`**：设备侧合并连发（同点 800ms / 间隔 120ms），省一次往返。
- **`record start/stop`**：`screenrecord --display-id` 录屏，默认 60s / 4Mbps，
  停止时把 mp4 取回本地（设备侧文件删除）。

### UI

- 画面工具条改为自适应 `FlowRow`：返回 / Home / 最近 / 电源 / 输入 / 等变化 / 全屏 / 录制。
- 新增**全屏预览**：双指缩放（1~8×）+ 平移 + 复位。
- 新增**虚拟屏任务卡**：任务列表 + 逐个停放。
- 截图元信息常显（分辨率 / 大小 / 录制文件名）。
- **「试一下」一键演示**：部署 → 启屏 → 打开系统设置 → 截图，第一次使用就能看到效果。

### 修复

- 应用清单改用 `queryIntentActivities(intent, 0)` 并过滤 `activityInfo.enabled`：
  原来的 `MATCH_ALL` 会把被停用的组件也列出来，用户选了「启动」只会得到 `ActivityNotFound`。
- 恢复上一轮替换代码块时误删的 `open()` / `allApps()`（CI 抓到）。
- `mode` 参数的 schema 写法修正（`"mode".oneOf(...)`）。

已知限制不变：锁屏/息屏失效、视频/游戏/DRM 黑屏、`input text` 仅 ASCII、
Android 9 及以下不支持 `input -d`。

## 塔菲逆核 v1.8.27 —— 隐藏虚拟屏：在后台跑 App，用截图当遥控器

### 能力

- **整合 vdisplay-android 方案**（MIT）：以 root 或已授权 Shizuku 的 shell 身份创建
  `VIRTUAL_DISPLAY_FLAG_PUBLIC` 隐藏显示器，把任意应用 `am start --display` 投上去运行，
  全程不占用用户正在使用的主屏。尺寸与 DPI 按主屏真实 metrics 自适配，**不写死**。
- **一体化控制面**（`assets/vdisplay/taffy-vd.sh`，本仓库原创）：启停、投放、
  点击 / 滑动 / 按键 / 文本注入、截图、停放（park，搬回主屏不抢前台）、
  接管（takeover，搬回并置前）、诊断。所有输出统一为 `KEY=VALUE`，
  不再让 App 去解析 `dumpsys` 自由文本。
- **新 MCP 工具 `taffy_vdisplay`**（17 个 action）：status / start / stop / **open** /
  launch / tap / swipe / key / text / shot / park / takeover / where / apps / info / diag / log / deploy。
  `action=open` 一次完成「启屏 → 投放 → 等首帧 → 截图」，AI 端少两次往返；
  `pkg` 作为可选尾参时输入注入会**自动跟随**该应用当前所在的显示器。
- **新页面**（设置 → 逆向分析 → 虚拟屏）：状态卡、启停、应用选择器（可搜索）、
  **截图当遥控器**（点 = tap、拖 = swipe，坐标按图缩放换算）、返回 / Home / 文本、
  自动刷新开关、停放 / 接管、宿主日志；无 root/Shizuku 时一键跳权限页。

### 性能与卫生

- 截图路径：设备侧 `screencap` → base64 **分块**回传（160KB/块，避开 binder 1MB 事务上限）
  → App 侧拼装落盘 → 设备端立即删除。**全程不经过 /sdcard，不产生相册残留**；
  本地目录按工作区归位（`taffy-out/vdisplay`），只保留最近 40 张。
- 宿主与脚本按资产 sha256 指纹部署；脚本被清理（exit 127）时自动重部署。
- 状态轮询只在 App 前台进行，切后台即停；自动刷新默认关（3s 一张，与手动操作互斥）。
- 应用清单 5 分钟进程内缓存；日志行数统计修正。

### 已知限制（不隐瞒）

- 锁屏 / 息屏时完全失效（Keyguard 会盖住虚拟屏）。
- 视频、Unity/UE 游戏、DRM 内容在虚拟屏上黑屏；文本类应用正常。
- `input text` 仅支持 ASCII（中文请用 intent 直达或 ADBKeyboard）。
- Android 9 及以下不支持 `input -d`（点击注入会返回明确错误）。
- 虚拟屏上的 App 与主屏是同一份数据、同一个账号 —— 不是隔离环境。

`vd.jar` 为上游 MIT 组件，原样打包、未修改，版权声明见
`app/src/main/assets/vdisplay/NOTICE.md`。

## 塔菲逆核 v1.8.26 —— 统计页能回答「哪个工具慢」、启动不再解析磁盘

### 运行统计：三种口径，不只是调用数

- 之前页面只展示调用次数（聚合数据里的 `avgMs` / `maxMs` 在转 `Triple` 时被丢掉了），
  于是「哪个工具慢」这个统计页最该回答的问题反而看不到。
- 现在每行带**平均耗时**，并可在 **按调用 / 按耗时 / 按失败** 之间切换；进度条按所选口径归一，
  耗时行对「峰值 ≥ 1s」的工具用橙色标出，一眼能看出谁在拖时间。
- 仍是同一份 `ToolStats` 快照，无额外开销。

### 启动：主线程不再做磁盘 JSON 解析

- `ToolStats.attachContext` 原来同步 `loadFromDisk()`（在 `Application.onCreate` 里跑），
  现在改到后台线程；读完之后聚合与最近调用自然可见，这段期间的新调用照常进内存表。
- 并发安全：后台加载改为**合并**语义 —— `stats.putIfAbsent` 不覆盖本次进程已经记录的计数，
  最近调用也是「磁盘里的旧记录 + 本次的新记录」取最后 40 条，不会被清空。

## 塔菲逆核 v1.8.25 —— 调用骨架进界面、白名单压过 lean、dotnet 分派内联

### 调用骨架：从「看参数表」到「复制就能调」

- 新增 `ToolExample`：schema 缓存 + 必填项按类型渲染成 `name(必填=占位)`，
  `taffy_tool_find` 的 `example` 与 App 内工具详情**共用同一份实现**（不再两处各写一遍）。
- 工具详情弹窗新增「调用骨架」卡片 + 一键复制：复制后直接粘给模型或终端即可，
  比对着参数表手抄快得多。

### 白名单真正压过 lean

- 修正优先级：`toolAdvertiseNames` 里**精确点名**的工具不再被 lean 折叠。
  之前点名 `taffy_text_convert` 这类 `generic` 工具，仍会被 lean 藏起来，看起来像「白名单没生效」。
- 顺序现在是：禁用 > META 恒保留 > 名字白名单 > lean > 分类收窄。

### 精简：dotnet 分派去掉一层

- `taffy_dotnet` 网关原先绕 9 个「只为分派存在」的薄 handler（各带一份重复 schema），
  现在直接调引擎：**−155 行**，行为与参数映射逐项对齐（token 解析、edit_il / edit_string 的必填会话）。

### 测试

- 新增 `ToolExampleTest`（3 条）：按类型渲染占位、无必填只给名字、schema 缓存；
- `ToolAdvertiseTest` 增加「白名单压过 lean」用例。

> 期间踩到并修掉一个测试自身的坑：`ToolExample` 按工具名缓存 schema，
> 用例若共用同一个假工具名会互相污染 —— 现在每个用例用不同名字。

## 塔菲逆核 v1.8.24 —— 工具名打错能自愈、lean 语义修正

### MCP：一次失败就能自愈

- 未知工具的错误体不再只有一句名字：新增 `didYouMean`（最多 3 个候选）与 `nextActions`
  （改用候选名 / 用 `taffy_tool_find` 检索）。候选按**编辑距离 + 前缀 + 子串**算，
  大小写、`-` 与 `_` 混用、漏写 `taffy_` 前缀都能认出来。
- 三处入口统一：服务端 `callToolPayload`、脚本里的 `tool()`、`taffy_tool_find` 零命中。
- 工具清单页搜不到时同理给出「是不是要找：…」，不再只是「换个关键词」。

### 修正：lean 的语义之前是反的

`leanTools` 的意图是「收起与逆向无关的工具」，但实际配置正好相反：

- `taffy_decrypt_xor`（字符串解密，逆向常用）被标成 `generic` → 默认被折叠，且分类是 `device`，
  连「逆向通用」档位也排除它；
- 而剪贴板 / 发通知 / 权限查询这类纯设备工具反而留在默认列表里。

本版修正：XOR 归入 `analyze` 且不再折叠；剪贴板、发通知、`check_permission`、`permission_state`
改为 `generic`（默认折叠，**仍可按名调用、也仍能被 `taffy_tool_find` 检索**）。

### 测试

新增 `ToolNameSuggestionTest`（8 条）：转置/缺前缀/分隔符变体/子串命中/乱码不猜/上限 3/
错误体形状/lean 语义（XOR 不被折叠、设备工具被折叠）。

## 塔菲逆核 v1.8.23 —— 精简死代码、工具检索给出调用骨架、白名单可手编

### 精简（删掉的都是全仓 0 引用，已用 .kt / .java / 单测三向核对）

- 删除 `core/EditorDoc.kt`（`EditorDoc` + `TextDiff`，CM6 换芯时的双轨文本遗留）
- 删除 `core/PublicReachability.kt`
- 删除 `ObfuscVerdict`（`ObfuscDetector` 早已改为直接产出 JSON，这个模型类只剩声明）
- 删除 `DBusField`（D-Bus 头字段改用 `Map<Int, String>` 之后无人使用）
- 删除 `SetupTarget`、`statusError`、`launchWorkspaceAnalysis`、`loadWorkspaces`、`loadSoSources`
  （分别被向导重写、语义色改名、工作区分析重构取代）

### MCP：发现 → 调用的最后一步也做薄

- `taffy_tool_find` 每条结果新增 `example`：一条可直接照抄的调用骨架
  （形如 `taffy_so_open(path="…")`，必填参数按类型给占位）。之前只给 required 名字，
  模型仍可能写错键名/类型；现在连这一步都不用猜。
- schema 按工具名缓存，`required` / `example` / `inputSchema` 复用同一份：
  连续检索（`schema=true` 批量取参数）不再为每条命中重建一遍 schema。

### 设置：白名单可以手编了

- 「工具广告范围」新增**名字白名单**输入框 + 应用/清空。档位覆盖常见场景，但「我就要这 10 个」
  过去只能改配置文件；现在有入口。
- 应用白名单时自动清空分类：两个开关是「白名单优先」的关系，不清空会出现
  「勾了分类却看不到任何变化」的困惑；反过来勾分类也会自动撤掉白名单。
- 名单里写了不存在的工具会红字提示（`unknownNames`），不会静默少工具。

## 塔菲逆核 v1.8.22 —— 档位标签不再写死数量

### 修正

- 「核心 / 最小」档位的标签去掉了写死的数字：名单是活的，`file` 相关工具合并成 `taffy_file` 网关后
  核心名单从 14 变 12，标签却还写着 14 —— 与 chip 上自动显示的实测条数自相矛盾。
  现在标签只写名字，**条数一律由 `ToolAdvertise.count` 现算**（设置页与工具清单页同一口径）。

### 顺带

- 名单档位的注释补齐「为什么是这几个工具」，后续加/删工具时按闭环（打开 → 读 → 伪 C / 改 → 关）判断即可。

## 塔菲逆核 v1.8.21 —— 工具瘦身新形态（核心 / 最小名单档位）、广告判定统一、发现层按热度

### MCP：工具数量还能再精简，但方式换成「精确点名」

上一版靠分类收窄，最细也只能切到 40+ 个（`analyze` 一类就占 40 多个工具），对「客户端只允许 10~20 个工具」
的场景仍然不够。本版新增**名字白名单**（`toolAdvertiseNames`，优先于分类）：

- 新增两个名单档位：**「最小」**（打开 / 读指令 / 读 hex / 读文件 / 关闭 / 工具检索，共 6 个）与
  **「核心」**（打开 / 关闭、ELF 概览、读指令、读 hex、控制流、交叉引用、伪 C、按字节搜索、改字节、文件网关，
  共 12 个）。多数客户端一次就塞得下，且是一条**能跑完的分析闭环**。
- 白名单优先于分类：非空时以它为准（勾分类不会悄悄失效——改动分会自动撤掉白名单）。
- 名单里写了不存在的工具**不再静默少工具**：设置页与 `taffy_tool_find` 都会把不认识的名字列出来。
- 档位 chip 上直接显示**各档实测条数**（切换前就知道代价），工具清单页顶部也能就地切档，不必绕去设置页。

结论没变：**物理删工具名是负提升**（已有客户端会 `TOOL_NOT_FOUND`），收窄 + 发现工具才是正解。

### MCP：广告判定收成一处（并修掉一个真 bug）

禁用 / lean / META 恒保留 / 白名单 / 分类，五条规则原先在四处各写一遍（服务端 `tools()`、统一模式清单、
设置页计数、工具检索的 `advertised` 标注）。本版抽成 `ToolAdvertise` 单一判定：

- 修复：**统一工具模式**的清单没有跟随分类收窄，收窄到非 apk 时仍列出桥接的 APK 工具 → 客户端照着清单调用会被拒；
  现在与 `tools()` 共用同一条桥接门控。
- 修复：`tools/list` 的 `_meta` 只报分类口径，白名单模式下数字对不上；现在按实际生效的那一套报
  （`advertiseNames` + `hiddenByName`）。
- 修复：`builtInToolsAlwaysAdvertised` 漏了白名单开关，收窄后仍对外声称「全量目录」。
- 修复：工具详情弹窗只在「已禁用」时提示不可见；被收窄掉的工具现在会明确写「不在客户端列表（仍可按名调用）」。
- 新增 `ToolAdvertiseTest`（10 条）：钉住 META 恒广告、白名单优先、禁用优先、档位与真实目录不脱节、
  core 名单闭环、档位反查自洽。

### 发现层：`taffy_tool_find` 按本机热度排序

- 新增 `sort=relevance|recent|heavy`：`recent` 按本机调用次数 + 最近调用时间排序（收窄后「我平时用什么」
  比「背名字」可靠），并回填每条工具的 `calls` / `avgMs` / `lastUsedAt`。
- `preset=list` 现在每档附带 `toolCount`（切换前可比较），并返回 `activePreset`。
- `required` 参数列表按工具名缓存：连续检索不再为每条命中重建一遍 schema。

### 性能

- `tools/list` 与统一模式的缓存键改用**桥接工具指纹**（`ApkMcpBridge.mergedSignature()`）：
  旧实现每次请求都 `mergedTools()` 复制一遍全部桥接 ToolDef 只为算 hashCode，桥接上百个工具时是纯白开销；
  统一模式命中缓存时连复制都不再发生。
- `ToolAdvertise` 的收窄判定只有一份，工具清单/设置页的计数不再各自 split 分类串。

### 其它

- 「工具广告范围」的说明文案补齐：收窄只影响 `tools/list`，被隐藏的工具仍可按名调用、仍能被
  `taffy_tool_find` 检索到（避免误以为功能没了）。
- 设置搜索关键词补 `白名单 / names / 核心 / core / 档位 / preset`。

## 塔菲逆核 v1.8.20 —— 广告档位一键切换、统一模式同口径、APK 内直读 dex

### MCP：广告范围从「勾分类」变成「选档位」

- 服务配置 →「工具广告范围」新增 5 个快捷档位：**全部 / 逆向精简 / 仅 SO / 仅 APK / 最小**，
  一键写入分类设置（仍是同一份 `toolAdvertiseCategories`，不会出现两套状态）。
  实测广告数从 ~121 可收到 30 左右（仅 SO / 仅 APK），最小档约 15。
- 档位分类已按真实分类表校准（去掉不存在的 `soanalyze`，补上 `emulate/dynamic/diff/decompile`）。

### MCP：收窄口径全链路一致

- **统一工具模式**（`taffy_unified`）描述里内嵌的工具清单，现在与 `tools/list` 用同一套规则
  （禁用 / lean / 分类收窄），不再出现「描述里列了 121 个、实际调用被拒」或白吃上下文。
- 收窄到不含 `apk` 的分类时，**桥接的 APK 工具不再广告**（否则「仅 SO」档还会冒出一堆 APK 工具）。
- App 内清单的「客户端可见 N」与服务端 `tools()`、`taffy_tool_find` 三处计数统一（META 永远保留）。

### `taffy_tool_find` 再升级

- 新增 `preset=all|re|so|apk|min`：按档位过滤；`preset=list` 直接返回档位清单。
- 新增 `advertisedOnly=true`：只列当前真正会被客户端看到的工具（调试广告范围）。
- 输出新增 `advertisedCount`（当前广告总数），每条结果的 `advertised` 与服务端同口径。

### 任务口径修复

- 首页「最近」与任务页两个分组改为**按 `updatedAt` 降序**：标记完成 / 重新打开会刷新时间，
  但 `tasks` 列表本身不重排，之前会出现「最近」里排的不是最近的、刚处理的任务看起来没生效。

### 性能

- `taffy_api_resolve` / `taffy_string_xref` 解析 APK 时改用 `MultiDexContainer` **直接在 APK 内读 dex**：
  旧实现把每个 dex 复制成临时文件（大包 5+ dex 多拷一份数据，还要靠 temp 清理），失败自动回退旧路径。
- `LogcatTools` 崩溃块解析、`UnpackManager` 的 `ps`/`maps` 逐行切分正则提为常量（几万行解析不再逐行编译）。

### 其它

- 设置搜索关键词补齐 `lean / 广告 / advertise / 收窄 / 工具数量`，新功能能被搜到。

## 塔菲逆核 v1.8.19 —— 广告范围可控、工具检索升级、热路径正则与 JSON 复用

### MCP：工具「数量」终于可以按需收窄（隐藏 ≠ 禁用）

- 服务配置页新增「工具广告范围」：一个 lean 开关 + 按分类多选（不选 = 全部），并实时显示
  `当前广告 X / Y 个工具`。收窄只影响 `tools/list` 的条数，**不删能力**：
  被隐藏的工具仍可按名调用，也能用 `taffy_tool_find` 搜到；改动立即生效。
- `_meta` 补 `leanTools` / `hiddenByLean` / `advertiseCategories` / `hiddenByCategory` 四项口径，
  客户端不会再把这些当成「能力缺失」。
- 分类收窄时 **META 类永远保留**：否则收窄到「apk」会连 `taffy_tool_find` 一起隐藏，
  被隐藏的工具就没有发现入口了。
- 新增设置项 `toolAdvertiseCategories` 已接入备份/恢复与 `taffy_app_config` 的扁平键，
  AI 也能直接改。

### `taffy_tool_find` 升级

- 新增 `schema=true`：直接返回命中的完整 `inputSchema`（渐进披露——先查再调，
  `tools/list` 可以更瘦；此时 limit 上限 10）。
- 每条结果新增 `advertised`：明确告诉调用方「这个工具现在客户端看得到吗」，
  便于解释「能搜到但列表里没有」。

### 性能：把「每条都得重算」的东西提到循环外

- `LogcatTools`：正则原来写在逐行 filter 里（几万行日志 = 几万次正则编译，写错还会被静默
  当成「全部不匹配」）→ 只编译一次；非法正则直接返回明确错误。
- `HeuristicDecompiler`：寄存器/内存偏移等 8 条正则在逐指令循环里构造 → 提为常量。
- `ElfOverviewBuilder`：8 条加固特征正则在 `any/count` 的 lambda 里逐符号构造 → 提为常量。
- `EngineRuntimeRead.cleanDisasmLines`：两处逐行 `Regex(...)` → 提为文件级常量
  （一次反汇编清洗可能几万行）。
- `McpHttpServer`：`toolUsageGuide()` / `serverDiscovery()` 全静态却在每个请求重建 → 缓存；
  统一工具模式的描述（内嵌整份工具清单）按配置缓存；`wrapToolResult` 先判断再决定是否
  做 `\/` 全串替换（MB 级结果不再多复制一遍）。

### 修复

- `CallGraphTool`：`m.implementation!!.instructions` 改为先取局部变量再判空
  （abstract/native 方法没有实现体，`!!` 会直接 NPE）。
- `McpToolListView` 副标题口径：只要开了 lean / 分类收窄 / 有禁用项，就同时显示
  「客户端可见 N」，避免 App 内全量清单与客户端看到的数量对不上。
- 工具详情弹窗新增「复制 JSON Schema」，接第三方客户端时不用手抄参数。

### 说明

- 本轮没有删除任何工具名。目录里 apk/dex/elf/so 等族已经是「网关 + 子处理器」形态
  （子处理器不进 `tools/list`），物理删名会让已配置客户端直接 `TOOL_NOT_FOUND`，
  属于负提升；收窄交给上面的开关。

## 塔菲逆核 v1.8.18 —— 工具检索、任务状态闭环、传输压缩与一批口径修正

### MCP：更好找、更省带宽

- 新增 `taffy_tool_find`（工具发现）：按关键词 / 分类 / `/正则/` 检索工具，返回名称、分类、
  是否重型、**必需参数**与一句话说明。工具多到记不住名字时不必让模型先背完整份 `tools/list`；
  开启 `leanTools` 后被折叠的工具也能靠它找回来。结果按「名字精确 > 前缀 > 包含 > 仅描述命中」排序。
- `tools/list` 响应启用 gzip/deflate 压缩：160+ 工具的 schema 单次 150~250KB，压缩后通常 <20KB，
  走局域网/远程的客户端首字节与流量都明显下降。SSE（`text/event-stream`）显式排除压缩，
  避免小块被缓冲成「连上了但一直没消息」。
- `leanTools` 折叠透明化：`_meta` 新增 `leanTools` 与 `hiddenByLean`（被折叠的工具数），
  客户端不会再把「折叠」误判成「能力缺失」。
- 禁用集合在 `tools/list` 里只解析一次（原来每个工具各切一遍字符串，缓存未命中时是 143 次白开销）。

### 任务：状态真正闭环

- 卡片新增「标记完成 / 重新打开」，多选模式新增批量条（标记完成 / 重新打开 / 删除，按选中项的实际状态
  启用，并在提示里回**实际变更条数**）。此前 `completeTask` 只有实现、没有任何入口，任务一旦完成
  就再也回不到进行中。
- 当前任务持久化：重启后回到上次停留的任务，而不是一律取「第一个 active」——多任务并行时
  原来会悄悄换掉当前任务，「继续分析」打开的就不是用户以为的那份。
- 「继续任务」与「重新打开」统一到同一实现，避免两处状态口径分叉。
- 列表筛选时副标题给出「筛选出 N 条 / 共 M 条」，不再只显示筛选后的数字。

### 首页「最近」

- 只铺最近 6 条（原来把全部任务都组合进横向 `Row`，任务一多首屏就变成很长的滚动条）。
- 长按卡片：复制主文件路径 / 删除任务记录（含 Toast 反馈），不必为此跳一次任务页。
- 去掉卡片 1dp 描边，与任务页/分析页的「surfaceVariant 分层」保持一致；KDoc 与「点击=直接继续」
  的实际行为对齐。

### 工具清单

- 工具详情弹窗显示「可用 / 已禁用」状态与影响说明，并可直接启用/禁用，改完列表与统计立即刷新。
- 禁用态由列表统一算一次、逐行下发：原来每行都 new 一个 `SettingsStore` 读 prefs，首屏 143 次。
- 分类 chips 改单行横滑（8 个 chip 在手机上会折成两行），搜索框加清空按钮。
- 「只看已禁用」且确实没有禁用工具时给对应空态，而不是误导成「换个关键词」。

### 分析页

- 搜索历史 chip：长按删除单条 + 「清空历史」；改用自绘 `Surface` + `combinedClickable`，
  避免 `AssistChip` 的点击与长按手势互相抢占。

### 导出中心

- 新增按扩展名过滤（CSV / JSON / PNG …，带各类型数量），与文件名过滤叠加。
- 过滤时标题给「导出文件 · 显示 / 共」，避免看到 2 条以为其它导出被删。

### 设置 · 工具统计

- 最近调用从 12 条扩到 20 条，并补上「只看失败 N」筛选（排障时最常做的就是找红叉）。

### 修复

- 归档工具写快照时用的工具名是 `taffy_archive_edit`，与实际工具名（`taffy_archive_add` /
  `_delete` / `_rename`）不一致，导致 `taffy_edit_snapshot` 按工具名查不回这些快照；已改为按真实工具名登记。
- `Tools/tests`：新增/调整的代码全部通过单元测试与架构门禁。

## 塔菲逆核 v1.8.17 —— 任务筛选、导出中心整理、工具清单禁用筛选、全仓结构自检

### 任务页：按类型筛选 + 搜索

- 顶栏下方新增搜索框（按任务名 / 文件名）与类型 chips（全部 / APK / SO），
  进行中与历史两个分组共用同一套筛选。
- 筛选后为空不再显示「还没有任务」（误导），而是「没有匹配的任务」+ 当前条件 + 一键「清除筛选」。

### 工具清单：配合禁用管理

- 新增「只看已禁用 N」筛选 chip（有禁用项时才出现），禁完可以直接在清单里核对。
- 副标题口径：`共 N 个工具 · 禁用 M` / 只看禁用时显示 `已禁用 N 个`，不再把两种情况混成一个数字。

### 导出中心：文件多了也能找

- 导出文件区新增按文件名过滤；无匹配时给「清除过滤」空态（原来只判断「一个文件都没有」）。
- 新增「清空」按钮（二次确认，只删导出目录里的文件，不动工作区原文件）。
- 文件行仍是：名字 · 大小 · 打开 / 分享 / 删除。

### AI 对话：长按自己的提问复制

- 用户气泡长按 → 复制原文 + Toast（不再需要手动选中文字）。
- 历史对话列表里当前会话标题用主色高亮（同名/近似标题容易点错）。

### 统计页：只看失败的调用

- 最近调用改为显示 20 条，并新增「只看失败 N」筛选 chip——排障时不用在绿勾里找红叉。
- 行点击仍可看完整参数与错误全文、一键复制排障文本。

### 全仓结构性自检（低风险项）

- 新增本地「顶层声明嵌套深度」检查并跑全仓：**0 个文件存在函数被误嵌套**
  （唯一报错项是三引号 raw string 的已知解析限制，不是代码问题）。
- 未使用 import：**0 条**；零引用私有函数：**0 个**；行尾空白：仅剩一个刻意保留 raw string 缩进的文件。
- 本轮全部改动文件均通过括号配平 + 嵌套深度双检，再推 CI。

## 塔菲逆核 v1.8.16 —— 禁用工具可管可用、任务多选、长按菜单、搜索历史

### 禁用工具：从「手打名字」到「能看见、能管理、能确认生效」

- 设置 → 编辑校验与审计 → 禁用工具：新增「管理…」对话框（搜索框 + 勾选列表，实时显示
  「已选 N 个 / 共 M 个」），并直接列出「已禁用 N 个：a, b, c」与「全部恢复」。
  原来只有输入框 + 两百多项的下拉菜单，勾了什么全靠记忆。
- 工具清单里被禁用的工具在行上直接标「已禁用」（meta 行前缀），不用去设置页对照。
- 设置根页运行态卡片：工具数后面追加「· 禁用 N」——总数与可用数的口径分开显示。

### 任务：多选批量删除

- 顶栏新增「选择」：进入多选后每张任务卡可勾选（底部按钮自动禁用防误触），
  顶部显示「已选 N」+「删除」+「完成」，删除前二次确认。
- `WorkspaceState.deleteTasks(ids)` 一次 persist 删多条；若当前任务在被删集合里，
  指针一并清空（避免「继续」指向不存在的记录）。
- 首页「最近」卡片显示「上次视图 · 多久前」（如「伪C · 3 小时前」），继续前就知道停在哪。

### 列表长按：统一动作菜单

- 符号 / 导入 / 字符串 / 重定位 / 依赖库 / 函数 / 交叉引用 / JNI 配对等所有卡片列表，
  长按统一弹出菜单：**复制名称 / 复制地址 / 复制「地址 + 名称」**，各自带 Toast 反馈。
- 之前只有部分列表能长按、且只能复制拼好的一串，想要单独地址还得手动删。

### 搜索：跨会话历史 + 范围口径

- 搜索对话框新增「最近搜索」chips（最多 8 条，去重置顶，持久化），点一下直接填入。
- 「全部」搜索进行中会显示覆盖范围（函数 / 符号 / 字符串）；每个类型只扫前 3000 条时
  明确提示「结果可能不完整，可改用具体类型」。

### 最近调用：客户端也能查

- `taffy_meta_info(action=stats)` 的返回里新增 `recent` 数组（最近 20 条：工具名、耗时、
  参数摘要、错误），聚合统计之外可以直接看到「刚才那次为什么失败」。
- 参数摘要仍由 `ArgSummary` 生成，`key/token/secret/...` 一律打码。
- 统计页「最近调用」详情对话框可一键复制成排障文本；标题口径修正为「新 → 旧」。

### 性能与稳定性（低风险项）

- 日志「保存 .log」：拼串、脱敏、落盘全部移到 IO 线程（几万行日志不再卡主线程），
  Toast 回主线程提示。
- 抓包页空态、分析页导出中心空态、结果页空态统一为 `EmptyState` / `AnalysisEmptyState`。
- 地址查看器加入「更多视图」索引（原来只在顶栏 ⋮ 菜单里）。
- 修复上一版引入的括号错位（`AnalysisCardList` 多一个 `}`），并把这些结构问题
  用本地「顶层声明嵌套深度」检查脚本提前拦下。

## 塔菲逆核 v1.8.15 —— 三个真 bug、任务记忆、会话管理、全仓规范清理

### 修掉三个「写了但没接线」的真 bug

- **设置里禁用的工具从来没生效**：`disabledTools` 只在设置页读写，MCP 服务端从不过滤。
  现在 `tools/list` 不再广告被禁工具、`callTool` 直接拒绝（`TOOL_DISABLED`），
  工具缓存 key 也带上禁用清单（改了立刻失效，不用重启服务）。客户端缓存旧列表也绕不过。
- **Bore 隧道的「连接总超时」从未启动**：`startConnectTimeoutChecker` 定义完整但没有任何调用点，
  TCP 连上而服务器不回 Hello 时只能靠 10s 握手超时兜底。现在 connect 时启动（60s 总超时）、
  握手成功/停止时取消，重复 connect 先取消上一轮。
- **换文件后「根展开」静默出空图**：调用图的根函数名是 `rememberSaveable`（不按工作区分桶），
  切到新 SO 后仍拿旧函数名去解析。现在按 workspaceId 分桶。

### 任务：记住上次停在哪，一处可复制路径

- `TaskRecord.lastView`：进分析页切视图时记录（只在变化时写盘，不频繁 IO），
  「继续分析」直接回到上次的视图，不用每次从头点导航。
- 任务卡新增「上次 函数/伪C/CFG…」标签（复用导航短名，中英一致）。
- 任务卡新增「复制主文件路径」按钮——「继续」打不开时第一件事就是核对记录的路径。

### AI 对话：会话重命名 / 置顶 / 删除

- 每个会话行右侧 ⋯ 菜单：置顶（列表最前，不受时间影响）、重命名（对话框，80 字上限）、删除。
- 会话模型新增 `pinned` 字段（落盘兼容旧文件，缺省 false）；列表排序 = 置顶优先 → 更新时间。

### MCP 最近调用：看得到参数，也看得到错误全文

- 记录里新增「参数摘要」：`键=值` 一行，值截断 60 字，`key/token/secret/password/auth/cookie`
  等键一律打码（新增 `ArgSummary`，纯逻辑 + 6 条单测）。
- 统计页最近调用点任意一行 → 详情对话框：时间、耗时、结果、完整参数、完整错误，并可一键复制成
  可粘贴的排障文本。
- 口径修正：列表实际是「新 → 旧」，标题原来写成「旧 → 新」；「工具 N」改为「调用过的工具」
  （原来容易被读成工具总数）。

### 搜索：地址直达、去重、上限说明

- 搜索结果本身是地址时，点击直接进「地址查看器」（原来会当成函数名打开，必然为空）。
- 关键词形如地址（`0x…` 或含 a-f 的 hex）时，结果区上方给一条「去地址查看器」直达按钮。
- 「全部」搜索合并结果按 key 去重（symtab/dynsym 同名符号会重复）。
- 口径：每个类型只扫描前 3000 条，触顶时明确提示「结果可能不完整，可改用具体类型」，
  不让「搜不到」被误解成「不存在」。

### 空态统一

- `EmptyState` 支持自定义内容（`content` 槽）：AI 对话空态保留建议卡片、换成统一图形+标题+说明。
- 任务页空态从手绘 📭 改成 `EmptyState`（带「去分析页选文件」主操作）。
- 分析页「结果」空态从一行居中文字改成 `AnalysisEmptyState`。

### 代码规范（低风险项全量清理）

- 清理 **64 个文件、253 条未使用 import**（AnalyzeTab 31 条、MainActivity 45 条最多，
  都是历史重构后遗留的）。
- 删除 **12 个零引用私有函数**（ElfAudit.u16/u64、NativeProfile.cstr/sectionBytes、
  ArchiveTools.formatName/readZipEntryCapped、ElfOverviewBuilder.recommendItem 等）
  与 2 个死 API（`ApkMcpBridge.addStateListener/notifyStateListeners`、`McpHttpServer.sseHello`）。
- 消除同名歧义：AnalysisWorkspace 的 `copyToClipboard(context, text, zh)` 与
  GraphicKit 的 `copyToClipboard(context, text, label)` 同名不同义，前者改名 `copyWithToast`（65 处调用）。
- 24 个文件剔除行尾空白、补齐文件末尾换行；统计页 import 按字母序整理。
- 空态指引口径统一：中文从「点顶部『选文件』按钮」（实际在侧栏）改为「点左上角 ≡ 打开侧栏，点『选文件』」，
  英文统一 "Open the ≡ rail (top-left) and tap Pick file"。
- 沙箱看门狗轮询从 `Thread.sleep` 改 `delay`（不再占用 Dispatchers.IO 线程）。

### 新增单测

- `ArgSummaryTest`：敏感键打码、大小写、长值截断、换行压平、总长上限。
- `AnalysisDescribeTest`：概览中英文字段、可选字段省略、`describeJson` 路由、`fieldLabelCh` 映射。

### 最近调用可跨重启追溯

- `toolstats.json` 现在连同最近 20 条调用一起落盘（工具名、耗时、参数摘要、错误），
  进程重启后统计页仍能回答「昨天那次为什么失败」；聚合统计口径不变（`/health` 与
  `taffy_meta_info(action=stats)` 的输出结构不动）。

### 再清 300 行死代码

- `AnalyzeController.kt` 删 4 个零引用入口（354 → 204 行）：
  `launchSoScan` / `launchBasicAnalysis` / `launchBasicAnalysisFromApk` / `openSoAndAnalyze`。
- `AnalyzeDataAdapter.kt` 删 5 个（336 → 188 行）：
  `restoreDeepReport` / `analyzeApkForUi` / `copyUriToCacheFile` / `extractSoFromApkEntry` /
  私有 `readApkBytes`（后三者的调用链只通向前两者）。删除前已核对这些符号在 UI 与单测里均零引用。

## 塔菲逆核 v1.8.14 —— 分析页拆分 / 搜索「全部」/ 最近调用记录 / 任务一键清理

### 分析页拆出 400 行纯逻辑，解除行数瓶颈

AnalysisWorkspace 长期贴着架构门禁的 13823 行上限（余量只剩 6 行），任何新功能都塞不进去。
本轮把「JSON → 人话」描述器（`describeJson` / `describeOverview` / `overviewExtrasText` /
`fieldLabelCh` / `fmtBytes` 等约 400 行纯字符串处理）迁到 **AnalysisDescribe.kt**，
主文件降到 13480 行左右，余量恢复到 300+ 行。

### 搜索：新增「全部」

原来必须先把搜索类型选对（代码 / 符号名 / 立即数 / 类名 / 引用字符串 / 引用常量 /
引用全局变量 / 引用函数），选错就是 0 结果。现在多了 **「全部」**：一次并行搜
函数名 / 符号名 / 字符串内容，结果按来源打标（函数 · 符号 · 字符串），点进去直接跳到对应位置。

### 设置 → 运行统计：最近调用记录

聚合统计只能回答「哪个工具慢」，回答不了「我刚才那次为什么失败」。`ToolStats` 现在带
**40 条环形缓冲**，记录时间、工具名、耗时、参数键、错误信息；统计页展示最近 12 条（✓/✗ 分色）。

### 任务：一键清理历史

任务页顶栏新增「清理历史」：只删已完成任务的记录，进行中的保留、原文件不动。
清理时同步清掉指向已删记录的 `currentTaskId`（否则「继续」会指到不存在的记录）。

### 列表长按复制

符号 / 导入 / 字符串 / 重定位 / 依赖库（共用 `AnalysisCardList`）支持长按直接复制「地址 + 名称/内容」，
不用点进详情页。

### 一个「假按钮」修复

AI 对话空态的建议卡片一直只画了样子、没有点击（看着像按钮，点了没反应）。现在点一下直接发出该问题。

## 塔菲逆核 v1.8.13 —— 工具页「常用」区 / AI 上下文预算 / 导出真的落文件

### 工具清单：先告诉用户「该点哪个」

167 个工具按分类铺开，新用户第一屏看到的是分类顺序，不是优先级。现在顶部多一行
**「常用」横滑 chip**（打开文件 / ELF 分析 / 反编译 / 字符串 / 交叉引用 / 一键脱壳 / APK 签名 / 日志），
点一下直接进工具详情；按分类筛选时不重复出现（避免同类工具出现两遍）。

### AI 对话：按字符预算截上下文，且不再从 assistant 中间截断

原来只带「最近 30 条」：30 条长消息照样能上万 token，而且可能恰好从 assistant 消息开头截断——
部分上游（Anthropic）要求首条必须是 user，整轮直接 400。现在：

- 按 **24k 字符**预算从最近往前取（约 6~8k token）；
- 向前**对齐到轮次开头**，保证第一条是 user；
- 被省略时在列表顶部提示「已省略较早的 N 条对话（上下文预算）」，模型"没看到"这件事不再隐形。

### 函数列表：导出真的落文件，长按直接复制

导出按钮图标是 Save，行为却是复制到剪贴板——列表一大就截断，和图标语义也不符。
现在写入导出目录并 Toast 文件名。列表行支持**长按复制「地址 + 名称」**，不必点进详情页再复制。

### 空态基座

新增统一 `EmptyState`（图形 + 标题 + 说明 + 可选主操作），工具列表的「无匹配」处率先接入。
组件默认只占满宽度（整屏空态由调用方传 `fillMaxSize`），避免放进 `LazyColumn` 时踩「无界高度」。

### 两处核对结论，本轮未改动

- 工具分类图标与配色（`mcpCategoryIcon` / `mcpCategoryTint`）上一版已具备，核对后没有重复实现；
- `settingsIndex` 搜索索引已在上版补到 44/44。

## 塔菲逆核 v1.8.12 —— 死代码清算 + 可达性审计：三个「有功能没入口」补上

本版做的是「把已经写好、但用户点不到的东西接回界面」，以及一次全量的入口/状态审计。

### 服务配置页：三种客户端接入方式（原来只有一种）

「访问入口」卡里此前只展示 NPX 配置，而 `clientConfigUvx()`（uvx + mcp-proxy）与
`clientConfigDirect()`（直连 HTTP + Bearer）早就写好、**从没被调用过**。现在：

- 一行 **NPX / UVX / 直连** 三个可选方式，切换即换下方完整 JSON；
- 右侧复制按钮直接复制当前方式（含 token 的处理与端到端一致）；
- 新增「导出 stdio 桥脚本」：只支持 stdio 的桌面宿主（Claude Desktop 等）拿到
  `stdio_bridge.py` 的落地路径，不用再去翻应用目录（该导出函数同样是写了没接线的）。

### 两个页面「有渲染、有标题、有图标，就是没有入口」

- **加密 DEX 扫描**（一键脱壳链 dump → 解密 → 修头 → 校验，以及 XOR 扫描）：补进「逆向分析」组；
- **MCP 客户端**（管理外部 MCP 端点、列出并调用它的工具）：补进「服务与连接」组。

顺带把设置搜索索引从 40 项补到 **44/44 全覆盖**：此前「开发环境」「隧道稳定性」
「加密 DEX 扫描」「MCP 客户端」搜不到（索引是手写列表，新增页面时容易漏）。

### 首页「最近」：点一下就继续

原来点最近卡片只是跳到任务页，还要再点一次「继续」。现在点卡片直接恢复工作区并进分析页；
恢复期间卡片显示「打开中…」并禁用连点（避免排队打开多个工作区）；「全部任务」仍在标题右侧。
继续任务的逻辑在任务页与首页共用一份，失败（文件没了 / URI 授权过期）照旧弹窗说明。

### 状态残留：换目标后还显示上一个对象的弹窗/搜索词

- 尾跳调用点弹窗：换函数或换工作区时 `open` / `loading` 不重置，会对着新目标的空列表弹旧对话框；
- 调用图节点 CFG 弹窗与画布内搜索词：换工作区后残留，弹窗还会拿「新 ws + 旧 VA」去请求（结果恒为空）。

### 死代码清算

按「顶层符号零引用」全量扫描后删除（每处都先确认文件内没有其它符号引用）：

- 两个整文件：`DexIndexView.kt`（旧 DEX 索引页，实际入口早已换成 `DexWorkbenchView`）、
  `SettingsPythonPage.kt`（编辑器独立后废弃）；
- 9 处函数：`rzInvalidateCommandCache`（功能被 `releaseRizinSharedAnalysis` 完整覆盖）、
  `SettingsToggleRow`、`IndexedBadge`、`ItemEntry`、`MonoScreen`、`permChars`、
  `typedSingleChar`（CM6 编辑器后输入事件在 JS 侧）、`parsePdfjInsns`、`isKeepAliveReady`、
  `appleLightColors` / `appleSuccess` / `appleError` / `appleWarning`。

（`isRzReadOnlyCommand` / `mutatesRzAnalysis` 扫描时看似无调用，实际被 `RzCommandClassTest`
单测引用，已保留；这里也记一笔：零引用扫描必须连 `app/src/test` 一起扫，否则会把被测 API 误判成死代码。）

（`AnalyzeController` / `AnalyzeDataAdapter` 里还有一组约 300 行的「上一代基础分析流程」无引用，
但它与 `openSoForUi` / `analyzeWorkspaceForUi` 连锁，先单独列出待确认是「恢复入口」还是「删除」，
本版不动，避免删掉将来要用的能力。）

## 塔菲逆核 v1.8.11 —— 界面骨架第二批：设置可折叠 / 底栏 6→5 / 深色描边

### 设置根页：分组可折叠

根页 7 组（服务与连接 / 逆向分析 / 编辑与产物 / 开发环境 / 权限与应用 / 诊断 / 关于）现在可以按组收起：
默认全展开（折叠是「主动收起」的能力，不隐藏信息），点分组标题右端的箭头切换，状态按分组标题
存活（滚动回收后仍保持）。搜索入口本来就在最上面，未改动。

### 底栏 6 → 5：任务并入首页

M3 的底部导航建议 3–5 项。原先「首页」和「任务」两个 tab 信息高度重叠（任务就是「围绕主文件的分析记录」），
现在：

- 「任务」不再是独立 tab，改为首页「最近」列表的展开页；
- 进任务页时底栏/宽屏侧栏高亮「首页」，不会出现「没有任何一项选中」的空档；
- 任务页顶栏给返回，**返回目标跟随来源**：从首页进回首页，从分析页的「任务」小条进回分析页
  （原来一律回首页，会把分析现场一起丢掉）；系统返回键同样处理。

### 深色主题：1dp 描边看得见了

这套界面的骨架是 1dp 描边（卡片/输入框/分割线全靠它分界），但深色下描边对背景只有 1.55~1.70。

- `outlineVariant` 对背景：深色 1.55~1.70 → **2.00~2.29**；浅色同步加深；
- `outline` 对 `surfaceVariant`：深色 1.90 → **2.42**；
- 顺带修一个配置 bug：**高对比度开关原来对 `outlineVariant` 完全不生效**（直接抄普通值），
  开关只改了文字色。现在高对比度下描边整体加强。

### 分析页外壳（核对结论，未改动）

分析页顶栏与侧栏此前已对齐：顶栏自绘但尺寸严格是 M3 TopAppBar 的 64dp + titleMedium 16sp 常规字重，
侧栏就是 M3 `NavigationRail` + `NavigationRailItem`（默认 secondaryContainer 选中态，与底栏一致）。
换成组件容器要连带改 25 处缩进、且撞文件行数基线，收益为零，因此保持原样。

### 同步上游

SOMCP 仍为 v1.0.23（无代码变更）；太墟 12-04 的两个提交仍是 Bot 群聊/赛博工作室界面，塔菲没有对应模块。

## 塔菲逆核 v1.8.10 —— 界面骨架：首页「主操作优先」+ 顶栏/导航统一

### 首页信息架构重排

原来首页从上到下是：大状态卡（~110dp）→ 8 个 2 列大卡（~300dp）→ 服务卡 → 最后才是
「进入分析台 / AI 对话」。**主操作在首屏最底部**，要滑过 600dp 以上才看得到。

现在是：

1. 顶栏（统一 `ScreenHeader`，56dp）：标题 + **引擎状态压成一行副标题**（运行中 · 端口 / 未启动）；
2. **两张操作卡并排**：分析文件（primaryContainer 软底，主任务）/ AI 对话（中性底 + tertiary 图标）；
3. 引擎卡（端点复制、工作目录、启停）；
4. **「最近」横滑**：最近 6 条任务（状态点 + 名称 + 相对时间），点击进任务页 —— 首页原来没有任何
   「接着上次」的入口，只能先去任务页找；
5. 工具宫格；
6. 服务（隧道 / 工作目录 / APK 桥接 / 后台保活）。

### 工具入口：2 列大卡 → 4 列图标宫格

8 个入口曾经为了「每个入口更有分量」从宫格改成 2 列大卡，代价是吃掉 300dp+。
现在主次由首屏分区解决（主操作在最上），工具宫格退回 4 列，高度从 2×72dp 起，省约 170dp。

### 顶栏与导航统一

- 首页原来自己写了一份 `TopAppBar`，和任务页/对话页字号、副标题位置都不一致 —— 统一走 `ScreenHeader`；
- **任务页**：页内 22sp 大标题 + 计数胶囊 → `ScreenHeader`（副标题 + trailing 计数），标题吸顶不随列表滚走；
- 宽屏（横屏 / 平板）**左侧导航栏漏了「AI 对话」** —— 手机底栏有、侧栏没有，只能绕回首页进入；
  补齐条目，并把选中态与底栏统一（`secondaryContainer` 指示器）。

### 本轮附带修的两个「点了没反应」缺陷

- **首页「最近」点了没反应**：`onNavigate` 原本是 if/else 链，只写了「分析 / AI / 首页 / 设置」四个分支，
  任务与编辑器落到「什么都不做」。改成 `when`：Home 走工具清单/日志的特殊逻辑，其余 tab 直接切。
- **「隧道稳定性」页面永远点不到**：它有渲染分支、标题、图标，但全仓没有任何一处把 `settingsDest` 指过去。
  隧道页新增入口行（连接成功率 · 重连次数 · 最近下线原因），由设置 hub 传入 `onOpenStats`。

### 同步上游

SOMCP 仍为 v1.0.23（无代码变更）；太墟 12-04 的两个提交仍是 Bot 群聊/赛博工作室界面，塔菲没有对应模块。

## 塔菲逆核 v1.8.9 —— 剔掉误打包的 39 MB iOS sysroot

v1.8.8 把依赖解析改成「镜像优先」后，unidbg 那套坐标里多出一个带 **iOS sysroot** 的传递 artifact，
`ios/7.1/**`、`ios/override/**` 共 270 个文件（约 39 MB）被原样打进 APK：
arm64 包从 237 MB 涨到 277 MB，其余三个 ABI 同幅增长，而塔菲只做 Android 侧模拟，这些 dylib/icu 数据永远用不到。

- `packaging.resources.excludes` 新增 `ios/**`；
- 四个 ABI 的 APK 体积回到 v1.8.7 水平，功能不受影响。

## 塔菲逆核 v1.8.8 —— 性能与负载专项：渲染热路径、常驻轮询、崩溃通知

同步上游：SOMCP 仍停在 v1.0.23（其后只有 README / ktlint 门 / license 头）；太墟 12-04 的两个提交
（`bc3bbf59` 精简 Bot 顶栏 / `f58e9bfd` 2.5D 赛博工作室与连接器中心）都是塔菲没有的 Bot 模块，本轮无可搬内容。

### 渲染热路径：正则只编译一次

反汇编与伪 C 的逐行/逐 token 分色里，原来每个 token 都现场 `Regex("...")`：一屏 200 条指令 × 每行 8 个
token，等于每帧上千次正则构造（每次都要分配 Pattern、走一遍解析）。现在统一收进 `CodeRe`
常量集合（25 条正则，逐条与原内联字面量做过字符级比对）：

- 指令分色（助记符 / 寄存器 / 立即数 / 地址）、`DisasmLine` 与 `disasmInstrAnnotated` 两处
- hexdump 行三段切分与偏移判定、地址前缀剥离、`0x1234: insn` 拆分、字节列识别
- 伪 C 逐行分色的长 token 正则（字符串/字符字面量/0x 常量/数字/标识符）
- 操作数说明（w/x 通用寄存器、wzr/xzr、lr、fp、pc、SIMD、寄存器列表、十进制常量）
- CFG 节点 body 地址清理、`label_xxxx:` 块标签、`sub_xxxx` 符号剥离判定

### 常驻轮询：后台与息屏不再空转

- **日志页**：`while(true){delay(200)}` 的 5Hz 常驻定时器换成「写入去抖」——没有新日志就零唤醒，
  200ms 内的连续写入合并成一帧；应用退到后台不再刷新列表，回前台自动补一帧。
- **隧道页**：状态 3s 轮询、运行日志 1s 轮询都加前台门控（隧道本身由前台服务维持，界面在后台读它没有意义）。
- **启动完整性校验**：3s 轮询加前台门控（结果只用于启动态与常驻警示）。

### bug 修复

- **日志按级别过滤**：改字符级解析（`AppLog` 提供公共 `appLogLevelChar`，Logcat 页删掉私有实现）。
  旧实现用 `" E " in line` 判定，消息正文里恰好出现「 E 」的行会被当成错误级；同时 F（assert）级被漏掉。
  按 `split(" ")[2]` 取到 tag 首字母的老坑也一并由单测固化（新增 `AppLogLineTest`，6 个用例）。
- **崩溃通知刷屏**：崩溃循环时几秒内会匹配到几十行，旧实现每行都用 `now % 100000` 当通知 id
  并重新建一次通知渠道 —— 通知栏被「检测到崩溃」刷爆、横幅反复打断。改为固定 id（覆盖不堆积）
  + 15s 节流 + 渠道只建一次，同时复用顶层 `CRASH_KEYS` 不再每行现拼列表。
- **AI 对话**：新增「上次会话」记忆 —— 进程被杀后重进直接接着看上次那条对话；
  切到历史会话 / 新建对话时同步指针（原来切了历史、重启会回到旧会话；新建后重启会换成上一条）。
- **AI 对话**：流式生成时自动跟随改用「最后一条消息的实际字符数」做 key
  （原来用 parts 个数，纯文本流式时永远不变，长回复不会跟随）。

### 构建可靠性

GitHub runner 直连 `repo.maven.apache.org` 会 DNS/连接失败（本轮连续两轮在「运行单元测试」
下载 kotlin-build-statistics 时整次构建判死）。依赖解析改为**镜像优先、官方兜底**
（jitpack 仍最前，`com.github.*` 只有它有）；插件解析保持官方优先（镜像会让 KSP 的插件标记解析失败）。
镜像优先后又暴露出 `com.github.zhkl0228.unidbg:*` 与本地 patched jar 的重复类问题，
已按真实组坐标全局 exclude（api / android / unicorn2 / unidbg）。

## 塔菲逆核 v1.8.7 —— 新增「AI 对话」页：底部导航直达，不依赖 MCP 服务

同步上游：SOMCP 仍是 v1.0.23（之后只有 README / ktlint 门 / license 头）；太墟 12-04 的两个提交
（`bc3bbf59` / `f58e9bfd`）都是 Bot 群聊与 2.5D 赛博工作室界面，塔菲没有对应模块，本轮无可搬内容。

### 新能力：AI 对话页

之前塔菲的 AI 只有「针对某个文件的深度分析」——要先进分析台、选中 SO、还要先开 MCP 服务，
**没有一个能直接打字聊天的页面**。这一版补上：

- **入口**：底部导航新增「AI」页签；首页也放了一张「AI 对话」卡片直达（底部 tab 只有两个字，
  首页卡片更容易被找到）。
- **多会话**：对话自动落盘到 `filesDir/ai-chats/`（最多 80 条、单文件 8 MB 上限、原子写），
  历史列表可打开 / 删除 / 清空全部，标题按首条消息推导（不再全是「新对话」）。
- **底层复用同一个引擎**：`RikkaAgentEngine` 的 OpenAI / Anthropic / Gemini 三种流式协议、
  多通道故障转移、自定义请求头与自定义 body 全部生效；这一页是「单轮、不带工具」的普通聊天。
- **不依赖 MCP 服务**：只要在「设置 → AI 深度分析」里配好端点 / API Key / 模型就能聊。
  要带工具的分析仍然走深度分析页（那套必须开 MCP）。
- **流式输出 60 ms 合批**：每条 SSE delta 都写一次 Compose state 会让长回复越写越卡；
  现在按帧合并，停止按钮直接取消协程、保留已生成的部分。
- **切走不中断**：对话状态放在进程内 `ChatMemory`，切到别的 tab 再回来，正在生成的回复还在继续。
- **系统提示词分场景**：用户在设置里改过 `aiSystemPrompt` 就原样使用；没改过（还是「深度分析、
  必须调用 MCP 工具」那条默认 prompt）时改用聊天专用提示词 —— 否则普通对话里模型会输出
  它根本没有的 tool_call。

### 架构

- AI 引擎工厂下沉到 `core/AiEngineFactory`（OkHttp client / 自定义头 / 自定义 body / 故障转移探测），
  `AgentKernel.engine()` 改为委托它。UI 层不再 import `mcp.agent`，否则
  `com.soreverse.mcp -> mcp.agent -> core -> com.soreverse.mcp` 会成环，架构门禁直接判 ERROR。

### 单测

- `AiChatStore.deriveTitle`：首行推导、超长截断、全空白回落。

## 塔菲逆核 v1.8.6 —— 后台不再空转：轮询门控 / 内存紧张回收 / 统计移出主线程

同步上游：SOMCP 仍是 v1.0.23（其后只有 README、ktlint 门、license 头）；太墟 v1.16.0 之后新增的
`bc3bbf59` / `f58e9bfd` 全部是 Bot 群聊与 2.5D 赛博工作室的界面，塔菲没有对应模块，本轮无可搬内容。

### 背景耗电与内存

- **后台轮询门控**：「隧道统计」页的 2 秒轮询原来没有前台判定 —— 按 Home 键进后台、锁屏后组合不会
  销毁，于是它一直在摸隧道状态与 SharedPreferences。现在和首页一样用宿主 Lifecycle 判定，
  `ON_STOP` 立即停、回前台立刻刷一次。判断函数从首页私有提升到 `UiComponents` 共用，避免各写一份。
- **系统说内存不够时主动让出缓存**：`Application.onTrimMemory` 在收到 `TRIM_MEMORY_BACKGROUND`
  及以上（进程已进后台且系统吃紧）时，释放可重建的分析缓存（共享 RzCore、命令缓存、整份 SO 的
  解析数据）。这类数据在后台没有任何用处，却占着几十 MB —— 低端机上就是被 LMK 杀掉的导火索。
  三点约束：前台操作中途不碰（否则下次点击要等重建）、MCP 前台服务在跑时不碰（它还在对外提供工具）、
  30 秒内只做一次（系统会连着投 40/60/80 三档）。

### 主线程

- **临时工作区页不再在组合里 walk 整个目录**：占用统计要遍历 `jadx-out` / `apkeditor-out`
  这类动辄几万文件的目录，旧实现写在组合里同步执行，临时目录一大，打开页面就是一次明显卡顿。
  现在改到 IO 线程算、页面显示「正在统计占用…」，顺带把 `<1 MB` 的显示从 `0 MB` 修正为 `KB`。
- **Python 补全一次取全文**：`liveText()` 是 `editor.text.toString()`，每调一次就是一份完整拷贝。
  补全路径（每次打字停顿都跑）原来连取 4 次，现在取一次复用；发给 LSP / jedi 的也是同一份文本。

### 修复

- **应用日志「按级别过滤」取错 token**：`AppLog` 的行格式是 `HH:mm:ss.SSS L tag: msg`（时间只占一个
  token），级别在**第 2 个** token；旧实现取 `split(" ")[2]`，那是 tag 的首字符 —— 勾掉 `I`
  会隐藏所有 tag 以 `I` 开头的日志。修好后按级别过滤才真的按级别过滤。

## 塔菲逆核 v1.8.5 —— 同步太墟 v1.16.0：流式脱敏 / 网络封锁监视 / 日志热路径降载

同步上游：SOMCP 最新仍是 v1.0.23，之后 main 只有 README、ktlint 门与 license 头改动，无代码可同步；
太墟 v1.16.0 的 83 个文件改动几乎全在 `harness/*`（Anthropic / OpenAI Responses / ProviderTransport
等后端），与塔菲的引擎结构不同族，整体不搬。本轮只取 `core/common` 的净室工具类，并且每一件都接上了真实调用点。

### 新增能力

- **控制台输出与日志落盘脱敏**：新增 `core/common` 的 `StreamingSecretLineRedactor`（剥离 ANSI 控制序列、
  跟踪跨行 PEM 私钥块，最多 128 行防止畸形未闭合块吞掉诊断输出，含单测）与适配层
  `core/StreamingRedaction`。编辑器控制台、Logcat 保存的 `.log` 都会过一遍：`cat` 到 key 文件、
  日志里带 MCP access token / AI key 时，不再原样留在界面、截图与分享文件里。
- **`SecretRedactor` 拆出「仅凭据」档**：逐行输出不能套手机号规则——反汇编、hex dump、JSON 里到处是
  11 位数字串，会被误打成 `[PHONE_REDACTED]`。`redactCredentials` 只抹 PEM / Authorization / `key=value` /
  已知 key 前缀（`sk-`、`ghp_`、`AIza` 等）/ URL 凭据 / JWT；整段文本仍走原 `redact`（含手机号与家目录）。
- **网络封锁监视**（`core/NetworkPolicyMonitor`）：国产 ROM 在后台用 UID 防火墙掐掉本应用数据连接时，
  MCP 服务、AI 通道、隧道表现成「服务在跑、端口能连、一律超时」，日志里什么都看不到。现在启动时写一行
  策略快照（电池优化豁免 / 省流量状态 / 通知开关），之后只在封锁状态翻转时写日志
  （`onBlockedStatusChanged` 是 API 29 起的回调，低版本只在 Q+ 才注册，不做无意义的空转）。

### 大幅减少负载

- **`AppLog` 派发合批**：非主线程日志原来每条一次 `handler.post`——native 引擎、MCP 请求、工作区扫描
  这类重日志等于成百上千次跨线程调度，每条都要回主线程跑监听者（通常还写 Compose state 触发重组）。
  现在先攒批、一次 post 派发一批；没有监听者时的包级广播兜底也节流到 500 ms 一条（完整历史仍可用
  `snapshot()` 取），不再每条日志过一次 ActivityManager。
- **Logcat 页过滤倒序限量**：可见日志原来「过滤全部 2000 行 → 生成整表 → `takeLast(300)`」，
  现在从尾部倒扫、凑够 300 条即停；应用日志同理（最多 500 条）。无过滤时的工作量降到原来的 1/7。
- **Logcat 页去掉三处逐行分配**：`isCrashStart` 原来每行 `uppercase()` 复制整行（2000 行 = 2000 份副本），
  改为关键字表 + `ignoreCase`；应用日志的级别判断原来每行 `split(" ")`（2000 行 ≈ 1.2 万个临时字符串），
  改成字符级扫描；应用日志缓冲区溢出时不再逐行计 state。
- **编辑器控制台输出**：`appendOut` 原来是 `(output + s).takeLast(20000)`——shell 输出可达数 MiB，
  每条输出两次大拷贝。现在先截断再拼接，单次 ≤2 万字符分配；脱敏加了一层关键字粗筛，避免对每块
  REPL 输出跑十几条正则；Python REPL 的输出泵统一走同一个入口（顺带获得截断与脱敏）。

### 说明

- 太墟 `core/common` 的 `ArrivalCopySlots` / `AttachmentSelectionBudget`（聊天附件落盘槽位与选择预算）
  依赖塔菲没有的附件选择流程、`StorageManager` 大改依赖太墟运行时（RuntimePathManager / PRoot / Koin），
  `QuickNewChatTileService` 是桌面快捷方式入口——本轮都没有消费者，不做「搬进来放着」的空移植。

## 塔菲逆核 v1.8.4 —— 性能与负载（AI 流式 / 编排 / 故障转移 / 编辑器补全）

这一版只做「更快、更省」和几处真 bug，没有新功能。

### 大幅降低负载

- **AI 流式输出不再越写越卡**：原来每来一条 SSE delta 就把整段已生成文本重新拼一遍——
  20 KB 的报告等于上千次全量字符串拷贝（O(n²)），下游还要每帧 join 全文、写 StateFlow、
  触发 Compose 重组。现在按 100 ms 合批、批内先把同类型增量折叠再并入累积文本，
  回调与重组次数降一个数量级；一轮结束时强制补最后一帧，界面照旧「逐字」出现。
- **多智能体编排的节点正文改 StringBuilder 缓冲**：原来每条 TextDelta 都
  `put("text", optString("text") + delta)`，同样是一次全量拷贝。现在只在 status 轮询与
  终态落盘时刷一次快照；取消/失败落盘的记录也照样带上已产出的正文。
- **故障转移不再白探**：只有一条通道时直接跳过探测——没有可切换的目标，探测纯属每 5 分钟
  多一次网络请求。重试时会强制重新挑通道（忽略成功缓存），429/5xx 之后有机会自动换线。
- **日志级别缓存**：`AppLog` 原来每条日志都 new 一次 `SettingsStore`（构造里还跑两项迁移检查）
  再读 prefs；现在级别只在变化时失效重读，日志量大时（native 引擎 / MCP 请求）省掉一大截。
- **SettingsStore 迁移进程内只跑一次**：全仓近百处 `new SettingsStore(...)` 不再重复读迁移标记。
- **主页轮询按前后台启停**：1 秒 / 2 秒的状态轮询在切后台、锁屏时停止空转，回前台立刻刷新。
- **崩溃分组正则预编译**：原来每个候选行现场编译 3 条正则，日志流每来一批就重算。
- **编辑器补全不再复制全文**：取词改为从光标向左逐字符扫描（旧实现每次 `substring(0, caret)`
  + 正则回溯，2 MB 文件就是每键一次 2 MB 分配）；JSON 键候选与标识符表一样只在文档变化时重算。

### 修复

- **探测异常路径漏连接**：`AiProbe` 的 `disconnect()` 原来只在成功路径执行，超时 / 连接被拒
  等异常路径会漏掉连接回收；通道挂掉后每次探测都留一条未释放的连接。改为 finally 释放。
- **保存 key 后不清故障转移缓存**：用户把 key 修好后，下一次请求仍可能按「上次自动切走的
  通道」继续用，最长 5 分钟不回自己选的通道。
- AI 设置页「通道故障转移」开关改用 prefs 作为唯一事实来源（rememberSaveable 会把旧值带回来显示），
  说明文案补上「多通道生效」。


## 塔菲逆核 v1.8.3 —— AI 多通道故障转移

### 能力

配了多条 AI 通道时，发请求前先探一下当前通道，挂了**自动按顺序切到能用的那条**：

- **判定「值得换」的错误**：网络不通（code=0）、401/403（key 失效）、404（端点或模型不存在）、
  408、429（限流/欠费）、5xx（上游故障）。业务性 400/422 不换 —— 换通道也是同样的错。
- **探测代价可控**：短超时（连接 5s / 读 8s）+ `max_tokens=1` 的真实请求；成功过的通道缓存 5 分钟；
  全挂时最多探 3 条，不会把用户卡在启动上。
- **覆盖三条链路**：AI 深度分析、动态分析、多智能体编排（都走 `AgentKernel` 单点）。
- **AI 设置页新增「通道故障转移」开关**（默认开）：关掉后回到只用激活通道，零额外请求。
- 通道内容变更（保存 key/端点、新增、删除）、手动切换、备份恢复后都会立刻清掉成功缓存。

### 为什么是「请求前探测」而不是「失败重试」

AI 请求是长连接流式，一轮可能跑几分钟、中间反复执行工具调用。失败后重放会**重复副作用**
（工具已经跑过了），所以把选择提到入口，而不是中途回滚。

### 工程

- `AiProbe` 增加 `connectTimeoutMs` / `readTimeoutMs` 参数（默认值不变，其它调用点无感）
- `AgentKernel.engine` 改为 `suspend`（唯一调用点在 suspend 上下文）
- `SettingsStore.ensureUsableAiChannel()` 用 `runCatchingCancellable`：探测期间用户关页面，
  不能把 CancellationException 吞成「可用」

## 塔菲逆核 v1.8.2 —— 上游同步（太墟 v1.15.0）+ 自检页退出诊断 + Git 记住仓库

### 上游同步

核对结果：SOMCP 仍是 v1.0.23（之后只有 README/ktlint 类提交，无代码改动）；太墟发了 **v1.15.0**，
从里面挑了两项对塔菲有用的：

**StartupTimeline（rootfs 配置分阶段耗时）**
装 / 更新 Linux 环境时打一行 `[taixu] startup(rootfs-xxx): app=…, prepare=…, finalize=…, total=…`，
超过 30 秒的冷启动窗口会自动省略 `app=` 段（热重启没有意义）。装环境慢时能直接看出卡在配置阶段哪一段。

**ProcessExitDiagnostics（进程退出历史）**
`设置 → 自检` 新增「最近进程退出」区块，读 Android 11+ 的 `ApplicationExitInfo`：
能区分 **JVM 未捕获崩溃 / Native 层崩溃 / ANR / 系统低内存强杀（LMK）/ 资源超限**，
并带退出码、重要级与 PSS/RSS 水位。之前只有 CrashReporter 记 Java 崩溃，ANR 和 native 崩溃是盲区。

### Git 页

从仓库返回选择页不再清空路径：下次进「设置 → Git 仓库」直接回到上次那个仓库，不用重新输。
目录被删时仍会自动退回选择页（`takeExistingDir` 兜底）。

## 塔菲逆核 v1.8.1 —— Git 暂存/丢弃一致性 + feature:git 补丁防退化

### Bug 修复

**全部暂存 / 全部取消暂存 / 丢弃文件后，顶部「N 个变更」徽章不更新**

这三条路径原来各自调 `listChanges()` 后只替换 `changes`，没有重算 overview 里的
uncommitted / untracked 计数 —— 列表已经变了，徽章还停在旧数字。更糟的是 `listChanges` 一旦失败，
`getOrDefault(emptyList())` 会把列表清空，界面直接显示「工作区很干净」，看起来像改动凭空消失。

现在统一走 `refreshInternal()`：列表与徽章一起刷新，失败时保留原列表。

### 工程：feature:git 补丁不再可能被静默覆盖

`feature/git` 是 vendored 自太墟的模块，塔菲在上面打了 **10 处补丁**（`directPath` / `bindPath` /
`clone` / `loadOverview(withStatus)` / 改动懒加载 / 初始化仓库 / 克隆弹窗 …）。

同步上游时如果整文件覆盖，Git 页会**编译通过但功能退回旧形态**（只能管太墟工作区、需要 rootfs 里装 git），
这种退化在编译和单测里都发现不了。所以：

- 新增 `docs/feature-git-patches.md`：10 处补丁点清单 + 重放后的自检命令 + 完整 unified diff
  （带 `a/` `b/` 前缀，可直接 `git apply`）
- `build-apk.yml` 新增「feature:git 本地补丁自检」步骤：按符号 grep，缺任何一个直接失败并指向文档

## 塔菲逆核 v1.8.0 —— Git 页支持克隆远程仓库 + 进页面零工作树扫描

### 克隆远程仓库

Git 页的「不是仓库」空态现在有两个入口：**初始化仓库** 和 **从远程克隆**。

克隆目标就是设置页里选的那个目录（目录需为空或不存在），填 URL 点「开始克隆」：

- HTTPS + Token：凭据按 host 从「凭据」弹窗里取（私有仓库先在那里存 Personal Access Token）
- 实时进度：JGit `ProgressMonitor` 的四段（压缩对象 / 接收对象 / 更新引用 / 检出文件）带百分比
- 完成后自动切换到这个仓库，直接进分支 / 提交界面

### 进页面不再扫两遍工作树

上一版把「改动」列表延到了切页签时加载，但 `loadOverview` 自己也会跑一次 JGit status
（为了顶部「N 个变更」徽章）—— 所以进页面其实还是全树扫描了一遍。这次 `loadOverview(withStatus)`
也支持跳过，变更徽章等打开「改动」页签后从改动列表回填。

现在进 Git 页只读 refs / 远程地址 / ahead-behind，不再碰工作树。

### 验证

JGit 5.13.5 的 `init → add → commit → cloneRepository(setProgressMonitor) → log` 全流程在 JVM 跑通，
进度回调按 `beginTask` / `update` 正常触发（一次本地克隆 22 次回调），克隆后分支与文件齐全。

## 塔菲逆核 v1.7.9 —— Git 打开即用（改动列表懒加载）+ 日志轮询去重 + 3 个真 bug

### Git 页：打开仓库不再等 JGit 扫工作树

进 Git 页原先一次性拉概览 + 提交树 + 改动 + 标签四份。其中「改动」走 JGit status，会遍历整个
工作树 —— 几万个文件的仓库要一两秒，而用户进来多半先看分支和提交。

现在进页面只拉概览 / 提交树 / 标签，改动列表延到切到「**改动**」页签时才加载（页签里有
「正在读取改动…」态）；`onResume` 的轻量刷新也只在已经加载过改动时才重新扫。

「初始化仓库」的默认分支改成 `main`（JGit 默认 `master`，推到远端会多出一条无关历史）。

### Bug 修复

**分析页换 SO 后停在失效视图**：停在 cfg / 伪 C / 函数详情这类依赖上一个 SO 的视图上时只剩空态，
看起来像"打开失败"。现在换文件统一回到函数列表。

**logcat 轮询兜底会叠加**：自检降级与「切换特权通道」各调一次 `startPolling`，两路并发把同一行
日志重复写进缓冲（表现是日志成对出现）。现在 `startPolling` 先取消上一路，`stop()` 也一起取消。

### 顺带验证

JGit 5.13.5 的 `init → add → status → commit → reopen` 全流程在 JVM 上跑通（含无 system config
的环境），确认「初始化仓库 + 首次提交」这条链不会因 JGit API 差异失败。

## 塔菲逆核 v1.7.8 —— 分析页换 SO 不再串数据 + Git 页可用性补齐

### 分析页：换 SO 时重建整棵视图树

分析页有一百多处视图状态是 `remember { mutableStateOf(...) }` 且没有把工作区当 key，
于是上一个 SO 的结果（伪 C、交叉引用、去平坦化报告、XOR 结果、签名批量还原…）会在新打开的
SO 上继续显示 —— 看起来就像「刚打开的文件已经有分析结果了」。逐个补 `remember(ws)` 既不现实
也容易漏，改为在视图分发处包一层：

```kotlin
key(tools.sharedWorkspaceId) {
    when (view) { ... }
}
```

切 SO 时整棵子树重建（所有视图状态一起归零），同一 SO 内切视图则照常保留状态。
（`AnalysisWorkspace.kt` 有「只许收缩」的行数门禁，所以只加了 4 行，仍在基线 13823 之内。）

工具层的状态是另一半：`resetForNewWorkspace()` 原来只清分析页缓存（列表 / 反汇编 / 伪 C / CFG / 签名），
**反编译、模拟、SO 分析、回编、脱壳、编辑** 六个页面的输出会原样挂到新文件名下。
现已全部补齐，并顺带修了「换文件时 CFG 查询中 → loading 永久停在转圈」。
另外从 **Unidbg 面板**打开 SO 原本不会走这条清理逻辑，现在也会重置。

### Git 页

- **可以打开尚不存在的目录**：新建仓库时直接输一个空路径进去，点「初始化仓库」即可
  （内部 `mkdirs` 后 `git init`，并写入本地 `user.name` / `user.email`）。
- 页面标题从「分支管理」改为「**Git 仓库**」—— 页面里还有提交、改动、标签、远程，
  旧标题只覆盖了四分之一的功能。

## 塔菲逆核 v1.7.7 —— Git 页换成 JGit（Xed/太墟 GitScreen）+ Shizuku 超时修复

### Git 页重构：不再依赖 rootfs

设置 → Git 仓库现在直接复用太墟（Xed 血统）的 `feature:git` —— `GitScreen`：

- **分支**：列表、切换、新建、删除（含分离头指针提示）
- **提交**：多色泳道提交树（哈希 / 作者 / 时间 / refs 标签），点开看完整信息与 diff
- **改动**：暂存区 / 未暂存 / 未跟踪分列，支持单个文件暂存、全部暂存、取消暂存、丢弃
- **标签**：新建（含附注）、删除
- **远程**：推送 / 拉取（HTTPS +Token，凭据按 host 保存到系统密钥库），推送前有预览
- **仓库**：JGit 在主进程直接读写 `.git` —— 不启 proot、不需要 rootfs 里装 git，打开即用

配套改动：

- 目录还不是仓库时显示「**初始化仓库**」按钮（`git init` 并写入本地 `user.name` / `user.email`，
  避免 Android 上没有 `/etc/gitconfig` 导致的首次提交失败）
- 设置页本身只做「选目录」（路径输入 + 工作区目录 / 应用私有目录快捷入口），选中后整屏交给 GitScreen
- Koin 挂上 `featureGitModule`，视图模型 / 凭据存储 / GitManager 由 DI 提供

### Bug 修复

**Shizuku 通道忽略超时** —— `PermissionManager.execShizuku` 把 `timeoutSec` 参数完全丢掉，
而 UserService 的 `executeNow` 内部兜底是 **600 秒**。在 rootfs 里跑一条挂住的命令
（`sleep`、等待 stdin、网络无响应）时，上层传给 rootfs 的 60 秒超时等于不存在，
表现就是「执行中」一直转圈十分钟。现在按调用方超时主动放弃等待，且执行池与
`ForkJoinPool.commonPool` 隔离（否则一条挂死命令会吃掉全进程的并行度）。

**加固报告结构层串行** —— 「结构层判定」原先依次调 `taffy_so_packer_fingerprint` 与
`taffy_so_anti_debug`，每个都要跑一遍 native ELF 分析，串行等于两倍等待；改为并行发起。

## 塔菲逆核 v1.7.6 —— 上游同步（太墟 v1.12→v1.14 / SOMCP）+ 启动「第一下不等」+ 真 bug

### 上游同步：太墟 v1.12 → v1.14

**JGit 7.8.1 → 5.13.5.202508271544-r**

JGit 6.x 起依赖 Java 11 API（`InputStream.readNBytes`，Android 13 / API 33 才内置）。本项目 minSdk 29，
在 Android 10–12 上任何走到这些路径的 Git 调用都会抛 `NoSuchMethodError` —— 而 `LinkageError`
不是 `Exception`，`catch (e: Exception)` 拦不住，只能崩。上游现在固定在 Java 8 LTS 的 5.13.x 分支。
配套删掉了 `GitManager` 里 6.x 才有的 `ProgressMonitor.showDuration` override。

（`feature:git` 目前没有接入塔菲界面 —— 塔菲的 Git 页走 rootfs 里的 git 命令行 ——
但它的依赖确实打在 APK 里：这是 3.4 MB 包体，也是一条会被误触的崩溃路径。）

**setup_jadx.sh：JADX 安装从来没成功过**

发行 tag 带前缀 `v`（`v1.5.0`），而 zip 资源名不带（`jadx-1.5.0.zip`）。原实现用同一个变量拼两处，
实际请求的是 `jadx-v1.5.0.zip` —— 三个镜像全部 404。于是终端里「安装 JADX-CLI」永远停在下载失败。
现在 tag 与版本号分开，并补了 `--print-urls` 无网络回归入口（可以直接断言最终 URL）。

**PRoot 停止改三级链路**

PRoot 是 tracer：它对 SIGTERM 没有反应；直接 SIGKILL 会让它 trace 的全部子进程 reparent 到 init，
继续占着端口、锁着 rootfs 目录 —— 用户看到的就是「port already in use」「umount: target is busy」，
而且重启 App 也收不回来。现在按上游同源实现改成 **SIGTERM → SIGQUIT（tracer 自己收掉 tracee）→ SIGKILL**，
并在杀根之前快照整棵后代，最后按快照逐个补刀。`Process.pid()` 是 API 33 才有的方法，
子进程 pid 改从 `/proc/self/task/<tid>/children` 读。

**sora-editor 0.24.7 试过、回退了**

0.24.7 移除了 `CodeEditor.setDiagnostics(DiagnosticsContainer)`，改成 `registerDiagnosticProvider` 机制，
属于破坏性 API 变更。它不是本版必须的东西，先留在 0.24.6，等有明确收益再整体适配。

### 上游同步：SOMCP

v1.0.23 之后只有 CI / license / README 类调整。唯一实质修复是 #38「伪 C 打印器空指针」——
塔菲在 v1.5.87 已经同源修过（守卫 console context + `pdg → pdgj → pdd` 回退链），本次无需再跟。

### 启动：「点哪都快」这一批做的是「别让第一下等」

**权限探测移出主线程** —— 真正的元凶

`Application.onCreate` 里原来会直接调 `isRootAvailable()` 只为打一行日志。它是
`su id` 的一次 fork + 等待（超时 8 秒）：有 root 的设备上，Root 管理器弹授权框、用户没点，
主线程就会一直等到超时 —— 表现就是「启动白屏几秒」。现在这行日志和 Logcat 提示都挪到后台。

**引擎预热提前到用户点击之前**

`NativeSoEngine` 构造会 dlopen LIEF / XAnSo / unidbg / Frida 四套 native。
现在首屏稳定后（约 4 秒）由低优先级后台线程预热，第一次点「打开文件」不再等这段加载。

**启动分段计时**

应用日志里直接给 `boot=xx ms taixu=xx ms verify=xx ms`，卡在哪一段可以直接读出来，
不再是靠猜。

### 顺带修掉的真 bug

**rootfs 执行超时其实无效**

先阻塞读完管道、再 `waitFor(timeout)` —— 命令「不输出也不退出」时永远走不到超时那一步，
rootfs 里一条 `sleep 999` 就能把执行通道永久占住。现在由看门狗线程到点强杀。

**内核切换后 ExtraKeys 的 `⇤ / ⇥` 是假按钮**（上一批残留）

它们滚的是 BasicTextField 时代的 ScrollState，sora 根本不看它 —— 改成「上移行 / 下移行」。
