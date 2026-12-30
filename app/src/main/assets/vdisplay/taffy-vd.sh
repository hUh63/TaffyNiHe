#!/system/bin/sh
# taffy-vd — 塔菲逆核「隐藏虚拟屏」控制面（shell 侧，uid 2000 / root）
#
# 方案来源：MerlinShieh/vdisplay-android（MIT）的 virtual-display 技能，
# 见同目录 NOTICE.md。宿主任意仍是其 vd.jar（以 shell uid 通过 app_process 建
# VirtualDisplay），本脚本只做控制面，并把所有输出统一为「一行一个 KEY=VALUE」，
# 让 App 侧不再解析自由文本（原方案大量 sed 抓 dumpsys，误判率高）。
#
# 设计约定：
#  - 虚拟屏尺寸/DPI 由宿主按主屏真实 metrics 自适配，本脚本不写死任何分辨率；
#  - 截图一律落 /data/local/tmp（MediaStore 不扫描），由调用方取走并删除，绝不进相册；
#  - 每个动作只调一次 dumpsys（能缓存的都缓存），交互类命令走「状态文件」而不是重新探测。

B=/data/local/tmp
S=$B/vdisplay.state
L=$B/vdisplay.log
J=$B/vd.jar
NAME=taffyvd
SHOT_DIR=$B/.vs

kv() { [ -f "$S" ] && sed -n "s/^$1=//p" "$S" 2>/dev/null | head -1; }

# 进程校验：pid 存活，且（能读到 cmdline 时）确实是虚拟屏宿主 vd.VdMain。
# state 文件跨重启保留：PID 被系统复用时 kill -0 仍为真（且 shell 也能读到新进程 cmdline）
# → 只认 vd.VdMain；否则 start 会误回 ALREADY、cur_disp 指向已不存在的屏、status 报 RUNNING。
pid_ok() {
  [ -n "$1" ] && kill -0 "$1" 2>/dev/null || return 1
  if [ -r "/proc/$1/cmdline" ]; then
    tr '\0' ' ' < "/proc/$1/cmdline" 2>/dev/null | grep -q "vd.VdMain" || return 1
  fi
  return 0
}

running() {
  [ -f "$S" ] || return 1
  pid_ok "$(kv pid)"
}

# 状态文件是「读-改-写」：临时文件带 $$ 只防了写坏，防不了两个进程各自读到旧版再把对方的键
# 覆盖掉（丢 display= → 后续所有输入命令 no_display）。用 mkdir 当互斥锁把读改写串行化；
# 超过 ~3s 拿不到锁认为是死锁（上一次写入者被杀），强拆后继续，避免永久卡住。
lock_state() {
  i=0
  while ! mkdir "$S.lock" 2>/dev/null; do
    i=$((i+1))
    if [ $i -ge 60 ]; then
      rmdir "$S.lock" 2>/dev/null
      mkdir "$S.lock" 2>/dev/null
      break
    fi
    sleep 0.05
  done
}

unlock_state() {
  rmdir "$S.lock" 2>/dev/null
}

setkv() {
  lock_state
  T="$S.tmp.$$"
  { [ -f "$S" ] && grep -v "^$1=" "$S" 2>/dev/null; echo "$1=$2"; } > "$T" 2>/dev/null
  mv -f "$T" "$S" 2>/dev/null
  unlock_state
}

delkv() {
  [ -f "$S" ] || return 0
  lock_state
  T="$S.tmp.$$"
  grep -v "^$1=" "$S" > "$T" 2>/dev/null
  mv -f "$T" "$S" 2>/dev/null
  unlock_state
}

sf_of() {
  dumpsys SurfaceFlinger --display-id 2>/dev/null \
    | sed -n "s/^Display \([0-9]*\) (Virtual display): displayName=\"$NAME\".*/\1/p" | tail -1
}

app_process_bin() {
  if command -v app_process64 >/dev/null 2>&1; then echo app_process64
  elif command -v app_process >/dev/null 2>&1; then echo app_process
  else echo /system/bin/app_process; fi
}

# 某包在「非主屏」上成为前台（topResumedActivity）时所在的 display。
# 永远不返回 display 0：这是虚拟屏的输入/等待类命令，掉回主屏 = 把点击打到用户手机上。
locate() {
  [ -z "$1" ] && return 0
  dumpsys activity activities 2>/dev/null | awk -v p="$1" '
    /^Display #/ { d = substr($2, 2) }
    # 同时认 topResumedActivity= 与 ResumedActivity:{ 两行：部分 ROM 只给后者，
    # 只认前者时 waitact <pkg> 会一直等到超时（而 activity 动作用 top_on_display 是认得出来的）。
    d != "0" && /topResumedActivity=|ResumedActivity:\{/ && index($0, " " p "/") > 0 { print d; exit }'
}

# 虚拟屏命令的目标 display：一律指向虚拟屏自己的 display（kv display），
# 只有虚拟屏没登记过时才去 locate 一个非主屏 display —— 绝不回退到 0（主屏）。
cur_disp() {
  X=$(kv display)
  if [ -n "$X" ] && { [ -z "$1" ] || [ "$1" = "$(kv pkg)" ]; }; then
    echo "$X"; return 0
  fi
  D=$(locate "$1")
  if [ -n "$D" ] && [ "$D" != "0" ]; then echo "$D"; return 0; fi
  [ -n "$X" ] && { echo "$X"; return 0; }
  return 0
}

# ── 无障碍层级助手（uiautomator dump 的 XML 很脆，全部收敛在这里） ──
# 在 dump 里找第 N 个命中节点（精确优先：text / content-desc / resource-id，再退化包含）
ui_find() {
  F=$1; NK=$2; N=${3:-1}
  L=""
  for pat in "text=\"$NK\"" "content-desc=\"$NK\"" "resource-id=\"$NK\""; do
    L=$(tr '>' '\n' < "$F" 2>/dev/null | grep -F -- "$pat" 2>/dev/null | sed -n "${N}p")
    [ -n "$L" ] && break
  done
  if [ -z "$L" ]; then
    L=$(tr '>' '\n' < "$F" 2>/dev/null | grep -F -- "$NK" 2>/dev/null | sed -n "${N}p")
  fi
  printf '%s' "$L"
}

# bounds="[x1,y1][x2,y2]" → "x1 y1 x2 y2"
ui_bounds_xy() {
  printf '%s' "$1" | sed -n 's/.*\[\([0-9-]*\),\([0-9-]*\)\]\[\([0-9-]*\),\([0-9-]*\)\].*/\1 \2 \3 \4/p'
}

# XML → NODE<i>=text|desc|id|bounds|clickable（只保留有文字的节点，最多 $2 个）
ui_nodes() {
  F=$1; MAX=${2:-60}
  command -v awk >/dev/null 2>&1 || return 0
  tr '>' '\n' < "$F" 2>/dev/null | grep '^<node ' | awk -v max="$MAX" -F'"' '
    BEGIN { n = 0 }
    {
      t = ""; d = ""; rid = ""; b = ""; cl = 0
      for (i = 2; i < NF; i += 2) {
        nm = $(i - 1)
        if (nm ~ / text=$/) t = $i
        else if (nm ~ / content-desc=$/) d = $i
        else if (nm ~ / resource-id=$/) rid = $i
        else if (nm ~ / bounds=$/) b = $i
        else if (nm ~ / clickable=$/) cl = ($i == "true") ? 1 : 0
      }
      if (t == "" && d == "" && rid == "") next
      if (b == "") next
      gsub(/\|/, "/", t); gsub(/\|/, "/", d); gsub(/\|/, "/", rid)
      gsub(/[\r\n]/, " ", t); gsub(/[\r\n]/, " ", d); gsub(/[\r\n]/, " ", rid)
      n++
      if (n <= max) printf "NODE%d=%s|%s|%s|%s|%s\n", n, t, d, rid, b, cl
    }'
}

# 把「目标 display 的 UI 层级」dump 到 $1（$2 = display id）。
# 为什么必须带 --windows：不带时 uiautomator dump 永远只给主屏（display 0）的活动窗口，
# 在虚拟屏上按文字点击就会拿主屏的节点坐标去点虚拟屏（点错位置 / 找不到本屏的节点）。
# Android 11+ 的 `uiautomator dump --windows` 按 <display id="N"> 分别输出所有屏，
# 这里只抽出目标 display 那段，其余 XML 形状与普通 dump 完全一致（ui_find/ui_nodes 不用改）。
# 老系统没有 --windows（参数被忽略，只给单屏结果）→ 原样退回，行为和以前一致。
# 失败原因写入全局 UI_ERR（dump_failed / dump_unsupported），调用方用它填 ERROR=。
# dump 必须能自证「这份层级属于目标屏 $UD」：拿别的屏（主屏）的 bounds 去点虚拟屏比报错更糟。
ui_dump_disp() {
  UF=$1; UD=$2; UW=$1.w
  UI_ERR=dump_failed
  rm -f "$UF" "$UW"
  if uiautomator dump --windows --compressed "$UW" >/dev/null 2>&1 && [ -s "$UW" ]; then
    if grep -q '<displays>' "$UW" 2>/dev/null; then
      awk -v d="$UD" '
        BEGIN { needle = "id=\"" d "\"" }
        {
          n = split($0, p, "<display ")
          for (i = 2; i <= n; i++) {
            # 必须带上收尾引号精确比对：index(.., "id=\"1\"") 会把 id="10" 也命中，
            # 虚拟屏 id 涨到两位数后会抽错屏（用别的屏的 bounds 去点虚拟屏）。
            if (substr(p[i], 1, length(needle)) == needle) { print "<display " p[i]; exit }
          }
        }' "$UW" > "$UF" 2>/dev/null
      rm -f "$UW"
      [ -s "$UF" ] && return 0
      rm -f "$UF"
      return 1
    fi
    # --windows 输出不是 <displays> 包裹：只有 XML 里明写 <display id="$UD" 才认
    if grep -qF "<display id=\"$UD\"" "$UW" 2>/dev/null; then
      mv -f "$UW" "$UF" 2>/dev/null
      [ -s "$UF" ] && return 0
      return 1
    fi
    rm -f "$UW"
    UI_ERR=dump_unsupported
    return 1
  fi
  rm -f "$UW"
  if uiautomator dump --compressed "$UF" >/dev/null 2>&1 && [ -s "$UF" ]; then
    # 老系统没有 --windows：dump 只给主屏（display 0），除非 XML 自证是 $UD，否则不接受
    if grep -qF "<display id=\"$UD\"" "$UF" 2>/dev/null; then return 0; fi
    rm -f "$UF"
    UI_ERR=dump_unsupported
    return 1
  fi
  return 1
}
ensure() {
  if ! running; then "$0" start >/dev/null 2>&1; fi
  kv display
}

shot_disp() {
  if [ "$1" = "0" ]; then screencap -p "$2"; return $?; fi
  if screencap -d "$1" -p "$2" 2>/dev/null; then return 0; fi
  SF=$(sf_of)
  if [ -n "$SF" ]; then screencap -d "$SF" -p "$2" 2>/dev/null && return 0; fi
  return 1
}

main_size() {
  # 优先取 Override（用户在「开发者选项 → 最小宽度/显示大小」里改过分辨率的机器上，
  # 虚拟屏按 override 后的真实 metrics 自适配，Physical 是错的）；只调一次 wm。
  SZ=$(wm size 2>/dev/null)
  W=$(printf '%s\n' "$SZ" | sed -n 's/^Override size: //p' | head -1)
  [ -z "$W" ] && W=$(printf '%s\n' "$SZ" | sed -n 's/^Physical size: //p' | head -1)
  DZ=$(wm density 2>/dev/null)
  DN=$(printf '%s\n' "$DZ" | sed -n 's/^Override density: //p' | head -1)
  [ -z "$DN" ] && DN=$(printf '%s\n' "$DZ" | sed -n 's/^Physical density: //p' | head -1)
  if [ -n "$W" ]; then echo "$W@$DN"; fi
}

# 某 display 当前前台的 "pkg/activity"（无则输出空）。一次 dumpsys，waitact/activity 共用。
top_on_display() {
  [ -z "$1" ] && return 0
  dumpsys activity activities 2>/dev/null | awk -v want="$1" '
    /^Display #/ { d = substr($2, 2); next }
    d != want { next }
    /topResumedActivity=|ResumedActivity:\{/ {
      if (match($0, /[A-Za-z0-9_.]+\/[A-Za-z0-9_.$]+/)) { print substr($0, RSTART, RLENGTH); exit }
    }'
}

fg_component() {
  dumpsys activity activities 2>/dev/null | grep -m1 "topResumedActivity=" \
    | sed -n 's/.*ActivityRecord{[^ ]* [^ ]* \([^ ]*\) .*/\1/p'
}

main_task_pkgs() {
  # 只取 Display #0 这一段：原来的 sed '/^Display #0 /,$p' 会一直取到文件末尾，
  # 把虚拟屏（及其它 display）上的任务也当成「主屏已有的任务」 —— park 时据此
  # 选恢复目标，就会把虚拟屏里的包错当成主屏的包。
  dumpsys activity activities 2>/dev/null | awk '
    /^Display #/ { if (in0) exit; in0 = (substr($2, 2) == "0"); next }
    in0' | grep -o "A=[0-9]*:[^ ]*" | sed 's/^A=[0-9]*://' | awk '!seen[$0]++' | head -6
}

# 某 display 下的任务：每行 "taskId|pkg|visible"
tasks_on() {
  dumpsys activity activities 2>/dev/null | awk -v want="$1" '
    /^Display #/ { cur = substr($2, 2); next }
    cur != want { next }
    /^  \* Task\{/ {
      if (id != "") printf "%s|%s|%s\n", id, pkg, vis
      id = ""; pkg = ""; vis = "0"
      if (match($0, /#[0-9]+/)) id = substr($0, RSTART + 1, RLENGTH - 1)
      if (match($0, /A=[0-9]+:[^ }]+/)) { pkg = substr($0, RSTART, RLENGTH); sub(/^A=[0-9]+:/, "", pkg) }
      if ($0 ~ /visible=true/) vis = "1"
    }
    END { if (id != "") printf "%s|%s|%s\n", id, pkg, vis }'
}

# 某 display 上某包的第一个任务 id（没有 → 空）
task_of() {
  [ -z "$2" ] && return 0
  tasks_on "$1" | awk -F'|' -v p="$2" '$2 == p { print $1; exit }'
}

# 某任务是否已在指定 display 上（0 = 是，1 = 否）。
# 给 park / parktask / takeover 用：move-stack 的退出码在部分 ROM 上不可靠（命令找不到 / 任务已被回收），
# 所以移动后再用 dumpsys 复核一次，别把没搬动报成 OK=true（.restore 还会据此写错）。
task_on() {
  [ -z "$1" ] && return 1
  tasks_on "$2" 2>/dev/null | awk -F'|' -v t="$1" '$1 == t { f = 1 } END { exit f ? 0 : 1 }'
}

# 某 display 当前 resumed（最顶层）的包名
top_pkg() {
  dumpsys activity activities 2>/dev/null | awk -v want="$1" '
    /^Display #/ { d = substr($2, 2); next }
    d != want { next }
    /topResumedActivity=|ResumedActivity:/ {
      if (match($0, /[A-Za-z0-9_.]+\/[A-Za-z0-9_.$]+/)) {
        s = substr($0, RSTART, RLENGTH); sub(/\/.*/, "", s); print s; exit
      }
    }'
}

# 全部 display 的任务：每行 "taskId|display|pkg"
# （display 存在 did 里随 task 一起记：等下一行 Task 才 flush 时 cur 已经变了）
tasks_all() {
  dumpsys activity activities 2>/dev/null | awk '
    /^Display #/ { cur = substr($2, 2); next }
    /^  \* Task\{/ {
      if (id != "") printf "%s|%s|%s\n", id, did, pkg
      id = ""; pkg = ""; did = cur
      if (match($0, /#[0-9]+/)) id = substr($0, RSTART + 1, RLENGTH - 1)
      if (match($0, /A=[0-9]+:[^ }]+/)) { pkg = substr($0, RSTART, RLENGTH); sub(/^A=[0-9]+:/, "", pkg) }
    }
    END { if (id != "") printf "%s|%s|%s\n", id, did, pkg }'
}

# 把「不在虚拟屏」的某包任务搬进虚拟屏：回显 "taskId|原display"，没有可搬的返回 1
reclaim_pkg() {
  RL=$(tasks_all 2>/dev/null | awk -F'|' -v p="$1" -v d="$2" '$3 == p && $2 != d { print $1 "|" $2; exit }')
  [ -z "$RL" ] && return 1
  RT=${RL%%|*}; RF=${RL#*|}
  cmd activity display move-stack "$RT" "$2" >/dev/null 2>&1 || am display move-stack "$RT" "$2" >/dev/null 2>&1
  sleep 1
  echo "$RT|$RF"
  return 0
}

state_dump() {
  # 一次读整份 state 文件：原来这里调 8 次 kv（每次 sed+head 两个进程），
  # UI 每 4s 一次的 snapshot 光这段就要 fork 16 个进程。
  SD_D=""; SD_P=""; SD_T=""; SD_PK=""; SD_N=""; SD_Z=""; SD_ST=""; SD_SA=""
  if [ -f "$S" ]; then
    while IFS='=' read -r SD_K SD_V; do
      case "$SD_K" in
        display) SD_D="$SD_V" ;;
        pid) SD_P="$SD_V" ;;
        task) SD_T="$SD_V" ;;
        pkg) SD_PK="$SD_V" ;;
        name) SD_N="$SD_V" ;;
        size) SD_Z="$SD_V" ;;
        start) SD_ST="$SD_V" ;;
        stayon) SD_SA="$SD_V" ;;
      esac
    done < "$S"
  fi
  if pid_ok "$SD_P"; then echo "STATE=RUNNING"; else echo "STATE=STOPPED"; fi
  [ -n "$SD_D" ] && echo "DISPLAY=$SD_D"
  [ -n "$SD_P" ] && echo "PID=$SD_P"
  [ -n "$SD_T" ] && echo "TASK=$SD_T"
  [ -n "$SD_PK" ] && echo "PKG=$SD_PK"
  [ -n "$SD_N" ] && echo "NAME=$SD_N"
  [ -n "$SD_Z" ] && echo "SIZE=$SD_Z"
  if [ -n "$SD_ST" ]; then
    NOW=$(date +%s)
    echo "UPTIME=$((NOW - SD_ST))"
  fi
  [ -n "$SD_SA" ] && echo "STAYON=$SD_SA"
}

case "$1" in
start)
  if running; then echo "STATE=ALREADY"; echo "DISPLAY=$(kv display)"; exit 0; fi
  if [ ! -s "$J" ]; then echo "STATE=FAIL"; echo "ERROR=jar_missing"; exit 1; fi
  rm -f "$S" "$B/vdisplay.stop"
  AP=$(app_process_bin)
  if command -v setsid >/dev/null 2>&1; then
    CLASSPATH="$J" setsid "$AP" /system/bin vd.VdMain --serve > "$L" 2>&1 < /dev/null &
  else
    CLASSPATH="$J" "$AP" /system/bin vd.VdMain --serve > "$L" 2>&1 < /dev/null &
  fi
  i=0
  while [ $i -lt 24 ]; do
    sleep 0.5
    [ -s "$S" ] && break
    i=$((i+1))
  done
  if ! [ -s "$S" ]; then
    echo "STATE=FAIL"; echo "ERROR=start_timeout"
    tail -n 8 "$L" 2>/dev/null | sed 's/^/LN=/'
    exit 1
  fi
  Z=$(main_size)
  [ -n "$Z" ] && setkv size "$Z"
  setkv start "$(date +%s)"
  echo "STATE=STARTED"; echo "DISPLAY=$(kv display)"; echo "PID=$(kv pid)"
  [ -n "$Z" ] && echo "SIZE=$Z"
  ;;
stop)
  if ! running && ! [ -f "$S" ]; then echo "STATE=STOPPED"; exit 0; fi
  # state 文件在下面会被删掉，先读出来（否则后面 kv stayon 恒空 → 恢复逻辑失效）
  STAY=$(kv stayon)
  # 恢复系统设置必须放在「清虚拟屏任务」之前：任务清理对每个 App 都要 force-stop、还可能等 10s，
  # 整个 stop 一旦顶到 App 侧超时被杀（原来 25s），被改掉的 screen_off_timeout / 动画缩放
  # 就会永久留在用户手机上（状态文件还在但进程已死，没人再恢复）。
  # 只有真的开过「保持亮屏」才恢复；否则会把用户原本的充电常亮等设置一并改掉
  if [ -f "$B/.orig_timeout" ] || [ "$STAY" = "1" ]; then
    svc power stayon false >/dev/null 2>&1
  fi
  if [ -f "$B/.orig_timeout" ]; then
    OT=$(cat "$B/.orig_timeout" 2>/dev/null)
    case "$OT" in
      ''|null|*[!0-9]*) ;;
      *) settings put system screen_off_timeout "$OT" >/dev/null 2>&1 ;;
    esac
    rm -f "$B/.orig_timeout"
  fi
  # 恢复被「关闭动画」改动过的系统设置
  if [ -f "$B/.orig_anim" ]; then
    . "$B/.orig_anim"
    case "$WAS_WIN" in ''|null) ;; *) settings put global window_animation_scale "$WAS_WIN" >/dev/null 2>&1 ;; esac
    case "$WAS_TRA" in ''|null) ;; *) settings put global transition_animation_scale "$WAS_TRA" >/dev/null 2>&1 ;; esac
    case "$WAS_ANI" in ''|null) ;; *) settings put global animator_duration_scale "$WAS_ANI" >/dev/null 2>&1 ;; esac
    rm -f "$B/.orig_anim"
  fi
  # 先清虚拟屏上的任务：直接销毁 display 时系统可能把这些任务搬回主屏 ——
  # 用户屏幕会突然被切到那个 App（就是「操作完跳转到对应软件前台」）。只在虚拟屏里跑的直接结束进程；
  # 主屏本来也有同包任务的只按任务移除（不动用户在手机上那份）。
  DST=$(kv display)
  if [ -n "$DST" ]; then
    T0=$(tasks_on 0 2>/dev/null)
    TF=$B/.vd-stop-tasks
    tasks_on "$DST" > "$TF" 2>/dev/null
    while IFS='|' read -r STID STPKG STVIS; do
      [ -z "$STID" ] && continue
      [ -z "$STPKG" ] && continue
      case "$STPKG" in com.android.systemui) continue ;; esac
      if printf '%s\n' "$T0" | awk -F'|' -v p="$STPKG" '$2 == p { f = 1 } END { exit f ? 0 : 1 }'; then
        cmd activity task remove "$STID" >/dev/null 2>&1 < /dev/null || am task remove "$STID" >/dev/null 2>&1 < /dev/null
      else
        am force-stop "$STPKG" >/dev/null 2>&1 < /dev/null
      fi
    done < "$TF"
    rm -f "$TF"
  fi
  touch "$B/vdisplay.stop"
  i=0
  while [ $i -lt 20 ]; do
    sleep 0.5
    running || break
    i=$((i+1))
  done
  P=$(kv pid)
  if [ -n "$P" ]; then
    running && kill "$P" 2>/dev/null
    sleep 0.5
    running && kill -9 "$P" 2>/dev/null
  fi
  sleep 0.5
  rm -f "$S" "$B/vdisplay.stop"
  # 销毁显示会触发焦点重算，可能把已停放的任务重新顶到前台 —— 补一次恢复
  if [ -f "$B/.restore" ]; then
    RG=$(cat "$B/.restore" 2>/dev/null)
    sleep 1
    if [ -n "$RG" ]; then am start -n "$RG" >/dev/null 2>&1; echo "RESTORED=$RG"; fi
    rm -f "$B/.restore"
  fi
  echo "STATE=STOPPED"
  ;;
status)
  state_dump
  ;;
info)
  state_dump
  Z=$(main_size); [ -n "$Z" ] && echo "MAIN=$Z"
  echo "UID=$(id -u 2>/dev/null)"
  echo "SELINUX=$(getenforce 2>/dev/null)"
  echo "SF=$(sf_of)"
  ;;
diag)
  echo "UID=$(id -u 2>/dev/null)"
  echo "SELINUX=$(getenforce 2>/dev/null)"
  echo "JAR=$( [ -s "$J" ] && echo OK || echo MISSING )"
  echo "SCRIPT=OK"
  echo "APP_PROCESS=$(command -v app_process64 2>/dev/null || command -v app_process 2>/dev/null || echo none)"
  echo "SETSID=$(command -v setsid 2>/dev/null || echo none)"
  echo "SCREENCAP=$(command -v screencap 2>/dev/null || echo none)"
  echo "INPUT=$(command -v input 2>/dev/null || echo none)"
  Z=$(main_size); [ -n "$Z" ] && echo "MAIN=$Z"
  echo "SF=$(sf_of)"
  echo "LOGLINES=$(wc -l < "$L" 2>/dev/null || echo 0)"
  ;;
log)
  N=${2:-30}
  i=1
  tail -n "$N" "$L" 2>/dev/null | while IFS= read -r line; do
    echo "L$i=$line"
    i=$((i+1))
  done
  ;;
launch)
  PKG=$2
  [ -z "$PKG" ] && { echo "STATE=FAIL"; echo "ERROR=package_required"; exit 1; }
  D=$(ensure)
  [ -z "$D" ] && { echo "STATE=FAIL"; echo "ERROR=no_display"; exit 1; }
  if [ -n "$3" ]; then
    case "$3" in
      */*) C="$3" ;;
      .*) C="$PKG/$3" ;;
      "$PKG".*) C="$PKG/$3" ;;
      *) C="$PKG/.$3" ;;
    esac
  else
    C=$(cmd package resolve-activity --brief -c android.intent.category.LAUNCHER "$PKG" 2>/dev/null | tail -1)
  fi
  case "$C" in
    */*)
      # 只允许落在虚拟屏：不能把手机切到该应用前台。
      #  - 主屏已有同包任务时，普通 am start 会被系统「复用」到主屏那个任务上（手机就被切过去了），
      #    所以带 -f 0x10800000（NEW_TASK|MULTIPLE_TASK）强制在虚拟屏里起新任务；
      #  - 系统仍不认（singleTask/singleInstance 无视 MULTIPLE_TASK）→ 结束主屏那份再投到虚拟屏；
      #  - 最后兜底：把落在别的屏的任务搬回虚拟屏。
      TM=$(task_of 0 "$PKG")
      if [ -n "$TM" ]; then
        OUT=$(am start --display "$D" -f 0x10800000 -n "$C" 2>&1 | tail -1)
      else
        OUT=$(am start --display "$D" -n "$C" 2>&1 | tail -1)
      fi
      sleep 1.2
      FIX=""
      T=$(task_of "$D" "$PKG")
      if [ -z "$T" ] && [ -n "$(task_of 0 "$PKG")" ]; then
        am force-stop "$PKG" >/dev/null 2>&1
        sleep 0.5
        OUT=$(am start --display "$D" -f 0x10800000 -n "$C" 2>&1 | tail -1)
        sleep 1.2
        FIX="stopped_main"
        T=$(task_of "$D" "$PKG")
      fi
      if [ -z "$T" ]; then
        RV=$(reclaim_pkg "$PKG" "$D")
        if [ -n "$RV" ]; then sleep 0.8; FIX="moved_from_${RV#*|}"; fi
        T=$(task_of "$D" "$PKG")
      fi
      if [ -n "$T" ] && [ "$(top_pkg "$D")" != "$PKG" ]; then
        # 任务在虚拟屏里但不在前台 → 再起一次，让它在虚拟屏内回到前台
        am start --display "$D" -n "$C" >/dev/null 2>&1
        sleep 0.6
      fi
      if [ -z "$T" ]; then
        echo "STATE=FAIL"; echo "ERROR=launch_off_display"; echo "PKG=$PKG"; echo "DISPLAY=$D"
        [ -n "$OUT" ] && echo "MSG=$OUT"
        exit 1
      fi
      setkv task "$T"
      setkv pkg "$PKG"
      setkv name "$PKG"
      echo "STATE=LAUNCHED"; echo "DISPLAY=$D"; echo "TASK=$T"; echo "COMPONENT=$C"
      [ -n "$FIX" ] && echo "ISOLATED=$FIX"
      [ -n "$OUT" ] && echo "MSG=$OUT"
      ;;
    *)
      echo "STATE=FAIL"; echo "ERROR=no_launcher"; echo "PKG=$PKG"; exit 1
      ;;
  esac
  ;;
where)
  echo "DISPLAY=$(cur_disp "$2")"
  echo "PKG=$( [ -n "$2" ] && echo "$2" || kv pkg )"
  ;;
# 虚拟屏当前前台的组件（pkg/activity）：一次 dumpsys，让「现在在哪个页面」可查，
# 而不是只能 waitact 等 20 秒。没有前台页面回 FOUND=0（不是错误）。
activity)
  D=$(cur_disp "${2:-}")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  TOP=$(top_on_display "$D")
  echo "DISPLAY=$D"
  if [ -n "$TOP" ]; then
    echo "OK=true"; echo "FOUND=1"; echo "TOP=$TOP"
    echo "PKG=${TOP%%/*}"
    echo "ACT=${TOP#*/}"
  else
    echo "OK=true"; echo "FOUND=0"
  fi
  ;;
tap)
  D=$(cur_disp "$4")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  if input -d "$D" tap "$2" "$3" 2>/dev/null; then
    echo "OK=true"; echo "DISPLAY=$D"
  else
    echo "OK=false"; echo "ERROR=input_failed"; echo "DISPLAY=$D"; exit 1
  fi
  ;;
swipe)
  D=$(cur_disp "$7")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  MS=${6:-300}
  if input -d "$D" swipe "$2" "$3" "$4" "$5" "$MS" 2>/dev/null; then
    echo "OK=true"; echo "DISPLAY=$D"
  else
    echo "OK=false"; echo "ERROR=input_failed"; echo "DISPLAY=$D"; exit 1
  fi
  ;;
# 长按：同点 swipe 800ms（等价 long press，不需要 root 注入库）
longpress)
  D=$(cur_disp "$4")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  if input -d "$D" swipe "$2" "$3" "$2" "$3" 800 2>/dev/null; then
    echo "OK=true"; echo "DISPLAY=$D"
  else
    echo "OK=false"; echo "ERROR=input_failed"; echo "DISPLAY=$D"; exit 1
  fi
  ;;
# 双击：两次 tap 之间 120ms（设备侧连发，省一次往返）
dtap)
  D=$(cur_disp "$4")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  input -d "$D" tap "$2" "$3" 2>/dev/null
  sleep 0.12
  if input -d "$D" tap "$2" "$3" 2>/dev/null; then
    echo "OK=true"; echo "DISPLAY=$D"
  else
    echo "OK=false"; echo "ERROR=input_failed"; echo "DISPLAY=$D"; exit 1
  fi
  ;;
key)
  D=$(cur_disp "$3")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  if input -d "$D" keyevent "$2" 2>/dev/null; then
    echo "OK=true"; echo "DISPLAY=$D"
  else
    echo "OK=false"; echo "ERROR=input_failed"; echo "DISPLAY=$D"; exit 1
  fi
  ;;
text)
  D=$(cur_disp "$3")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  if input -d "$D" text "$2" 2>/dev/null; then
    echo "OK=true"; echo "DISPLAY=$D"
  else
    echo "OK=false"; echo "ERROR=input_failed"; echo "DISPLAY=$D"; exit 1
  fi
  ;;
shot)
  # shot [pkg] [force] [md5key]
  #  - 路径固定落在 /data/local/tmp/.vs（MediaStore 不扫描），调用方取走后立即删除；
  #  - 默认按 md5 去重：画面与上一张完全相同就只回 UNCHANGED=1（自动刷新时 90% 的帧是静止的，
  #    省掉整帧 base64 回传）；force=1 时强制返回画面。
  #  - md5key 隔离去重缓存：同一块屏可能有多个消费方（页面自动刷新 / 实时轮询 / MCP shot），
  #    共用一份 last-<d>.md5 时，页面一刷新 MCP/脚本的 shot 就会被判 UNCHANGED 且拿不到图。
  mkdir -p "$SHOT_DIR" 2>/dev/null
  P=$SHOT_DIR/vd-$$-$(date +%s).png
  D=$(cur_disp "$2")
  FORCE=$3
  KEY=$4
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  rm -f "$P"
  if ! shot_disp "$D" "$P"; then
    rm -f "$P"
    echo "OK=false"; echo "ERROR=shot_failed"; echo "DISPLAY=$D"; exit 1
  fi
  SZ=$(stat -c %s "$P" 2>/dev/null || echo 0)
  NEW=$(md5sum "$P" 2>/dev/null | cut -d' ' -f1)
  MD5F="$SHOT_DIR/last-$D${KEY:+-$KEY}.md5"
  OLD=$(cat "$MD5F" 2>/dev/null)
  if [ "$FORCE" != "1" ] && [ -n "$OLD" ] && [ "$OLD" = "$NEW" ]; then
    rm -f "$P"
    echo "OK=true"; echo "UNCHANGED=1"; echo "MD5=$NEW"; echo "SIZE=$SZ"; echo "DISPLAY=$D"
    exit 0
  fi
  [ -n "$NEW" ] && echo "$NEW" > "$MD5F"
  echo "OK=true"; echo "SHOT=$P"; echo "SIZE=$SZ"; echo "MD5=$NEW"; echo "DISPLAY=$D"
  ;;
# 等到画面发生变化（设备侧轮询，避免 App 反复往返）：
#   wait [timeoutSec] [pkg]
wait)
  T=${2:-20}
  case "$T" in ''|*[!0-9]*) T=20 ;; esac
  [ "$T" -gt 30 ] 2>/dev/null && T=30
  [ "$T" -lt 2 ] 2>/dev/null && T=2
  # 新建/清理过 /data/local/tmp 后 .vs 目录不存在：wait 是唯一漏了建目录的截图类动作，
  # 结果 screencap 写文件失败被报成 shot_failed（误报「显示器未运行」）。
  mkdir -p "$SHOT_DIR" 2>/dev/null
  D=$(cur_disp "$3")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  A=$SHOT_DIR/w-$D-$$-a.png
  B=$SHOT_DIR/w-$D-$$-b.png
  if ! shot_disp "$D" "$A"; then rm -f "$A"; echo "OK=false"; echo "ERROR=shot_failed"; exit 1; fi
  H1=$(md5sum "$A" 2>/dev/null | cut -d' ' -f1)
  T0=$(date +%s)
  EL=0
  while true; do
    sleep 0.4
    if ! shot_disp "$D" "$B"; then break; fi
    EL=$(( ($(date +%s) - T0) * 1000 ))
    H2=$(md5sum "$B" 2>/dev/null | cut -d' ' -f1)
    if [ "$H1" != "$H2" ]; then
      echo "OK=true"; echo "CHANGED=1"; echo "SHOT=$B"
      echo "SIZE=$(stat -c %s "$B" 2>/dev/null || echo 0)"
      echo "WAITED=$EL"; echo "DISPLAY=$D"
      rm -f "$A"
      exit 0
    fi
    [ "$EL" -ge $((T * 1000)) ] && break
  done
  rm -f "$A" "$B"
  echo "OK=true"; echo "CHANGED=0"; echo "WAITED=$EL"; echo "DISPLAY=$D"
  ;;
# 等到「目标应用成为前台」或「前台 activity 命中」：
#   waitact [timeoutSec] [pkg] [activityTail]
# 比「App 侧每 300ms 截一张图判断」便宜得多（dumpsys 一次 ≈ 30~60ms，截图 ≈ 100~300ms
# 且会产生文件 IO），是「Start App → 等它真的起来 → 再操作」的推荐写法。
# 找不到时回 FOUND=0（不是错误：调用方可以据此降级），只有显示器不存在才 OK=false。
waitact)
  T=${2:-15}
  case "$T" in ''|*[!0-9]*) T=15 ;; esac
  [ "$T" -gt 30 ] 2>/dev/null && T=30
  [ "$T" -lt 2 ] 2>/dev/null && T=2
  WP=$3
  WA=$4
  T0=$(date +%s)
  EL=0
  while [ $EL -lt $((T * 1000)) ]; do
    D=""
    if [ -n "$WP" ]; then
      D=$(locate "$WP")
    else
      D=$(cur_disp "")
    fi
    if [ -n "$D" ]; then
      if [ -z "$WA" ]; then
        echo "OK=true"; echo "FOUND=1"; echo "DISPLAY=$D"; echo "WAITED=$EL"; exit 0
      fi
      TOP=$(top_on_display "$D")
      case "$TOP" in
        *"$WA"*) echo "OK=true"; echo "FOUND=1"; echo "DISPLAY=$D"; echo "TOP=$TOP"; echo "WAITED=$EL"; exit 0 ;;
      esac
    fi
    sleep 0.4
    # 真实经过时间：原来只 EL+=400，漏掉每轮 dumpsys 的耗时（30~100ms），T=15 时实际要等 17 秒多。
    # 取「累计睡眠」与「墙钟」的较大值：既不会被 dumpsys 拖长，也不会因 date 只有 1s 粒度而拖长。
    ELW=$(( ($(date +%s) - T0) * 1000 ))
    EL=$((EL + 400))
    [ "$ELW" -gt "$EL" ] && EL=$ELW
  done
  echo "OK=true"; echo "FOUND=0"; echo "WAITED=$EL"; exit 0
  ;;
# 等到画面「稳定」（连续相同帧累计 ≥ stableMs）：
#   waitstable [timeoutSec] [stableMs] [pkg]
# 「点进去 → 等它加载完」用它，比固定 sleep 更快也更稳（加载慢时不误判，加载快时不多等）。
waitstable)
  T=${2:-12}
  case "$T" in ''|*[!0-9]*) T=12 ;; esac
  [ "$T" -gt 30 ] 2>/dev/null && T=30
  [ "$T" -lt 2 ] 2>/dev/null && T=2
  SM=${3:-700}
  case "$SM" in ''|*[!0-9]*) SM=700 ;; esac
  [ "$SM" -gt 5000 ] 2>/dev/null && SM=5000
  mkdir -p "$SHOT_DIR" 2>/dev/null
  D=$(cur_disp "$4")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  A=$SHOT_DIR/s-$D-$$-a.png
  B=$SHOT_DIR/s-$D-$$-b.png
  if ! shot_disp "$D" "$A"; then rm -f "$A"; echo "OK=false"; echo "ERROR=shot_failed"; exit 1; fi
  H1=$(md5sum "$A" 2>/dev/null | cut -d' ' -f1)
  T0=$(date +%s)
  LAST=$(date +%s)
  EL=0
  STABLE=0
  while true; do
    sleep 0.3
    if ! shot_disp "$D" "$B"; then break; fi
    NOW=$(date +%s)
    EL=$(( (NOW - T0) * 1000 ))
    H2=$(md5sum "$B" 2>/dev/null | cut -d' ' -f1)
    if [ "$H1" = "$H2" ]; then
      STABLE=$(( (NOW - LAST) * 1000 ))
      if [ "$EL" -ge "$SM" ] && [ "$STABLE" -ge "$SM" ]; then
        echo "OK=true"; echo "STABLE=1"; echo "SHOT=$B"
        echo "SIZE=$(stat -c %s "$B" 2>/dev/null || echo 0)"
        echo "WAITED=$EL"; echo "DISPLAY=$D"
        rm -f "$A"
        exit 0
      fi
    else
      STABLE=0
      LAST=$NOW
      H1=$H2
    fi
    [ "$EL" -ge $((T * 1000)) ] && break
  done
  rm -f "$A" "$B"
  echo "OK=true"; echo "STABLE=0"; echo "WAITED=$EL"; echo "DISPLAY=$D"
  ;;
# 按无障碍文字/ID 点击（摆脱写死坐标）：
#   taptext <needle> [pkg] [nth]
# needle 可以是 text / content-desc / resource-id（先精确匹配，再退化成本地包含）。
# nth 选第几个命中（同名控件出现多次时点第 n 个，默认 1）。
# 坐标由 dump 出来的 bounds 现算中心点，所以换分辨率、换语言、换了行位置都不影响。
# dump 一次 1~3s，比写死坐标慢，但脚本不会因为「按钮下移了 20dp」就整段失效。
taptext)
  NK=$2
  NTH=${4:-1}
  case "$NTH" in ''|*[!0-9]*) NTH=1 ;; esac
  [ "$NTH" -lt 1 ] && NTH=1
  [ -z "$NK" ] && { echo "OK=false"; echo "ERROR=needle_required"; exit 1; }
  D=$(cur_disp "$3")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  mkdir -p "$SHOT_DIR" 2>/dev/null
  F=$SHOT_DIR/tap-$$-$(date +%s).xml
  if ! ui_dump_disp "$F" "$D"; then
    rm -f "$F"; echo "OK=false"; echo "ERROR=${UI_ERR:-dump_failed}"; exit 1
  fi
  if [ ! -s "$F" ]; then
    rm -f "$F"; echo "OK=false"; echo "ERROR=dump_empty"; exit 1
  fi
  L=$(ui_find "$F" "$NK" "$NTH")
  if [ -z "$L" ]; then
    rm -f "$F"; echo "OK=false"; echo "ERROR=not_found"; echo "NEEDLE=$NK"; echo "NTH=$NTH"; exit 1
  fi
  B=$(printf '%s' "$L" | grep -o 'bounds="\[[0-9-]*,[0-9-]*\]\[[0-9-]*,[0-9-]*\]"' 2>/dev/null | head -1)
  rm -f "$F"
  XY=$(ui_bounds_xy "$B")
  if [ -z "$XY" ]; then
    echo "OK=false"; echo "ERROR=bad_bounds"; echo "NEEDLE=$NK"; exit 1
  fi
  set -- $XY
  CX=$(( ($1 + $3) / 2 ))
  CY=$(( ($2 + $4) / 2 ))
  if input -d "$D" tap "$CX" "$CY" 2>/dev/null; then
    echo "OK=true"; echo "X=$CX"; echo "Y=$CY"; echo "DISPLAY=$D"
    echo "BOUNDS=$1,$2,$3,$4"; echo "NTH=$NTH"
  else
    echo "OK=false"; echo "ERROR=input_failed"; echo "X=$CX"; echo "Y=$CY"; echo "DISPLAY=$D"
    exit 1
  fi
  ;;
# 等某段文字出现（自动化里「等页面加载完 / 等按钮出现」）：
#   waittext <needle> <timeoutSec> <nth> <pkg>
# 每次 dump 1~3s，所以是「轮询 dump」；超时回 FOUND=0（不是错误），全程 dump 失败才报 dump_failed。
waittext)
  NK=$2
  T=${3:-8}
  NTH=${4:-1}
  case "$T" in ''|*[!0-9]*) T=8 ;; esac
  [ "$T" -lt 1 ] && T=1
  [ "$T" -gt 30 ] && T=30
  case "$NTH" in ''|*[!0-9]*) NTH=1 ;; esac
  [ "$NTH" -lt 1 ] && NTH=1
  [ -z "$NK" ] && { echo "OK=false"; echo "ERROR=needle_required"; exit 1; }
  D=$(cur_disp "$5")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  mkdir -p "$SHOT_DIR" 2>/dev/null
  F=$SHOT_DIR/wait-$$-$(date +%s).xml
  T0=$(date +%s)
  TRY=0
  FOUND=0
  BAD=0
  B=""
  while true; do
    TRY=$((TRY + 1))
    if ui_dump_disp "$F" "$D" && [ -s "$F" ]; then
      L=$(ui_find "$F" "$NK" "$NTH")
      if [ -n "$L" ]; then
        FOUND=1
        B=$(printf '%s' "$L" | grep -o 'bounds="\[[0-9-]*,[0-9-]*\]\[[0-9-]*,[0-9-]*\]"' 2>/dev/null | head -1)
        break
      fi
    else
      BAD=$((BAD + 1))
    fi
    NOW=$(date +%s)
    [ $((NOW - T0)) -ge "$T" ] && break
    sleep 0.6
  done
  rm -f "$F"
  WAITED=$(( ($(date +%s) - T0) * 1000 ))
  [ "$WAITED" -gt $((T * 1000)) ] && WAITED=$((T * 1000))
  if [ "$FOUND" != "1" ] && [ "$TRY" -gt 0 ] && [ "$BAD" -ge "$TRY" ]; then
    echo "OK=false"; echo "ERROR=${UI_ERR:-dump_failed}"
    echo "HINT=uiautomator 需要系统可用的 Accessibility；部分 ROM 在虚拟屏上无法 dump"
    exit 1
  fi
  echo "OK=true"; echo "FOUND=$FOUND"; echo "WAITED=$WAITED"; echo "NTH=$NTH"
  [ "$FOUND" = "1" ] && echo "BOUNDS=$B"
  ;;
# 等某段文字消失（等「加载中/转圈」这类遮罩退场；与 waittext 成对）：
#   waitgone <needle> <timeoutSec> [pkg]
# 命中 = 某次 dump 成功且不再含该文字（GONE=1）；超时仍可见 → GONE=0（不是错误）；
# 全程 dump 失败 → dump_failed（uiautomator 不可用，不能假装文字已消失）。
waitgone)
  NK=$2
  T=${3:-8}
  case "$T" in ''|*[!0-9]*) T=8 ;; esac
  [ "$T" -lt 1 ] && T=1
  [ "$T" -gt 30 ] && T=30
  [ -z "$NK" ] && { echo "OK=false"; echo "ERROR=needle_required"; exit 1; }
  D=$(cur_disp "$4")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  mkdir -p "$SHOT_DIR" 2>/dev/null
  F=$SHOT_DIR/gone-$$-$(date +%s).xml
  T0=$(date +%s)
  TRY=0
  BAD=0
  GONE=0
  while true; do
    TRY=$((TRY + 1))
    if ui_dump_disp "$F" "$D" && [ -s "$F" ]; then
      L=$(ui_find "$F" "$NK" 1)
      if [ -z "$L" ]; then
        GONE=1
        break
      fi
    else
      BAD=$((BAD + 1))
    fi
    NOW=$(date +%s)
    [ $((NOW - T0)) -ge "$T" ] && break
    sleep 0.6
  done
  rm -f "$F"
  WAITED=$(( ($(date +%s) - T0) * 1000 ))
  [ "$WAITED" -gt $((T * 1000)) ] && WAITED=$((T * 1000))
  if [ "$GONE" != "1" ] && [ "$TRY" -gt 0 ] && [ "$BAD" -ge "$TRY" ]; then
    echo "OK=false"; echo "ERROR=${UI_ERR:-dump_failed}"
    echo "HINT=uiautomator 需要系统可用的 Accessibility；部分 ROM 在虚拟屏上无法 dump"
    exit 1
  fi
  echo "OK=true"; echo "GONE=$GONE"; echo "WAITED=$WAITED"
  ;;
# 当前页面的节点清单（给人和 AI「看这一屏上有什么」）：
#   uilist [pkg] [max]
uilist)
  MAX=${3:-60}
  case "$MAX" in ''|*[!0-9]*) MAX=60 ;; esac
  [ "$MAX" -gt 200 ] && MAX=200
  D=$(cur_disp "$2")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  mkdir -p "$SHOT_DIR" 2>/dev/null
  F=$SHOT_DIR/list-$$-$(date +%s).xml
  if ! ui_dump_disp "$F" "$D"; then
    rm -f "$F"; echo "OK=false"; echo "ERROR=${UI_ERR:-dump_failed}"
    echo "HINT=uiautomator 需要系统可用的 Accessibility；部分 ROM 在虚拟屏上无法 dump"
    exit 1
  fi
  if [ ! -s "$F" ]; then rm -f "$F"; echo "OK=false"; echo "ERROR=dump_empty"; exit 1; fi
  SZ=$(stat -c %s "$F" 2>/dev/null || echo 0)
  echo "OK=true"; echo "SIZE=$SZ"; echo "DISPLAY=$D"
  ui_nodes "$F" "$MAX"
  rm -f "$F"
  ;;
# 无障碍层级里是否含某段文字（断言「按钮/标题真的在」）：
#   ui <needle>
# 只把「有没有命中」回传（FOUND=1/0），XML 本身不出设备 —— dump 一次要 1~3s、
# 层级动辄几百 KB，回传给 App 纯属浪费。dump 失败时明确回 ERROR=dump_failed，
# 不假装「没找到」（那是两件完全不同的事）。
# ui <needle> [pkg] —— pkg 给出时按该包定位所在屏（与 uilist/taptext 一致）
ui)
  NK=$2
  [ -z "$NK" ] && { echo "OK=false"; echo "ERROR=needle_required"; exit 1; }
  D=$(cur_disp "${3:-}")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  mkdir -p "$SHOT_DIR" 2>/dev/null
  F=$SHOT_DIR/ui-$$-$(date +%s).xml
  if ! ui_dump_disp "$F" "$D"; then
    rm -f "$F"
    echo "OK=false"; echo "ERROR=${UI_ERR:-dump_failed}"
    echo "HINT=uiautomator 需要系统可用的 Accessibility；部分 ROM 在虚拟屏上无法 dump"
    exit 1
  fi
  if [ ! -s "$F" ]; then
    rm -f "$F"; echo "OK=false"; echo "ERROR=dump_empty"; exit 1
  fi
  SZ=$(stat -c %s "$F" 2>/dev/null || echo 0)
  if grep -qF -- "$NK" "$F" 2>/dev/null; then
    echo "OK=true"; echo "FOUND=1"; echo "SIZE=$SZ"
  else
    echo "OK=true"; echo "FOUND=0"; echo "SIZE=$SZ"
  fi
  rm -f "$F"
  ;;
# 状态 + 任务一次取回（UI 每轮只起一次特权 shell，而不是两次）
snapshot)
  state_dump
  D=$(kv display)
  if [ -n "$D" ]; then
    dumpsys activity activities 2>/dev/null | awk -v want="$D" '
      /^Display #/ { cur = substr($2, 2); next }
      cur != want { next }
      /^  \* Task\{/ {
        if (id != "") printf "TASK%d=%s|%s|%s\n", n, id, pkg, vis
        n++; id=""; pkg=""; vis="0"
        if (match($0, /#[0-9]+/)) id = substr($0, RSTART+1, RLENGTH-1)
        if (match($0, /A=[0-9]+:[^ }]+/)) { pkg = substr($0, RSTART, RLENGTH); sub(/^A=[0-9]+:/, "", pkg) }
        if ($0 ~ /visible=true/) vis="1"
      }
      END { if (id != "") printf "TASK%d=%s|%s|%s\n", n, id, pkg, vis }'
  fi
  ;;
# 保持亮屏：绕过「锁屏/息屏时虚拟屏失效」。
# 记录原始 screen_off_timeout，off/stop 时恢复（不留副作用）。
screenon)
  MODE=$2
  if [ "$MODE" = "off" ]; then
    if [ -f "$B/.orig_timeout" ] || [ "$(kv stayon)" = "1" ]; then
      svc power stayon false >/dev/null 2>&1
    fi
    if [ -f "$B/.orig_timeout" ]; then
      OT=$(cat "$B/.orig_timeout" 2>/dev/null)
      case "$OT" in
        ''|null|*[!0-9]*) ;;
        *) settings put system screen_off_timeout "$OT" >/dev/null 2>&1 ;;
      esac
      rm -f "$B/.orig_timeout"
    fi
    delkv stayon
    echo "OK=true"; echo "STAYON=0"
    exit 0
  fi
  if [ ! -f "$B/.orig_timeout" ]; then
    settings get system screen_off_timeout > "$B/.orig_timeout" 2>/dev/null
  fi
  svc power stayon true >/dev/null 2>&1
  settings put system screen_off_timeout 2147483647 >/dev/null 2>&1
  input keyevent KEYCODE_WAKEUP >/dev/null 2>&1
  wm dismiss-keyguard >/dev/null 2>&1
  setkv stayon 1
  echo "OK=true"; echo "STAYON=1"
  ;;
# 唤醒 + 尝试解除锁屏（有密码/图案时只能到解锁界面）
wake)
  input keyevent KEYCODE_WAKEUP >/dev/null 2>&1
  wm dismiss-keyguard >/dev/null 2>&1
  W=$(dumpsys power 2>/dev/null | sed -n 's/.*mWakefulness=\([A-Za-z]*\).*/\1/p' | head -1)
  echo "OK=true"; echo "WAKE=${W:-unknown}"
  ;;
# 关闭系统动画缩放（0）加速/稳定自动化；off/0 恢复原值（原值存 .orig_anim，stop 时也会恢复）
anim)
  MODE=${2:-1}
  if [ "$MODE" = "0" ] || [ "$MODE" = "off" ]; then
    if [ -f "$B/.orig_anim" ]; then
      . "$B/.orig_anim"
      case "$WAS_WIN" in ''|null) ;; *) settings put global window_animation_scale "$WAS_WIN" >/dev/null 2>&1 ;; esac
      case "$WAS_TRA" in ''|null) ;; *) settings put global transition_animation_scale "$WAS_TRA" >/dev/null 2>&1 ;; esac
      case "$WAS_ANI" in ''|null) ;; *) settings put global animator_duration_scale "$WAS_ANI" >/dev/null 2>&1 ;; esac
      rm -f "$B/.orig_anim"
    fi
    echo "OK=true"; echo "ANIM=0"
    exit 0
  fi
  if [ ! -f "$B/.orig_anim" ]; then
    {
      echo "WAS_WIN=$(settings get global window_animation_scale 2>/dev/null)"
      echo "WAS_TRA=$(settings get global transition_animation_scale 2>/dev/null)"
      echo "WAS_ANI=$(settings get global animator_duration_scale 2>/dev/null)"
    } > "$B/.orig_anim"
  fi
  settings put global window_animation_scale 0 >/dev/null 2>&1
  settings put global transition_animation_scale 0 >/dev/null 2>&1
  settings put global animator_duration_scale 0 >/dev/null 2>&1
  echo "OK=true"; echo "ANIM=1"
  ;;
# 当前输入法（判断能否用 ADBKeyboard 输入非 ASCII）
ime)
  echo "IME=$(settings get secure default_input_method 2>/dev/null)"
  ;;
# ADBKeyboard 广播输入（UTF-8 base64），用于中文等非 ASCII 文本。
# 前提：装了 ADBKeyboard 且当前输入法是它 —— 否则广播会被忽略或打到别处。
textb64)
  if am broadcast -a ADB_INPUT_B64 --es msg "$2" >/dev/null 2>&1; then
    echo "OK=true"; echo "VIA=adbkeyboard"
  else
    echo "OK=false"; echo "ERROR=b64_input_failed"
  fi
  ;;
# 列出虚拟屏上的任务：TASK<n>=<taskId>|<pkg>|<visible>
tasks)
  D=$(kv display)
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  echo "OK=true"; echo "DISPLAY=$D"
  dumpsys activity activities 2>/dev/null | awk -v want="$D" '
    /^Display #/ { cur = substr($2, 2); next }
    cur != want { next }
    /^  \* Task\{/ {
      if (id != "") printf "TASK%d=%s|%s|%s\n", n, id, pkg, vis
      n++; id=""; pkg=""; vis="0"
      if (match($0, /#[0-9]+/)) id = substr($0, RSTART+1, RLENGTH-1)
      if (match($0, /A=[0-9]+:[^ }]+/)) { pkg = substr($0, RSTART, RLENGTH); sub(/^A=[0-9]+:/, "", pkg) }
      if ($0 ~ /visible=true/) vis="1"
    }
    END { if (id != "") printf "TASK%d=%s|%s|%s\n", n, id, pkg, vis }'
  ;;
# 把单个任务搬到主屏（其余任务留在虚拟屏）
parktask)
  T=$2
  [ -z "$T" ] && { echo "OK=false"; echo "ERROR=task_required"; exit 1; }
  cmd activity display move-stack "$T" 0 >/dev/null 2>&1 || am display move-stack "$T" 0 >/dev/null 2>&1
  sleep 1
  if task_on "$T" 0; then
    echo "OK=true"; echo "MOVED=$T"
  else
    echo "OK=false"; echo "ERROR=move_failed"; echo "TASK=$T"
    exit 1
  fi
  ;;
# 录屏（虚拟屏），默认 60s / 4Mbps；stop 时返回文件路径
record)
  SUB=$2
  mkdir -p "$SHOT_DIR" 2>/dev/null
  # record state：设备侧是否正在录（页面/App 重启后对齐状态用；否则「设备在录、界面显示未录」
  # 再点录制会起第二个 screenrecord）。
  if [ "$SUB" = "state" ]; then
    PID=$(cat "$SHOT_DIR/rec.pid" 2>/dev/null)
    if [ -n "$PID" ] && kill -0 "$PID" 2>/dev/null; then
      echo "OK=true"; echo "RECORDING=1"; echo "PID=$PID"
      echo "FILE=$(cat "$SHOT_DIR/rec.path" 2>/dev/null)"
    else
      echo "OK=true"; echo "RECORDING=0"
    fi
    exit 0
  fi
  if [ "$SUB" = "stop" ]; then
    PIDF=$SHOT_DIR/rec.pid
    if [ -f "$PIDF" ]; then
      PID=$(cat "$PIDF" 2>/dev/null)
      if [ -n "$PID" ]; then
        kill -INT "$PID" 2>/dev/null
        # screenrecord 收到 SIGINT 后要把 moov 索引写完才退出：固定 sleep 1 太短时
        # 拿到的 mp4 可能没索引（部分播放器直接报坏文件）。这里等它自己退出（最多 4s），
        # 超时仍在才强杀，避免删掉 pidfile 后留一个还在录的孤儿进程。
        r=0
        while [ $r -lt 20 ] && kill -0 "$PID" 2>/dev/null; do sleep 0.2; r=$((r+1)); done
        kill -0 "$PID" 2>/dev/null && kill -9 "$PID" 2>/dev/null
      fi
      rm -f "$PIDF"
    fi
    # 只认本次 start 记下的 rec.path：原来用 ls -t | head -1 兜底，start 没产出文件时会把
    # 上一轮遗留的 rec-*.mp4 当成本次录制交回（用户拿到一段与刚才操作无关的视频）。
    F=$(cat "$SHOT_DIR/rec.path" 2>/dev/null)
    rm -f "$SHOT_DIR/rec.path"
    if [ -n "$F" ] && [ -f "$F" ]; then
      echo "OK=true"; echo "FILE=$F"
      echo "SIZE=$(stat -c %s "$F" 2>/dev/null || echo 0)"
    else
      echo "OK=false"; echo "ERROR=no_recording"
    fi
    exit 0
  fi
  # 已有 screenrecord 还在跑：拒绝再起一个（旧实现覆盖 rec.pid → 旧进程永远杀不掉、成孤儿）。
  OP=$(cat "$SHOT_DIR/rec.pid" 2>/dev/null)
  if [ -n "$OP" ] && kill -0 "$OP" 2>/dev/null; then
    echo "OK=false"; echo "ERROR=already_recording"; echo "PID=$OP"
    exit 1
  fi
  D=$(kv display)
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  if ! command -v screenrecord >/dev/null 2>&1; then
    echo "OK=false"; echo "ERROR=screenrecord_missing"; exit 1
  fi
  TL=${3:-60}
  case "$TL" in ''|*[!0-9]*) TL=60 ;; esac
  [ "$TL" -gt 180 ] 2>/dev/null && TL=180
  [ "$TL" -lt 1 ] && TL=1
  BR=${4:-4000000}
  case "$BR" in ''|*[!0-9]*) BR=4000000 ;; esac
  [ "$BR" -lt 500000 ] 2>/dev/null && BR=500000
  keep=$(ls -t "$SHOT_DIR"/rec-*.mp4 2>/dev/null | head -1)
  for old in $(ls -t "$SHOT_DIR"/rec-*.mp4 2>/dev/null); do
    [ "$old" = "$keep" ] && continue
    rm -f "$old"
  done
  P=$SHOT_DIR/rec-$(date +%s).mp4
  rm -f "$P"
  ( screenrecord --display-id "$D" --time-limit "$TL" --bit-rate "$BR" "$P" > "$SHOT_DIR/rec.log" 2>&1 & echo $! > "$SHOT_DIR/rec.pid" )
  echo "$P" > "$SHOT_DIR/rec.path"
  sleep 0.8
  RPID=$(cat "$SHOT_DIR/rec.pid" 2>/dev/null)
  if [ -n "$RPID" ] && kill -0 "$RPID" 2>/dev/null; then
    echo "OK=true"; echo "FILE=$P"; echo "PID=$RPID"
  else
    rm -f "$SHOT_DIR/rec.pid" "$SHOT_DIR/rec.path"
    echo "OK=false"; echo "ERROR=record_start_failed"
    tail -n 3 "$SHOT_DIR/rec.log" 2>/dev/null | sed 's/^/LN=/'
  fi
  ;;
# 把虚拟屏任务搬到主屏「后台」：不抢前台，尽量保留用户正在用的 App
park)
  T=$(kv task)
  [ -z "$T" ] && { echo "OK=false"; echo "ERROR=no_task"; exit 1; }
  MYPKG=$(kv pkg)
  TOP=$(fg_component)
  TOPPKG=${TOP%%/*}
  cmd activity display move-stack "$T" 0 >/dev/null 2>&1 || am display move-stack "$T" 0 >/dev/null 2>&1
  sleep 1.5
  # move-stack 没搬动（ROM 不支持 / 任务已被回收）：不能继续写 .restore + 清 task/pkg，
  # 否则界面显示已停放，stop 时还会按错误的 .restore 把手机切到不相干的 App。
  if ! task_on "$T" 0; then
    echo "OK=false"; echo "ERROR=move_failed"; echo "TASK=$T"
    exit 1
  fi
  RESTORE=""
  if [ -n "$TOPPKG" ] && [ "$TOPPKG" != "$MYPKG" ] \
     && [ "$TOPPKG" != "com.android.systemui" ] && [ "$TOPPKG" != "com.android.settings" ]; then
    RESTORE=$TOP
  else
    for p in $(main_task_pkgs); do
      case "$p" in
        "$MYPKG"|com.miui.home|com.android.systemui|com.android.settings|"") continue ;;
      esac
      C=$(cmd package resolve-activity --brief -c android.intent.category.LAUNCHER "$p" 2>/dev/null | tail -1)
      case "$C" in
        */*) RESTORE=$C; break ;;
      esac
    done
  fi
  if [ -n "$RESTORE" ]; then
    am start -n "$RESTORE" >/dev/null 2>&1
    echo "$RESTORE" > "$B/.restore"
    sleep 0.5
  else
    rm -f "$B/.restore"
  fi
  delkv task
  delkv pkg
  echo "OK=true"; echo "PARKED=$T"; echo "RESTORED=${RESTORE:-none}"
  ;;
# 搬到主屏并置前（用户要接手时）
takeover)
  T=$(kv task)
  [ -z "$T" ] && { echo "OK=false"; echo "ERROR=no_task"; exit 1; }
  cmd activity display move-stack "$T" 0 >/dev/null 2>&1 || am display move-stack "$T" 0 >/dev/null 2>&1
  sleep 1.5
  if ! task_on "$T" 0; then
    echo "OK=false"; echo "ERROR=move_failed"; echo "TASK=$T"
    exit 1
  fi
  delkv task
  delkv pkg
  rm -f "$B/.restore"
  echo "OK=true"; echo "TAKEOVER=$T"
  ;;
# 把掉到主屏（或别的屏）的任务搬回虚拟屏 —— 虚拟屏应用绝不停留在手机前台
#   reclaim [pkg]（pkg 缺省 = 当前投放的包）
reclaim)
  PKG=${2:-$(kv pkg)}
  [ -z "$PKG" ] && { echo "OK=false"; echo "ERROR=package_required"; exit 1; }
  D=$(kv display)
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  if [ -n "$(task_of "$D" "$PKG")" ]; then
    echo "OK=true"; echo "ALREADY=1"; echo "DISPLAY=$D"; echo "PKG=$PKG"; exit 0
  fi
  RV=$(reclaim_pkg "$PKG" "$D")
  if [ -z "$RV" ]; then
    echo "OK=false"; echo "ERROR=task_not_found"; echo "PKG=$PKG"; exit 1
  fi
  sleep 0.6
  if [ -n "$(task_of "$D" "$PKG")" ]; then
    echo "OK=true"; echo "MOVED=${RV%%|*}"; echo "FROM=${RV#*|}"; echo "DISPLAY=$D"; echo "PKG=$PKG"
  else
    echo "OK=false"; echo "ERROR=move_failed"; echo "PKG=$PKG"
    exit 1
  fi
  ;;
*)
  echo "ERROR=unknown_action"
  echo "USAGE=start|stop|status|snapshot|info|diag|log|launch <pkg> [activity]|where [pkg]|tasks|tap x y [pkg]|longpress x y [pkg]|dtap x y [pkg]|swipe x1 y1 x2 y2 [ms] [pkg]|key CODE [pkg]|text S [pkg]|textb64 B64|ime|shot [pkg] [force]|wait [sec] [pkg]|waitact [sec] [pkg] [activity]|waitstable [sec] [stableMs] [pkg]|ui <text> [pkg]|uilist [pkg] [max]|taptext <text> [pkg] [nth]|waittext <text> [sec] [nth] [pkg]|waitgone <text> [sec] [pkg]|screenon on|off|wake|anim on|off|park|parktask <taskId>|takeover|reclaim [pkg]|record start [sec] [bps]|record stop|record state"
  exit 1
  ;;
esac
