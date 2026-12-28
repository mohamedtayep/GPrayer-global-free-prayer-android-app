#!/usr/bin/env bash
# A full tour of the app on a real emulator: every tab, every screen reachable from the home
# screen, the library and one of its books, the text and image readers with the verse balloon and
# its four cards, the theme switch, and the language switch to English and a third language.
#
# Every tap is found by text or content-desc from a uiautomator dump; coordinates are used only
# for the verse itself, which lives on a canvas. A screenshot is taken only after the screen it
# should show is on display; a step that fails is logged and the walk carries on.
#
# Test-only: nothing here installs from a store, publishes, tags or uploads anywhere.
set -u

PKG=com.gprayer.app
OUT=ci-out
SHOTS=$OUT/shots
UI=/tmp/ui.xml
LOG=$OUT/walk.log
mkdir -p "$SHOTS"
: > "$OUT/logcat.txt"
: > "$LOG"

log() { echo "$*" | tee -a "$LOG"; }

# ---------------------------------------------------------------- ui helpers
dump() {
  local i
  for i in 1 2 3; do
    if adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; then
      adb pull /sdcard/ui.xml "$UI" >/dev/null 2>&1 && [ -s "$UI" ] && return 0
    fi
    sleep 1
  done
  return 1
}

center() {
  python3 - "$1" <<'PY'
import re, sys
needle = sys.argv[1]
try:
    xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    sys.exit(0)
exact = partial = None
for m in re.finditer(r'<node\b[^>]*>', xml):
    attrs = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    mm = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', attrs.get('bounds', ''))
    if not mm:
        continue
    x1, y1, x2, y2 = map(int, mm.groups())
    if x2 <= x1 or y2 <= y1:
        continue
    c = ((x1 + x2) // 2, (y1 + y2) // 2)
    vals = [attrs.get('text', ''), attrs.get('content-desc', '')]
    if exact is None and any(v == needle for v in vals):
        exact = c
        break
    if partial is None and any(needle in v for v in vals if v):
        partial = c
c = exact or partial
if c:
    print(c[0], c[1])
PY
}

has() {
  [ -s "$UI" ] || return 1
  python3 - "$1" "${2:-}" <<'PY'
import re, sys
needle, exact = sys.argv[1], (sys.argv[2] if len(sys.argv) > 2 else '') == 'exact'
try:
    xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    sys.exit(1)
for m in re.finditer(r'<node\b[^>]*>', xml):
    for v in re.findall(r'(?:text|content-desc)="([^"]*)"', m.group(0)):
        if (v == needle) if exact else (needle in v):
            sys.exit(0)
sys.exit(1)
PY
}

# a system permission dialog or an "isn't responding" dialog covers the app: answer it and go on
clear_dialogs() {
  local i
  for i in 1 2 3; do
    dump || return 0
    if has "isn't responding" || has "لم يستجب"; then
      if tap "Wait" 2 || tap "انتظار" 2; then
        log "dismissed an ANR dialog with Wait"
        sleep 2
        continue
      fi
    fi
    grep -q 'permissioncontroller' "$UI" 2>/dev/null || return 0
    if has "Allow" exact; then
      tap "Allow" 2 && log "granted a system permission dialog"
    elif has "OK" exact; then
      tap "OK" 2 && log "dismissed a system dialog with OK"
    else
      log "a permission dialog is up but neither Allow nor OK is on it"
      return 1
    fi
    sleep 1
  done
  return 0
}

tap() {
  local n="$1" tries="${2:-4}" i c
  for i in $(seq 1 "$tries"); do
    clear_dialogs || true
    dump
    c=$(center "$n")
    if [ -n "$c" ]; then
      adb shell input tap $c
      sleep 1.3
      log "tap '$n' @ $c"
      return 0
    fi
    sleep 1
  done
  log "MISS '$n' (element not on screen)"
  return 1
}

tap_xy() { adb shell input swipe "$1" "$2" "$1" "$2" 40; sleep 1.2; log "tap xy $1,$2"; }

waitfor() {
  local n="$1" secs="${2:-12}" mode="${3:-}" i
  for i in $(seq 1 "$secs"); do
    clear_dialogs || true
    dump
    if [ "$mode" = "exact" ]; then has "$n" exact && return 0; else has "$n" && return 0; fi
    sleep 1
  done
  return 1
}

shot() {
  adb exec-out screencap -p > "$SHOTS/$1.png" 2>/dev/null
  log "shot $1 ($(stat -c%s "$SHOTS/$1.png" 2>/dev/null || echo 0) bytes)"
}

back() { adb shell input keyevent KEYCODE_BACK; sleep 1.5; }

go_home() {
  local i
  for i in 1 2 3 4; do
    dump
    has "المواقيت" exact && return 0
    adb shell input keyevent KEYCODE_BACK
    sleep 1.5
  done
  return 1
}

# do_step <shot-name> <label> [marker that must be on the next screen]
do_step() {
  local name="$1" label="$2" marker="${3:-}"
  if tap "$label" 3; then
    sleep 1.5
    if [ -n "$marker" ]; then
      if waitfor "$marker" 8; then
        shot "$name"
      else
        log "FAIL: $name opened but '$marker' never appeared"
        shot "$name-unverified"
      fi
    else
      shot "$name"
    fi
    return 0
  fi
  log "SKIP: '$label' is not on this screen ($name)"
  return 1
}

drawer_open() { dump; has "طريقة العرض"; }

ensure_drawer_closed() {
  if drawer_open; then
    log "drawer is open, closing it"
    tap "إغلاق" 3 || true
    sleep 1
    if drawer_open; then
      log "FAIL: drawer still open after إغلاق"
      return 1
    fi
    log "drawer closed"
  fi
  return 0
}

LAST_X=0; LAST_Y=0
tap_verse() {
  local size w h cx frac y
  size=$(adb shell wm size 2>/dev/null | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p')
  w=${size%% *}; h=${size##* }
  [ -n "${w:-}" ] && [ -n "${h:-}" ] || { w=720; h=1600; }
  cx=$((w / 2))
  for frac in 50 58 42 66 34; do
    y=$((h * frac / 100))
    tap_xy "$cx" "$y"
    sleep 1.6
    dump
    if has "تفسير"; then
      LAST_X=$cx; LAST_Y=$y
      log "balloon opened after tapping $cx,$y"
      return 0
    fi
    log "no balloon at $cx,$y"
  done
  return 1
}

close_balloon() {
  local i
  for i in 1 2 3; do
    dump
    if ! has "تفسير"; then
      log "balloon closed"
      return 0
    fi
    tap_xy "$LAST_X" "$LAST_Y"
    sleep 1.5
  done
  log "FAIL: balloon still open after three taps on the same verse"
  return 1
}


# ================================================================= iqama sound, standing countdown, French settings
DEADLINE=$(( SECONDS + 1100 ))
over() { [ "$SECONDS" -ge "$DEADLINE" ]; }
adb() { command timeout 60 adb "$@"; }
dump() {
  over && { log "deadline reached"; return 1; }
  local i
  for i in 1 2 3; do
    if timeout 30 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; then
      timeout 25 adb pull /sdcard/ui.xml "$UI" >/dev/null 2>&1 && [ -s "$UI" ] && return 0
    fi
    sleep 1
  done
  log "FAIL: dump produced no file"; return 1
}
texts() {
  [ -s "$UI" ] || return 0
  python3 - <<'PY' >> "$LOG" 2>&1
import re
xml=open('/tmp/ui.xml',encoding='utf-8',errors='ignore').read()
seen=[]
for m in re.finditer(r'<node\b[^>]*>', xml):
    a=dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    for k in ('text','content-desc'):
        v=a.get(k,'').strip()
        if v and v not in seen: seen.append(v)
print('SCREEN:', ' | '.join(seen)[:900])
PY
}
switches() {
  python3 - <<'PY' >> "$LOG" 2>&1
import re
xml=open('/tmp/ui.xml',encoding='utf-8',errors='ignore').read()
rows=[]
for m in re.finditer(r'<node\b[^>]*>', xml):
    a=dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    t=(a.get('text','') or a.get('content-desc','')).strip()
    if a.get('checkable')=='true' or a.get('class','').endswith(('Switch','CheckBox','SwitchView')):
        rows.append(f"{t[:45]!r} checked={a.get('checked')} enabled={a.get('enabled')}")
print('SWITCHES:', ' ; '.join(rows)[:800])
PY
}
ui_tap() {
  local i xy
  for i in 1 2 3 4 5 6 7 8; do
    dump || return 1
    xy=$(python3 - "$1" <<'PY'
import re,sys
sub=sys.argv[1]
xml=open('/tmp/ui.xml',encoding='utf-8',errors='ignore').read()
for m in re.finditer(r'<node\b[^>]*>', xml):
    a=dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    t=((a.get('text') or '')+' '+(a.get('content-desc') or '')).strip()
    if sub in t:
        b=re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', m.group(0))
        if b:
            x1,y1,x2,y2=map(int,b.groups())
            print((x1+x2)//2,(y1+y2)//2); sys.exit(0)
print('')
PY
)
    if [ -n "$xy" ]; then
      log "ui_tap '$1' -> $xy"
      command adb shell input tap $xy >/dev/null 2>&1
      return 0
    fi
    log "not found: '$1' - scrolling"
    command adb shell input swipe 540 1900 540 1000 300 >/dev/null 2>&1
    sleep 1
  done
  log "FAIL: '$1' not found"
  return 1
}
notif() {
  { echo "---- NOTIFICATION $1 ----"
    command timeout 40 adb shell dumpsys notification --noredact 2>/dev/null > /tmp/notif.txt
    echo "== iqama channels =="
    grep -oE "NotificationChannel\{mId='iqama[^']*'[^}]*mSound=[^,]*" /tmp/notif.txt | head -5
    echo "== gprayer channels (id + sound) =="
    grep -oE "NotificationChannel\{mId='[^']*', mName=[^,]*, mDescription=[^,]*, mImportance=[0-9]+, mBypassDnd=[a-z]+, mLockscreenVisibility=-?[0-9]+, mSound=[^,]*" /tmp/notif.txt | sed -n '/prayer_countdown\|iqama/p' | head -6
    echo "== posted notifications (title/text) =="
    grep -E 'android\.title=|android\.text=|android\.subText=' /tmp/notif.txt | head -14
  } >> "$LOG" 2>&1
}
shade() {
  command adb shell cmd statusbar expand-notifications >/dev/null 2>&1
  sleep 3
  shot "$1"
  dump && texts
  command adb shell cmd statusbar collapse >/dev/null 2>&1
  sleep 1
}
setclock() {
  command timeout 20 adb root >/dev/null 2>&1
  sleep 3
  command timeout 30 adb wait-for-device >/dev/null 2>&1
  command adb shell settings put global auto_time 0 >/dev/null 2>&1
  command adb shell date "$1" >>"$LOG" 2>&1
  log "clock set to $1 -> $(command adb shell date 2>/dev/null | tr -d '\r')"
}
fresh_start() {
  command adb shell am force-stop $PKG >/dev/null 2>&1
  sleep 2
  command adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 8
  clear_dialogs || true
}
finish() {
  kill "${LOGPID:-0}" 2>/dev/null || true
  command adb shell settings put global auto_time 1 >/dev/null 2>&1
  { echo "== walkQ log =="; cat "$LOG"; echo; echo "== shots =="; ls -l "$SHOTS" 2>/dev/null; } > "$SHOTS/iconcheck.txt"
}
command timeout 240 adb wait-for-device || { log "FAIL: no device"; finish; exit 1; }
for i in $(seq 1 90); do
  [ "$(command timeout 20 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
log "boot=$(command timeout 20 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"
sleep 3
command adb shell settings put global zen_mode 0 >/dev/null 2>&1
command adb shell cmd notification set_dnd off >/dev/null 2>&1 || true
log "zen_mode=$(command adb shell settings get global zen_mode 2>/dev/null | tr -d '\r')"
command timeout 300 adb install -r -g app/build/outputs/apk/debug/app-debug.apk >>"$LOG" 2>&1 ||
  command timeout 300 adb install -r app/build/outputs/apk/debug/*.apk >>"$LOG" 2>&1
command adb shell pm clear $PKG >/dev/null 2>&1 || true
for p in android.permission.POST_NOTIFICATIONS android.permission.ACCESS_FINE_LOCATION \
         android.permission.ACCESS_COARSE_LOCATION android.permission.RECORD_AUDIO; do
  command adb shell pm grant $PKG $p >/dev/null 2>&1 || true
done
command adb logcat -c >/dev/null 2>&1 || true
command adb logcat >"$OUT/logcat.txt" &
LOGPID=$!
fresh_start
for i in $(seq 1 16); do
  dump || break
  has "المواقيت" exact && break
  if has "تم" exact; then tap "تم" 3 && sleep 2; dump && has "المواقيت" exact && break; fi
  tap "التالي" 3 || true; sleep 1
done
waitfor "المواقيت" 25 exact && log "launch: home reached" || log "FAIL: home not reached"
sleep 3
dump && texts && shot "01-home"
log "FATAL at launch: $(grep -c 'FATAL EXCEPTION' "$OUT/logcat.txt" 2>/dev/null || echo 0)"

# ---- 1 the switches: master notifications, the countdown, the iqama notification
if tap "الإعدادات" 3; then
  sleep 3
  ui_tap "الإشعارات" && sleep 3
  dump && texts
  ui_tap "كل الإشعارات" && sleep 3
  dump && switches
  ui_tap "العد التنازلي للصلاة القادمة" && sleep 2
  ui_tap "إشعار الإقامة" && sleep 2
  dump && switches && texts && shot "02-notification-switches"
else
  log "FAIL: settings not reachable"
fi
command adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1; sleep 2
command adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1; sleep 3
notif "switches-on"
shade "03-shade-switches-on"

# ---- 2 the iqama call: Maghrib 17:03 Cairo, iqama +10 = 17:13 -> device clock 15:11:30 UTC
setclock 122815112026.30
fresh_start
sleep 100
notif "iqama-window-1"
sleep 40
notif "iqama-window-2"
shade "04-iqama-and-countdown"
sleep 30
notif "iqama-window-3"
shade "05-iqama-later"

# ---- 3 the standing countdown after Dhuhr (12:30 Cairo = 10:30 UTC)
setclock 122810302026.00
fresh_start
sleep 15
notif "after-dhuhr"
shade "06-after-dhuhr"

# ---- 4 the whole settings screen in French
command adb shell settings put global auto_time 1 >/dev/null 2>&1
fresh_start
sleep 2
if tap "الإعدادات" 3; then
  sleep 3
  ui_tap "المظهر واللغة" && sleep 3
  ui_tap "اللغة" && sleep 3
  dump && texts
  ui_tap "Français" && sleep 6
  dump && texts && shot "07-settings-french"
  command adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1; sleep 3
  dump && texts && shot "08-settings-french-hub"
  ui_tap "Notifications" && sleep 3
  dump && texts && shot "09-notifications-french"
else
  log "FAIL: settings not reachable for the French step"
fi
log "clock: $(command adb shell date 2>/dev/null | tr -d '\r')"
log "FATAL in the whole run: $(grep -c 'FATAL EXCEPTION' "$OUT/logcat.txt" 2>/dev/null || echo 0)"
grep -n 'FATAL EXCEPTION' -A 8 "$OUT/logcat.txt" 2>/dev/null | head -30 >> "$LOG" || true
finish
echo "walkQ done"
