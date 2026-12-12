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
  if [ -n "$1" ] && [ "$1" = "$(kv pkg)" ]; then kv display; return 0; fi
  D=$(locate "$1")
  if [ -n "$D" ]; then echo "$D"; return 0; fi
  kv display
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
    C="$PKG/$3"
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
  # 参数只有可选包名：路径固定落在 /data/local/tmp/.vs（MediaStore 不扫描），
  # 调用方取走后立即删除，避免把截图写进相册。
  mkdir -p "$SHOT_DIR" 2>/dev/null
  P=$SHOT_DIR/vd-$$-$(date +%s).png
  D=$(cur_disp "$2")
  [ -z "$D" ] && { echo "OK=false"; echo "ERROR=no_display"; exit 1; }
  rm -f "$P"
  if shot_disp "$D" "$P"; then
    SZ=$(stat -c %s "$P" 2>/dev/null || echo 0)
    echo "OK=true"; echo "SHOT=$P"; echo "SIZE=$SZ"; echo "DISPLAY=$D"
  else
    echo "OK=false"; echo "ERROR=shot_failed"; echo "DISPLAY=$D"; exit 1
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
  echo "USAGE=start|stop|status|info|diag|log|launch <pkg> [activity]|where [pkg]|tap x y [pkg]|swipe x1 y1 x2 y2 [ms] [pkg]|key CODE [pkg]|text S [pkg]|shot [pkg]|park|takeover"
  exit 1
  ;;
esac
