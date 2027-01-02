#!/usr/bin/env bash
# أربع لقطات بس لمحمد: الإعدادات · صفحة الإشعارات · التنزيلات · البالونة.
# اختبار فقط: مفيش نشر ولا رفع لمتجر. التنقّل باللمس زي المستخدم، لأن الشاشات
# دي مش مُصدَّرة (exported=false) فـ`am start` من الأدف مابيفتحهاش.
set -u
PKG=com.gprayer.app
OUT=ci-out; SHOTS=$OUT/shots; UI=/tmp/ui.xml
mkdir -p "$SHOTS"
LOG=$OUT/shots4.log
: > "$LOG"
exec 2>>"$OUT/stderr4.txt"
log() { echo "$*" | tee -a "$LOG"; }
shot() { adb exec-out screencap -p > "$SHOTS/$1.png" 2>/dev/null; log "shot $1"; }

publish() {
  [ -n "${GITHUB_ACTIONS:-}" ] || return 0
  git config user.name "ci" 2>/dev/null || true
  git config user.email "ci@users.noreply.github.com" 2>/dev/null || true
  rm -rf ci-shots; mkdir -p ci-shots
  cp "$SHOTS"/*.png ci-shots/ 2>/dev/null || true
  cp "$LOG" ci-shots4.log 2>/dev/null || true
  cp "$OUT/stderr4.txt" ci-stderr4.txt 2>/dev/null || true
  git add -f ci-shots ci-shots4.log ci-stderr4.txt 2>/dev/null || true
  git commit -q -m "ci: four shots" >/dev/null 2>&1 || true
  git push origin "HEAD:${GITHUB_REF_NAME}" >/dev/null 2>&1 || git push -f origin "HEAD:${GITHUB_REF_NAME}" >/dev/null 2>&1 || true
}
trap publish EXIT TERM INT

dump() {
  if [ -s "$UI" ] && [ $(( $(date +%s) - $(stat -c %Y "$UI" 2>/dev/null || echo 0) )) -lt 3 ]; then return 0; fi
  timeout 30 adb shell uiautomator dump --compressed /data/local/tmp/ui.xml >/dev/null 2>&1
  timeout 20 adb exec-out cat /data/local/tmp/ui.xml > "$UI" 2>/dev/null && [ -s "$UI" ] && return 0
  sleep 1
  timeout 30 adb shell uiautomator dump --compressed /data/local/tmp/ui.xml >/dev/null 2>&1
  timeout 20 adb exec-out cat /data/local/tmp/ui.xml > "$UI" 2>/dev/null && [ -s "$UI" ] && return 0
  return 1
}
center() {
  python3 - "$1" <<'PY'
import re, sys
needle = sys.argv[1]
try: xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
except OSError: sys.exit(0)
exact = partial = None
for m in re.finditer(r'<node\b[^>]*>', xml):
    attrs = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    mm = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', attrs.get('bounds', ''))
    if not mm: continue
    x1, y1, x2, y2 = map(int, mm.groups())
    if x2 <= x1 or y2 <= y1: continue
    c = ((x1 + x2)//2, (y1 + y2)//2)
    vals = [attrs.get('text',''), attrs.get('content-desc','')]
    if exact is None and any(v == needle for v in vals): exact = c; break
    if partial is None and any(needle in v for v in vals if v): partial = c
c = exact or partial
if c: print(c[0], c[1])
PY
}
has() {
  [ -s "$UI" ] || return 1
  python3 - "$1" "${2:-}" <<'PY'
import re, sys
needle, exact = sys.argv[1], (sys.argv[2] if len(sys.argv)>2 else '') == 'exact'
try: xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
except OSError: sys.exit(1)
for m in re.finditer(r'<node\b[^>]*>', xml):
    for v in re.findall(r'(?:text|content-desc)="([^"]*)"', m.group(0)):
        if (v == needle) if exact else (needle in v): sys.exit(0)
sys.exit(1)
PY
}
tap() {
  local n="$1" tries="${2:-3}" i c
  for i in $(seq 1 "$tries"); do
    dump
    if has "isn't responding" || has "لم يستجب"; then adb shell input tap 540 1200 >/dev/null 2>&1; sleep 2; continue; fi
    c=$(center "$n")
    if [ -n "$c" ]; then adb shell input tap $c; rm -f "$UI"; sleep 1; log "tap '$n' @ $c"; return 0; fi
    sleep 0.5
  done
  log "MISS '$n'"; return 1
}
waitfor() {
  local n="$1" secs="${2:-12}" mode="${3:-}" i
  for i in $(seq 1 "$secs"); do
    dump; if [ "$mode" = exact ]; then has "$n" exact && return 0; else has "$n" && return 0; fi
    sleep 1
  done
  return 1
}
tap_xy() { adb shell input swipe "$1" "$2" "$1" "$2" 40; rm -f "$UI"; sleep 1; }
screen_size() {
  local s; s=$(adb shell wm size 2>/dev/null | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p')
  W=${s%% *}; H=${s##* }; [ -n "${W:-}" ] && [ -n "${H:-}" ] || { W=1080; H=2400; }
}
screen_size; cx=$((W/2))
scroll_down() { adb shell input swipe $cx $((H*78/100)) $cx $((H*30/100)) 300; rm -f "$UI"; sleep 1; }
tap_nav() { local label="$1" pct="$2"; tap "$label" 3 && return 0; tap_xy $((W*pct/100)) $((H*93/100)); }

adb wait-for-device
adb install -r app/build/outputs/apk/debug/app-debug.apk >>"$LOG" 2>&1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
adb shell am broadcast -f 0x00000020 -a com.gprayer.app.action.SKIP_ONBOARDING -p $PKG >>"$LOG" 2>&1 || true
adb shell am start -n $PKG/.ui.MainActivity >>"$LOG" 2>&1
sleep 8
log "resumed: $(adb shell dumpsys activity activities | grep -m1 mResumedActivity)"

# ---------------------------------------------------------------- ١) الإعدادات
if tap_nav "الإعدادات" 12 && { waitfor "المظهر" 15 || waitfor "طريقة الحساب" 10; }; then
  sleep 2; shot "1-settings"
  scroll_down; shot "1b-settings-lower"
else
  log "FAIL: settings"
fi

# ------------------------------------------------------- ٢) صفحة الإشعارات
adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1; rm -f "$UI"; sleep 1
tap_nav "الإعدادات" 12 >/dev/null 2>&1
if tap "الإشعارات" 5; then
  sleep 3
  if waitfor "إشعارات الأذان" 12 || waitfor "الإقامة" 8; then log "notifications page open"; else log "WARN: notifications header not found"; fi
  shot "2-notifications-top"
  scroll_down; shot "2b-notifications-lower"
else
  log "FAIL: notifications row"
fi

# ---------------------------------------------------------- ٣) التنزيلات
adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1; rm -f "$UI"; sleep 1
tap_nav "الإعدادات" 12 >/dev/null 2>&1
if tap "البيانات" 4; then log "data section opened"; fi
if tap "التنزيلات" 5; then
  sleep 3; shot "3-downloads-top"
  scroll_down; shot "3b-downloads-lower"
else
  log "FAIL: downloads row"
fi

# ------------------------------------------------------------ ٤) البالونة
adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1; rm -f "$UI"; sleep 1
if tap_nav "القرآن" 38 && { waitfor "المكتوب" 15 exact || waitfor "المصور" 10 exact; }; then
  log "quran chooser open"
  if tap "المكتوب" 5; then
    sleep 5; shot "4-reader"
    # لمسة على كلمة في نص الصفحة تفتح البالونة
    tap_xy $((W*30/100)) $((H*30/100)); sleep 3
    shot "4b-balloon"
    tap_xy $((W*45/100)) $((H*55/100)); sleep 3
    shot "4c-balloon-2"
  else log "FAIL: المكتوب"; fi
else
  log "FAIL: quran tab"
fi

log "done"
