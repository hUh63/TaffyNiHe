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

running() {
  [ -f "$S" ] || return 1
  P=$(kv pid)
  [ -n "$P" ] && kill -0 "$P" 2>/dev/null
}

setkv() {
  [ -f "$S" ] || : > "$S"
  grep -v "^$1=" "$S" > "$S.tmp" 2>/dev/null
  echo "$1=$2" >> "$S.tmp"
  mv -f "$S.tmp" "$S" 2>/dev/null
}

delkv() {
  [ -f "$S" ] || return 0
  grep -v "^$1=" "$S" > "$S.tmp" 2>/dev/null
  mv -f "$S.tmp" "$S" 2>/dev/null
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

locate() {
  [ -z "$1" ] && return 0
  dumpsys activity activities 2>/dev/null | awk -v p="$1" '
    /^Display #/ { d = substr($2, 2) }
    /topResumedActivity=/ && index($0, " " p "/") > 0 { print d; exit }'
}

cur_disp() {
  if [ -n "$1" ] && [ "$1" = "$(kv pkg)" ]; then
    X=$(kv display)
    [ -n "$X" ] && { echo "$X"; return 0; }
  fi
  D=$(locate "$1")
  if [ -n "$D" ]; then echo "$D"; return 0; fi
  kv display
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
  W=$(wm size 2>/dev/null | sed -n 's/Physical size: //p' | head -1)
  DN=$(wm density 2>/dev/null | sed -n 's/Physical density: //p' | head -1)
  if [ -n "$W" ]; then echo "$W@$DN"; fi
}

fg_component() {
  dumpsys activity activities 2>/dev/null | grep -m1 "topResumedActivity=" \
    | sed -n 's/.*ActivityRecord{[^ ]* [^ ]* \([^ ]*\) .*/\1/p'
}

main_task_pkgs() {
  dumpsys activity activities 2>/dev/null | sed -n '/^Display #0 /,$p' \
    | grep -o "A=[0-9]*:[^ ]*" | sed 's/^A=[0-9]*://' | awk '!seen[$0]++' | head -6
}

state_dump() {
  if running; then echo "STATE=RUNNING"; else echo "STATE=STOPPED"; fi
  D=$(kv display); [ -n "$D" ] && echo "DISPLAY=$D"
  P=$(kv pid); [ -n "$P" ] && echo "PID=$P"
  T=$(kv task); [ -n "$T" ] && echo "TASK=$T"
  P=$(kv pkg); [ -n "$P" ] && echo "PKG=$P"
  N=$(kv name); [ -n "$N" ] && echo "NAME=$N"
  Z=$(kv size); [ -n "$Z" ] && echo "SIZE=$Z"
  ST=$(kv start)
  if [ -n "$ST" ]; then
    NOW=$(date +%s)
    echo "UPTIME=$((NOW - ST))"
  fi
  SA=$(kv stayon)
  [ -n "$SA" ] && echo "STAYON=$SA"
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
  echo "STATE=STARTED"; echo "DISPLAY=$(kv display)"; echo "PID=$(kv pid)"
  [ -n "$Z" ] && echo "SIZE=$Z"
  ;;
stop)
  if ! running && ! [ -f "$S" ]; then echo "STATE=STOPPED"; exit 0; fi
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
  # 只有真的开过「保持亮屏」才恢复；否则会把用户原本的充电常亮等设置一并改掉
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
  # 恢复被「关闭动画」改动过的系统设置
  if [ -f "$B/.orig_anim" ]; then
    . "$B/.orig_anim"
    case "$WAS_WIN" in ''|null) ;; *) settings put global window_animation_scale "$WAS_WIN" >/dev/null 2>&1 ;; esac
    case "$WAS_TRA" in ''|null) ;; *) settings put global transition_animation_scale "$WAS_TRA" >/dev/null 2>&1 ;; esac
    case "$WAS_ANI" in ''|null) ;; *) settings put global animator_duration_scale "$WAS_ANI" >/dev/null 2>&1 ;; esac
    rm -f "$B/.orig_anim"
  fi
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
      OUT=$(am start --display "$D" -n "$C" 2>&1 | tail -1)
      sleep 1.5
      T=$(dumpsys activity activities 2>/dev/null | sed -n "/^Display #$D /,\$p" | grep -m1 "\* Task{" | grep -o "#[0-9]*" | head -1 | tr -d '#')
      setkv task "$T"
      setkv pkg "$PKG"
      setkv name "$PKG"
      setkv start "$(date +%s)"
      echo "STATE=LAUNCHED"; echo "DISPLAY=$D"; echo "TASK=$T"; echo "COMPONENT=$C"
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
  # shot [pkg] [force]
  #  - 路径固定落在 /data/local/tmp/.vs（MediaStore 不扫描），调用方取走后立即删除；
  #  - 默认按 md5 去重：画面与上一张完全相同就只回 UNCHANGED=1（自动刷新时 90% 的帧是静止的，
  #    省掉整帧 base64 回传）；force=1 时强制返回画面。
  mkdir -p "$SHOT_DIR" 2>/dev/null
  P=$SHOT_DIR/vd-$$-$(date +%s).png
  D=$(cur_disp "$2")
  FORCE=$3
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  rm -f "$P"
  if ! shot_disp "$D" "$P"; then
    echo "OK=false"; echo "ERROR=shot_failed"; echo "DISPLAY=$D"; exit 1
  fi
  SZ=$(stat -c %s "$P" 2>/dev/null || echo 0)
  NEW=$(md5sum "$P" 2>/dev/null | cut -d' ' -f1)
  OLD=$(cat "$SHOT_DIR/last-$D.md5" 2>/dev/null)
  if [ "$FORCE" != "1" ] && [ -n "$OLD" ] && [ "$OLD" = "$NEW" ]; then
    rm -f "$P"
    echo "OK=true"; echo "UNCHANGED=1"; echo "MD5=$NEW"; echo "SIZE=$SZ"; echo "DISPLAY=$D"
    exit 0
  fi
  [ -n "$NEW" ] && echo "$NEW" > "$SHOT_DIR/last-$D.md5"
  echo "OK=true"; echo "SHOT=$P"; echo "SIZE=$SZ"; echo "MD5=$NEW"; echo "DISPLAY=$D"
  ;;
# 等到画面发生变化（设备侧轮询，避免 App 反复往返）：
#   wait [timeoutSec] [pkg]
wait)
  T=${2:-20}
  [ "$T" -gt 30 ] 2>/dev/null && T=30
  [ "$T" -lt 2 ] 2>/dev/null && T=2
  D=$(cur_disp "$3")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  A=$SHOT_DIR/w-$D-a.png
  B=$SHOT_DIR/w-$D-b.png
  if ! shot_disp "$D" "$A"; then echo "OK=false"; echo "ERROR=shot_failed"; exit 1; fi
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
  [ "$T" -gt 30 ] 2>/dev/null && T=30
  [ "$T" -lt 2 ] 2>/dev/null && T=2
  WP=$3
  WA=$4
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
      TOP=$(dumpsys activity activities 2>/dev/null | awk -v want="$D" '
        /^Display #/ { d = substr($2, 2); next }
        d != want { next }
        /topResumedActivity=|ResumedActivity:\{/ {
          if (match($0, /[A-Za-z0-9_.]+\/[A-Za-z0-9_.$]+/)) { print substr($0, RSTART, RLENGTH); exit }
        }')
      case "$TOP" in
        *"$WA"*) echo "OK=true"; echo "FOUND=1"; echo "DISPLAY=$D"; echo "TOP=$TOP"; echo "WAITED=$EL"; exit 0 ;;
      esac
    fi
    sleep 0.4
    EL=$((EL + 400))
  done
  echo "OK=true"; echo "FOUND=0"; echo "WAITED=$EL"; exit 0
  ;;
# 等到画面「稳定」（连续相同帧累计 ≥ stableMs）：
#   waitstable [timeoutSec] [stableMs] [pkg]
# 「点进去 → 等它加载完」用它，比固定 sleep 更快也更稳（加载慢时不误判，加载快时不多等）。
waitstable)
  T=${2:-12}
  [ "$T" -gt 30 ] 2>/dev/null && T=30
  [ "$T" -lt 2 ] 2>/dev/null && T=2
  SM=${3:-700}
  [ "$SM" -gt 5000 ] 2>/dev/null && SM=5000
  mkdir -p "$SHOT_DIR" 2>/dev/null
  D=$(cur_disp "$4")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  A=$SHOT_DIR/s-$D-a.png
  B=$SHOT_DIR/s-$D-b.png
  if ! shot_disp "$D" "$A"; then echo "OK=false"; echo "ERROR=shot_failed"; exit 1; fi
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
  if ! uiautomator dump --compressed "$F" >/dev/null 2>&1; then
    rm -f "$F"; echo "OK=false"; echo "ERROR=dump_failed"; exit 1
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
    if uiautomator dump --compressed "$F" >/dev/null 2>&1 && [ -s "$F" ]; then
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
    echo "OK=false"; echo "ERROR=dump_failed"
    echo "HINT=uiautomator 需要系统可用的 Accessibility；部分 ROM 在虚拟屏上无法 dump"
    exit 1
  fi
  echo "OK=true"; echo "FOUND=$FOUND"; echo "WAITED=$WAITED"; echo "NTH=$NTH"
  [ "$FOUND" = "1" ] && echo "BOUNDS=$B"
  ;;
# 当前页面的节点清单（给人和 AI「看这一屏上有什么」）：
#   uilist [pkg] [max]
uilist)
  MAX=${3:-60}
  case "$MAX" in ''|*[!0-9]*) MAX=60 ;; esac
  [ "$MAX" -gt 200 ] && MAX=200
  D=$(cur_disp "$2")
  mkdir -p "$SHOT_DIR" 2>/dev/null
  F=$SHOT_DIR/list-$$-$(date +%s).xml
  if ! uiautomator dump --compressed "$F" >/dev/null 2>&1; then
    rm -f "$F"; echo "OK=false"; echo "ERROR=dump_failed"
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
ui)
  NK=$2
  [ -z "$NK" ] && { echo "OK=false"; echo "ERROR=needle_required"; exit 1; }
  mkdir -p "$SHOT_DIR" 2>/dev/null
  F=$SHOT_DIR/ui-$$-$(date +%s).xml
  if ! uiautomator dump --compressed "$F" >/dev/null 2>&1; then
    rm -f "$F"
    echo "OK=false"; echo "ERROR=dump_failed"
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
  echo "OK=true"; echo "MOVED=$T"
  ;;
# 录屏（虚拟屏），默认 60s / 4Mbps；stop 时返回文件路径
record)
  SUB=$2
  mkdir -p "$SHOT_DIR" 2>/dev/null
  if [ "$SUB" = "stop" ]; then
    PIDF=$SHOT_DIR/rec.pid
    if [ -f "$PIDF" ]; then
      PID=$(cat "$PIDF" 2>/dev/null)
      [ -n "$PID" ] && kill -INT "$PID" 2>/dev/null
      sleep 1
      rm -f "$PIDF"
    fi
    F=$(ls -t "$SHOT_DIR"/rec-*.mp4 2>/dev/null | head -1)
    if [ -n "$F" ]; then
      echo "OK=true"; echo "FILE=$F"
      echo "SIZE=$(stat -c %s "$F" 2>/dev/null || echo 0)"
    else
      echo "OK=false"; echo "ERROR=no_recording"
    fi
    exit 0
  fi
  D=$(kv display)
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  if ! command -v screenrecord >/dev/null 2>&1; then
    echo "OK=false"; echo "ERROR=screenrecord_missing"; exit 1
  fi
  TL=${3:-60}
  [ "$TL" -gt 180 ] 2>/dev/null && TL=180
  BR=${4:-4000000}
  keep=$(ls -t "$SHOT_DIR"/rec-*.mp4 2>/dev/null | head -1)
  for old in $(ls -t "$SHOT_DIR"/rec-*.mp4 2>/dev/null); do
    [ "$old" = "$keep" ] && continue
    rm -f "$old"
  done
  P=$SHOT_DIR/rec-$(date +%s).mp4
  rm -f "$P"
  ( screenrecord --display-id "$D" --time-limit "$TL" --bit-rate "$BR" "$P" > "$SHOT_DIR/rec.log" 2>&1 & echo $! > "$SHOT_DIR/rec.pid" )
  sleep 0.8
  RPID=$(cat "$SHOT_DIR/rec.pid" 2>/dev/null)
  if [ -n "$RPID" ] && kill -0 "$RPID" 2>/dev/null; then
    echo "OK=true"; echo "FILE=$P"; echo "PID=$RPID"
  else
    rm -f "$SHOT_DIR/rec.pid"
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
  delkv task
  delkv pkg
  rm -f "$B/.restore"
  echo "OK=true"; echo "TAKEOVER=$T"
  ;;
*)
  echo "ERROR=unknown_action"
  echo "USAGE=start|stop|status|snapshot|info|diag|log|launch <pkg> [activity]|where [pkg]|tasks|tap x y [pkg]|longpress x y [pkg]|dtap x y [pkg]|swipe x1 y1 x2 y2 [ms] [pkg]|key CODE [pkg]|text S [pkg]|textb64 B64|ime|shot [pkg] [force]|wait [sec] [pkg]|waitact [sec] [pkg] [activity]|waitstable [sec] [stableMs] [pkg]|ui <text>|uilist [pkg] [max]|taptext <text> [pkg] [nth]|waittext <text> [sec] [nth] [pkg]|screenon on|off|wake|anim on|off|park|parktask <taskId>|takeover|record start [sec] [bps]|record stop"
  exit 1
  ;;
esac
