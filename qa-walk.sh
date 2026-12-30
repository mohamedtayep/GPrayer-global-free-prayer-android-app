#!/usr/bin/env bash
# GPrayer QA walk: launches the app on a real emulator and photographs every main screen.
#
# Every tap is found by text or content-desc from a uiautomator dump; a coordinate is used only
# on the mushaf canvas, which carries no per-verse nodes. Every screen's visible texts are written
# to the log, so a screen that does not open still tells us what the app showed instead.
# A step that misses is logged and the walk carries on. Test-only: nothing is published anywhere.
set -u

PKG=com.gprayer.app
OUT="${QA_OUT:-qa-out}"
SHOTS=$OUT/shots
UI=/tmp/ui.xml
LOG=$OUT/walk.log
mkdir -p "$SHOTS"
: > "$OUT/logcat.txt"
: > "$LOG"

log() { echo "$*" | tee -a "$LOG"; }

DEADLINE=$(( SECONDS + 2400 ))
over() { [ "$SECONDS" -ge "$DEADLINE" ]; }
adb() { command timeout 90 adb "$@"; }

# ---------------------------------------------------------------- ui helpers
dump() {
  over && { log "deadline reached"; return 1; }
  local i
  for i in 1 2 3; do
    if adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; then
      adb pull /sdcard/ui.xml "$UI" >/dev/null 2>&1 && [ -s "$UI" ] && return 0
    fi
    sleep 1
  done
  log "dump produced no file"
  return 1
}

# centre of the first matching node: an exact text/desc match wins over a substring match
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

has() {  # has <needle> [exact]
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

# every visible text and content-desc on the current screen, in order, into the log
texts() {
  [ -s "$UI" ] || return 0
  python3 - <<'PY' >> "$LOG" 2>&1
import re
try:
    xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    raise SystemExit
seen = []
for m in re.finditer(r'<node\b[^>]*>', xml):
    a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    for k in ('text', 'content-desc'):
        v = a.get(k, '').strip()
        if v and v not in seen:
            seen.append(v)
print('SCREEN:', ' | '.join(seen)[:1400])
PY
}

clear_dialogs() {
  # a raw coordinate tap here, never tap(): tap() calls clear_dialogs, and the two calling each
  # other shot the same permission dialog hundreds of times until the walk's deadline ran out.
  [ "${CLEARING:-0}" = 1 ] && return 0
  CLEARING=1
  local i c
  for i in 1 2 3; do
    dump || { CLEARING=0; return 0; }
    if has "isn't responding" || has "لم يستجب"; then
      # a stuck Pixel Launcher never clears on "Wait" and its dialog swallows every tap the
      # walk makes; closing that app ends the dialog for good. The app under test keeps "Wait".
      if grep -q "$PKG" "$UI" 2>/dev/null; then
        c=$(center "Wait"); [ -z "$c" ] && c=$(center "انتظار")
      else
        c=$(center "Close app"); [ -z "$c" ] && c=$(center "إغلاق التطبيق")
      fi
      [ -n "$c" ] && { adb shell input tap $c >/dev/null 2>&1; log "cleared an ANR dialog at $c"; }
      sleep 3
      continue
    fi
    grep -q 'permissioncontroller' "$UI" 2>/dev/null || { CLEARING=0; return 0; }
    if has "Allow" exact; then
      shot "00-permission-dialog" || true
      c=$(center "Allow")
      [ -n "$c" ] && { adb shell input tap $c >/dev/null 2>&1; log "granted a system permission dialog"; }
    elif has "While using the app" exact; then
      shot "00-permission-dialog" || true
      c=$(center "While using the app")
      [ -n "$c" ] && { adb shell input tap $c >/dev/null 2>&1; log "granted location while using the app"; }
    elif has "OK" exact; then
      shot "00-permission-dialog" || true
      c=$(center "OK")
      [ -n "$c" ] && { adb shell input tap $c >/dev/null 2>&1; log "dismissed a system dialog with OK"; }
    else
      log "a system dialog is up but has no Allow/OK on it"
      CLEARING=0
      return 1
    fi
    sleep 1
  done
  CLEARING=0
  return 0
}

tap() {  # tap <needle> [tries]
  local n="$1" tries="${2:-4}" i c
  for i in $(seq 1 "$tries"); do
    clear_dialogs || true
    dump
    c=$(center "$n")
    if [ -n "$c" ]; then
      adb shell input tap $c >/dev/null 2>&1
      sleep 1.4
      log "tap '$n' @ $c"
      return 0
    fi
    sleep 1
  done
  log "MISS '$n' (not on screen)"
  return 1
}

tap_xy() { adb shell input swipe "$1" "$2" "$1" "$2" 40 >/dev/null 2>&1; sleep 1.2; log "tap xy $1,$2"; }

# tap the node carrying this resource id: the header's mode toggle is an icon with no label to match
tap_id() {  # tap_id <resource-id suffix>
  dump || return 1
  local c
  c=$(python3 - "$1" <<'IDPY'
import re, sys
want = sys.argv[1]
try:
    xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    sys.exit(0)
for m in re.finditer(r'<node\b[^>]*>', xml):
    a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    if a.get('resource-id', '').endswith(want):
        b = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', a.get('bounds', '') or '')
        if b:
            x1, y1, x2, y2 = map(int, b.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            break
IDPY
)
  [ -n "$c" ] || { log "MISS id '$1'"; return 1; }
  adb shell input tap $c >/dev/null 2>&1; sleep 1.8; log "tap_id '$1' @ $c"
}

waitfor() {  # waitfor <needle> [seconds] [exact]
  local n="$1" secs="${2:-12}" mode="${3:-}" i
  for i in $(seq 1 "$secs"); do
    over && return 1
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

back() { adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1; sleep 1.8; }

# tap a label, scrolling the page down once or twice if it is not on screen yet
ui_tap() {
  local n="$1" i c
  # eight swipes, not four: the library keeps its tools rows (القبلة, جدول الشهر) below several
  # screens of cards, and four swipes stopped short of them on every walk.
  for i in 1 2 3 4 5 6 7 8; do
    dump
    c=$(center "$n")
    if [ -n "$c" ]; then adb shell input tap $c >/dev/null 2>&1; sleep 1.4; log "ui_tap '$n' @ $c"; return 0; fi
    log "'$n' not on screen - scrolling"
    adb shell input swipe 540 1900 540 1100 300 >/dev/null 2>&1
    sleep 1
  done
  log "MISS '$n' (after scrolling)"
  return 1
}

setclock() {  # setclock <MMDDhhmmYYYY.ss>
  command timeout 20 adb root >/dev/null 2>&1
  sleep 3
  command timeout 30 adb wait-for-device >/dev/null 2>&1
  adb shell settings put global auto_time 0 >/dev/null 2>&1
  adb shell date "$1" >>"$LOG" 2>&1
  log "clock set to $1 -> $(adb shell date 2>/dev/null | tr -d '\r')"
}

DENSITY=$(adb shell wm density 2>/dev/null | tr -d '\r' | sed -n 's/.*: \([0-9]*\).*/\1/p'); DENSITY=${DENSITY:-420}

# every clickable node smaller than 48dp, by name, into qa-out/touch-targets.txt
touch_targets() {
  python3 - "$DENSITY" "$1" <<'PY' >> "$OUT/touch-targets.txt" 2>&1
import re, sys
d = float(sys.argv[1] or 420); scale = d / 160.0; label = sys.argv[2]
try:
    xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    raise SystemExit
print(f'---- {label} (density {d:g} dpi, 1dp = {scale:.3f}px)')
for m in re.finditer(r'<node\b[^>]*>', xml):
    a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    if a.get('clickable') != 'true':
        continue
    b = re.search(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', a.get('bounds', ''))
    if not b:
        continue
    x1, y1, x2, y2 = map(int, b.groups())
    w = (x2 - x1) / scale; h = (y2 - y1) / scale
    if w <= 0 or h <= 0:
        continue
    if w < 48 or h < 48:
        name = (a.get('text') or a.get('content-desc') or a.get('class', '')).strip()[:40]
        print(f'  {w:5.1f}x{h:5.1f}dp  {name}')
PY
  log "touch targets under 48dp logged for $1"
}

# frame timing for the last ~120 frames, straight from the platform
gfx() {
  adb shell dumpsys gfxinfo $PKG > "$OUT/gfxinfo-$1.txt" 2>/dev/null
  { echo "-- gfx: $1"; grep -E 'Total frames|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile|Number Missed Vsync|Number Slow UI thread|Number Slow issue draw commands' "$OUT/gfxinfo-$1.txt" | head -12; } >> "$LOG"
  log "gfxinfo captured for $1"
}

# back must land somewhere sensible and must never close the app
back_check() {
  adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1
  sleep 2
  local pid; pid=$(adb shell pidof $PKG 2>/dev/null | tr -d '\r')
  dump && texts
  if [ -n "$pid" ]; then log "back from $1: app still running (pid $pid)"; else log "FAIL: back from $1 closed the app"; fi
}

shot_and_log() { dump && texts; shot "$1"; audit "$1"; }

# ---------------------------------------------------------------- per-screen audit
# A screenshot shows what a screen looks like; it does not say that the screen was empty, that the
# app had crashed behind it, that a label was cut with an ellipsis, or that a row runs past the
# edge. Every shot is audited for those four, and the verdict goes to qa-out/walk-report.txt.
AUDIT=$OUT/walk-report.txt
: > "$AUDIT"
FATALS_SEEN=0
SCREEN_W=1080
SCREEN_H=2400

audit() {  # audit <shot-name>
  local name="$1" fatals crash=no
  fatals=$(grep -c 'FATAL EXCEPTION' "$OUT/logcat.txt" 2>/dev/null || true)
  fatals=${fatals:-0}
  case "$fatals" in ''|*[!0-9]*) fatals=0;; esac
  if [ "$fatals" -gt "$FATALS_SEEN" ]; then crash=yes; FATALS_SEEN=$fatals; fi
  python3 - "$name" "$SCREEN_W" "$SCREEN_H" "$crash" "$AUDIT" <<'PY'
import re, sys
name, w, h, crash, out = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), sys.argv[4], sys.argv[5]
try:
    xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    xml = ''
texts, cut, ell, stopped = [], [], [], False
for m in re.finditer(r'<node\b[^>]*>', xml):
    a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    t = (a.get('text') or '').strip() or (a.get('content-desc') or '').strip()
    if t:
        texts.append(t)
        low = t.lower()
        if 'stopped' in low or 'توقف' in t or 'لم يستجب' in t:
            stopped = True
        if t.endswith('\u2026'):
            ell.append(t[:60])
    b = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', a.get('bounds', '') or '')
    if b and t:
        x1, y1, x2, y2 = map(int, b.groups())
        if x2 > w + 2 or y2 > h + 2 or x1 < -2 or y1 < -2:
            cut.append('%s [%d,%d][%d,%d]' % (t[:36], x1, y1, x2, y2))
flags = []
if not texts:
    flags.append('EMPTY-SCREEN')
if crash == 'yes' or stopped:
    flags.append('CRASH')
if cut:
    flags.append('CUT-OFF x%d' % len(cut))
if ell:
    flags.append('ELLIPSIS x%d' % len(ell))
line = '%s: %s (%d visible labels)' % (name, ', '.join(flags) if flags else 'ok', len(texts))
with open(out, 'a', encoding='utf-8') as f:
    f.write(line + '\n')
    for c in cut[:8]:
        f.write('    cut off: ' + c + '\n')
    for e in ell[:8]:
        f.write('    ellipsis: ' + e + '\n')
print('AUDIT ' + line)
PY
}

# a bottom tab by name, with its slot as the fallback
tap_nav() {
  local label="$1" pct="$2" size w h
  tap "$label" 3 && return 0
  size=$(adb shell wm size 2>/dev/null | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p')
  w=${size%% *}; h=${size##* }
  [ -n "${w:-}" ] && [ -n "${h:-}" ] || { w=1080; h=2400; }
  log "nav '$label' not on screen by name, tapping its slot at $pct% width"
  tap_xy $((w * pct / 100)) $((h * 94 / 100))
}

# the verse lives on a canvas: tap the middle band and confirm the panel opened
LAST_X=0; LAST_Y=0
tap_verse() {
  local size w h cx frac y
  size=$(adb shell wm size 2>/dev/null | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p')
  w=${size%% *}; h=${size##* }
  [ -n "${w:-}" ] && [ -n "${h:-}" ] || { w=1080; h=2400; }
  cx=$((w / 2))
  for frac in 50 58 42 66 34; do
    y=$((h * frac / 100))
    tap_xy "$cx" "$y"
    sleep 1.6
    dump
    if has "تفسير" || has "السماع" || has "سبب النزول"; then
      LAST_X=$cx; LAST_Y=$y
      log "verse panel opened after tapping $cx,$y"
      return 0
    fi
    log "no verse panel at $cx,$y"
  done
  return 1
}

# ================================================================ install and launch
adb wait-for-device
for i in $(seq 1 120); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
sleep 3
log "boot=$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"
log "model=$(adb shell getprop ro.product.model 2>/dev/null | tr -d '\r') sdk=$(adb shell getprop ro.build.version.sdk 2>/dev/null | tr -d '\r')"
size=$(adb shell wm size 2>/dev/null | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p' | tail -1)
SCREEN_W=${size%% *}; SCREEN_H=${size##* }
case "${SCREEN_W:-}" in ''|*[!0-9]*) SCREEN_W=1080;; esac
case "${SCREEN_H:-}" in ''|*[!0-9]*) SCREEN_H=2400;; esac
log "screen=${SCREEN_W}x${SCREEN_H}"

# the APK under test: the one the workflow names, else the one just built anywhere on the runner
APK="${QA_APK:-}"
if [ -z "$APK" ] || [ ! -f "$APK" ]; then
  APK=$(ls -1 /tmp/src/*/app/build/outputs/apk/debug/app-debug.apk 2>/dev/null | head -1)
fi
if [ -z "${APK:-}" ] || [ ! -f "$APK" ]; then
  APK=$(ls -1 app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/debug/*.apk 2>/dev/null | head -1)
fi
log "apk under test: ${APK:-none found}"
adb install -r "$APK" >>"$LOG" 2>&1 || adb install -r app/build/outputs/apk/debug/*.apk >>"$LOG" 2>&1
adb shell pm clear $PKG >/dev/null 2>&1 || true
adb logcat -c >/dev/null 2>&1 || true
adb logcat >"$OUT/logcat.txt" 2>/dev/null &
LOGPID=$!
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 8
clear_dialogs || true
# the emulator is still busy right after boot: give the first frame time to settle and clear
# any startup dialog before the walk starts, or every later tap lands on that dialog instead.
for i in $(seq 1 10); do
  dump || { sleep 5; continue; }
  if has "isn't responding" || has "لم يستجب"; then
    if grep -q "$PKG" "$UI" 2>/dev/null; then
      c=$(center "Wait"); [ -z "$c" ] && c=$(center "انتظار")
    else
      c=$(center "Close app"); [ -z "$c" ] && c=$(center "إغلاق التطبيق")
    fi
    [ -n "$c" ] && { adb shell input tap $c >/dev/null 2>&1; log "startup: cleared an ANR dialog at $c"; }
    sleep 4
    continue
  fi
  break
done
sleep 2
shot "01-first-launch"
dump && texts
if ! has "اللغة" && ! has "التالي" && ! has "الصلاة"; then
  log "the app is not on an Arabic screen at launch - restarting it"
  adb shell am force-stop $PKG >/dev/null 2>&1
  sleep 2
  adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 6
  dump && texts
fi

# ---------------------------------------------------------------- onboarding
onb=0
ONB_TAPS=0
for i in $(seq 1 16); do
  dump || break
  if has "تم" exact; then
    shot "01b-onboarding-last"
    texts
    tap "تم" 3 && ONB_TAPS=$((ONB_TAPS + 1)) && onb=1
    break
  fi
  if has "الصلاة" exact || has "المواقيت" exact; then
    log "onboarding already behind us"
    onb=1
    break
  fi
  shot "01-onboarding-$i"
  texts
  tap "التالي" 3 && ONB_TAPS=$((ONB_TAPS + 1)) || { log "no التالي on onboarding step $i"; break; }
  sleep 1
done
[ "$onb" = 1 ] && log "onboarding finished" || log "FAIL: onboarding did not finish"

# ---------------------------------------------------------------- home / prayer times
if waitfor "الصلاة" 25 exact || waitfor "المواقيت" 10 exact; then log "home reached"; else log "FAIL: home not reached"; fi
sleep 3
shot_and_log "02-prayer-times"

# ---------------------------------------------------------------- qibla
if tap "القبلة" 2 || tap "اتجاه القبلة" 2 || tap "بوصلة" 2; then
  sleep 3
  shot_and_log "03-qibla"
  back
else
  log "qibla entry not on the home screen"
fi

# ---------------------------------------------------------------- quran tab
if tap_nav "القرآن" 12; then
  sleep 2
  shot_and_log "04-quran"
else
  log "FAIL: quran tab not reachable"
fi

# ---------------------------------------------------------------- image reader (mushaf pages)
if tap "صفحات المصحف" 3 || tap "المصور" 3; then
  sleep 4
  shot_and_log "05-mushaf-image"
  # a one-time page download may sit in front of the page: log it and accept it
  if dump && has "تنزيل"; then
    log "a download prompt is up in the image reader"
    shot "05b-mushaf-download-prompt"
    texts
    tap "تنزيل" 2 || tap "تحميل" 2 || true
    sleep 12
    shot_and_log "05c-mushaf-after-download"
  fi
  # next page: a right-to-left flip, then the other way, keeping both shots
  adb shell input swipe 900 1200 180 1200 300 >/dev/null 2>&1; sleep 3
  shot_and_log "06-mushaf-page-next"
  adb shell input swipe 180 1200 900 1200 300 >/dev/null 2>&1; sleep 3
  shot_and_log "06b-mushaf-page-back"
else
  log "FAIL: the pages card is not on the quran screen"
fi

# ---------------------------------------------------------------- text reader
if tap "المكتوب" 3 || tap "المصحف المكتوب" 3 || tap_id "btnReaderMode"; then
  sleep 4
  shot_and_log "07-text-reader"
  # page 2 of the written reader (Al-Baqarah): one page turn, and if that lands elsewhere the
  # other direction is tried too. Both are photographed and their texts logged, so the right one
  # is identifiable by its surah name rather than by hope.
  adb shell input swipe 900 1200 180 1200 300 >/dev/null 2>&1; sleep 3
  dump && texts
  if has "البقرة"; then
    shot_and_log "07b-text-reader-page2-baqarah"
  else
    log "page turn right-to-left did not land on Al-Baqarah"
    shot_and_log "07b-text-reader-turn-a"
    adb shell input swipe 180 1200 900 1200 300 >/dev/null 2>&1; sleep 2
    adb shell input swipe 180 1200 900 1200 300 >/dev/null 2>&1; sleep 3
    dump && texts
    if has "البقرة"; then
      shot_and_log "07b-text-reader-page2-baqarah"
    else
      log "FAIL: Al-Baqarah was not reached in the written reader"
      shot_and_log "07b-text-reader-turn-b"
    fi
  fi
else
  log "FAIL: the text mode is not reachable from here"
fi

# ---------------------------------------------------------------- reading drawer (scroll settings)
if tap "مقبض اللوحة" 2; then
  sleep 2
  shot_and_log "08-reading-drawer"
  ui_tap "التمرير" && { sleep 2; shot_and_log "09-scroll-options"; }
  if dump && has "إغلاق" exact; then tap "إغلاق" 2; else back; fi
else
  log "drawer handle not found - swiping up from the bottom instead"
  adb shell input swipe 540 2300 540 1500 300 >/dev/null 2>&1; sleep 2
  shot_and_log "08-reading-drawer"
fi

# ---------------------------------------------------------------- the verse panel (the 12 functions)
if tap_verse; then
  shot "10-verse-panel"
  texts
  # the panel's own sections, so the log names them even when a tap misses
  for lbl in تفسير ترجمة "معاني الكلمات" "سبب النزول" تجويد السماع العلامات إعراب بلاغة نسخ مشاركة "إعدادات القراءة" الحفظ الختمة; do
    dump && has "$lbl" && log "panel has: $lbl"
  done
  if ui_tap "السماع"; then
    sleep 3
    shot_and_log "11-listen"
    if ui_tap "اختيار القارئ" || ui_tap "القارئ"; then
      sleep 3
      shot_and_log "12-reciter-list"
      # the reciter search field: tap the first EditText, type a Latin name, photograph the result
      xy=$(python3 - <<'PY'
import re
try:
    xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    raise SystemExit
for m in re.finditer(r'<node\b[^>]*>', xml):
    a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    if a.get('class', '').endswith('EditText'):
        b = re.search(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', a.get('bounds', ''))
        if b:
            x1, y1, x2, y2 = map(int, b.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            break
PY
)
      if [ -n "$xy" ]; then
        adb shell input tap $xy >/dev/null 2>&1; sleep 1
        adb shell input text "Ajmi" >/dev/null 2>&1; sleep 3
        shot_and_log "13-reciter-search"
      else
        log "no search field on the reciter list"
      fi
    else
      log "the listen sheet has no reciter entry"
    fi
    back; back
  else
    log "the verse panel has no السماع entry"
  fi
else
  log "FAIL: the verse panel never opened"
fi

# ---------------------------------------------------------------- library, adhkar, tasbih
if tap_nav "المكتبة" 62; then
  sleep 2
  shot_and_log "14-library"
  if ui_tap "الأذكار"; then
    sleep 3
    shot_and_log "15-adhkar"
    back
  else
    log "no adhkar card in the library"
  fi
  if ui_tap "المسبحة"; then
    sleep 3
    shot_and_log "16-tasbih"
    back
  else
    log "no tasbih card in the library"
  fi
else
  log "FAIL: library tab not reachable"
fi

# ---------------------------------------------------------------- settings
if tap_nav "الإعدادات" 88; then
  sleep 2
  shot_and_log "17-settings"
  ui_tap "المظهر واللغة" && { sleep 2; shot_and_log "18-appearance"; back; }
else
  log "FAIL: settings tab not reachable"
fi

# ---------------------------------------------------------------- the checklist screens
# جدول الشهر · الأسماء الحسنى · التنبيهات · عن التطبيق. AlarmsActivity is gone as a separate
# screen: its rows now sit under الأذان والإشعارات in the settings hub, so that section is what
# the التنبيهات screen means now. Each one is opened by its own label and audited like every other.
if tap_nav "المكتبة" 62; then
  sleep 2
  if ui_tap "جدول الشهر"; then
    sleep 3; shot_and_log "42-month-table"; back; sleep 2
  else
    log "no 'جدول الشهر' entry on the library screen"
  fi
  if ui_tap "الأسماء الحسنى"; then
    sleep 3; shot_and_log "43-names"; back; sleep 2
  else
    log "no 'الأسماء الحسنى' entry on the library screen"
  fi
  # القبلة and المسبحة live on this same library screen (a tools row and a card), not in the bottom bar
  if ui_tap "القبلة"; then
    sleep 3; shot_and_log "03-qibla"; back; sleep 2
  else
    log "no 'القبلة' entry on the library screen"
  fi
  if ui_tap "المسبحة"; then
    sleep 3; shot_and_log "16-tasbih"; back; sleep 2
  else
    log "no 'المسبحة' entry on the library screen"
  fi
fi
if tap_nav "الإعدادات" 88; then
  sleep 2
  if ui_tap "الأذان والإشعارات" || ui_tap "الأذان والتنبيهات والورد" || ui_tap "التنبيهات"; then
    sleep 3; shot_and_log "44-alerts"; back; sleep 2
  else
    log "no alerts section on the settings screen"
  fi
  if ui_tap "عن التطبيق"; then
    sleep 3; shot_and_log "45-about"; back; sleep 2
  else
    log "no 'عن التطبيق' row on the settings screen"
  fi
fi

# ---------------------------------------------------------------- the widget on the home screen
# the widget is placed the way a person places it: long-press the home screen, open Widgets, find
# the app, drag the widget onto a home screen page. Then it is photographed, and photographed again
# after the device clock moves, with the widget's own text logged both times.
adb shell input keyevent KEYCODE_HOME >/dev/null 2>&1; sleep 3
adb shell input swipe 540 1100 540 1100 1200 >/dev/null 2>&1; sleep 3
shot_and_log "19-home-longpress"
placed=0
if tap "Widgets" 3 || tap "الودجات" 3 || tap "الأدوات" 3; then
  sleep 3
  shot_and_log "19b-widget-picker"
  for i in 1 2 3 4 5 6 7 8; do
    dump
    if has "GPrayer" || has "العائد"; then log "the widget list shows the app (scroll $i)"; break; fi
    adb shell input swipe 540 1800 540 800 300 >/dev/null 2>&1; sleep 1
  done
  shot_and_log "19c-widget-list"
  if tap "GPrayer" 2 || tap "العائد" 2; then
    sleep 3
    shot_and_log "19d-widget-preview"
    # the preview has to be held and dragged onto a home screen page
    for try in 1 2 3; do
      adb shell input swipe 540 1500 540 700 1500 >/dev/null 2>&1
      sleep 3
      adb shell input keyevent KEYCODE_HOME >/dev/null 2>&1
      sleep 3
      dump
      if has "الصلاة" || has "الفجر" || has "المغرب" || has "GPrayer" || has "العائد"; then
        placed=1; log "a widget is on the home screen (try $try)"; break
      fi
      log "no widget on the home screen yet (try $try)"
      adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1; sleep 1
    done
  else
    log "the widget picker has no GPrayer entry"
  fi
else
  log "the launcher long-press menu has no Widgets entry"
fi
shot_and_log "20-widget"
if [ "$placed" = 1 ]; then
  # the widget must redraw on its own when the time moves: the same nodes are logged before and after
  log "widget texts before the clock moves:"; dump && texts
  setclock 122818450026.00
  sleep 75
  log "widget texts after the clock moved:"; dump && texts
  shot_and_log "21-widget-after-clock"
  adb shell settings put global auto_time 1 >/dev/null 2>&1
else
  log "FAIL: the widget was never placed, so the redraw test could not run"
fi

# ---------------------------------------------------------------- change the city, then the widget again
# the second half of the widget test: the place changes, so the times must change without a tap on
# the widget. Everything the screen shows is logged at each step, so a miss is diagnosable.
log "== city change from settings =="
if tap_nav "الإعدادات" 88; then
  sleep 2
  if ui_tap "الموقع"; then
    sleep 2
    shot_and_log "22-location-settings"
    if ui_tap "تحديد يدوي" || ui_tap "اسم المدينة"; then
      sleep 2
      shot_and_log "22b-manual-location"
      xy=$(python3 - <<'PY'
import re
try:
    xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    raise SystemExit
for m in re.finditer(r'<node\b[^>]*>', xml):
    a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    if a.get('class', '').endswith('EditText'):
        b = re.search(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', a.get('bounds', ''))
        if b:
            x1, y1, x2, y2 = map(int, b.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            break
PY
)
      if [ -n "$xy" ]; then
        adb shell input tap $xy >/dev/null 2>&1; sleep 1
        adb shell input text "Cairo" >/dev/null 2>&1; sleep 3
        shot_and_log "22c-city-typed"
        tap "Cairo" 2 || tap "القاهرة" 2 || true
        sleep 3
        shot_and_log "22d-city-picked"
      else
        log "no city text field on the manual location screen"
      fi
    else
      log "the location section has no manual entry"
    fi
    back
  else
    log "no الموقع row in settings"
  fi
  back
else
  log "FAIL: settings not reachable for the city change"
fi
adb shell input keyevent KEYCODE_HOME >/dev/null 2>&1; sleep 4
shot_and_log "23-widget-after-city"
log "widget texts after the city change:"; dump && texts

# ---------------------------------------------------------------- UX checks (the user's eye)
# 1) how many taps the very first run costs
log "first run: $ONB_TAPS taps from launch to the prayer screen"
gfx "home-before"

# 2) touch targets and text on the main screens
touch_targets "prayer-times"
tap_nav "القرآن" 12 || true; sleep 2; dump && touch_targets "quran"; shot_and_log "24-quran-ux"
tap_nav "المكتبة" 62 || true; sleep 2; dump && touch_targets "library"; shot_and_log "25-library-ux"
tap_nav "الإعدادات" 88 || true; sleep 2; dump && touch_targets "settings"; shot_and_log "26-settings-ux"

# 3) jank while scrolling the mushaf and while the drawer moves
tap_nav "القرآن" 12 || true; sleep 2
if tap "صفحات المصحف" 3 || tap "المصور" 3; then
  sleep 3
  adb shell dumpsys gfxinfo $PKG reset >/dev/null 2>&1
  for i in 1 2 3; do adb shell input swipe 900 1200 180 1200 250 >/dev/null 2>&1; sleep 1; done
  for i in 1 2; do adb shell input swipe 180 1200 900 1200 250 >/dev/null 2>&1; sleep 1; done
  gfx "mushaf-scroll"
  shot_and_log "27-mushaf-after-scroll"
  adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1; sleep 2
fi

# 4) back from every main screen: the app must survive and land on a parent screen
tap_nav "القرآن" 12 || true; sleep 2; back_check "quran tab"
tap_nav "المكتبة" 62 || true; sleep 2; back_check "library tab"
tap_nav "الإعدادات" 88 || true; sleep 2; back_check "settings tab"
adb shell input keyevent KEYCODE_HOME >/dev/null 2>&1; sleep 2

# 5) dark theme and English, one screenshot each, then back to Arabic and light
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 5
if tap_nav "الإعدادات" 88; then
  sleep 2
  if ui_tap "المظهر واللغة"; then
    sleep 2
    shot_and_log "28-look-hub"
    if ui_tap "المظهر"; then
      sleep 2
      shot_and_log "29-theme-options"
      tap "داكن" 2 || tap "غامق" 2 || true
      sleep 3
      back
      tap_nav "المواقيت" 12 || tap_nav "الصلاة" 12 || true
      sleep 2
      shot_and_log "30-home-dark"
      back_check "home in dark theme"
      adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 4
      tap_nav "الإعدادات" 88 || true; sleep 2; ui_tap "المظهر واللغة" || true; sleep 2
    fi
    if ui_tap "اللغة"; then
      sleep 2
      shot_and_log "31-language-options"
      if tap "English" 2; then
        sleep 5
        shot_and_log "32-home-english"
        tap_nav "Quran" 12 || tap_nav "القرآن" 12 || true
        sleep 2
        shot_and_log "33-quran-english"
        back_check "quran in English"
        adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 4
        tap_nav "Settings" 88 || tap_nav "الإعدادات" 88 || true; sleep 2
        ui_tap "Language" || ui_tap "اللغة" || true; sleep 2
        tap "العربية" 2 || tap "Arabic" 2 || true
        sleep 5
        shot_and_log "34-back-to-arabic"
      else
        log "no English entry in the language list"
      fi
    else
      log "no اللغة row"
    fi
  else
    log "no المظهر واللغة row in settings"
  fi
fi

# ---------------------------------------------------------------- the screens the first pass did not photograph
# 6) zoom in the written reader, the verse card's own tabs, a verse tapped in image mode,
#    and the tasbih groups. Every step is guarded: a miss is logged and the walk carries on.
log "---- extra pass: zoom, verse card tabs, image verse, tasbih groups"
if tap_nav "القرآن" 50; then sleep 2; fi
if tap "المكتوب" 3 || tap "المصحف المكتوب" 3 || tap_id "btnReaderMode"; then
  sleep 3
  shot "35-text-before-zoom"
  # a pinch needs two fingers at once, which `adb shell input` cannot do: two opposite swipes
  # started together are the closest it gets. The before/after shots are what show the result.
  ( adb shell input swipe 540 1500 540 900 400 >/dev/null 2>&1 ) &
  ( adb shell input swipe 540 900 540 1500 400 >/dev/null 2>&1 ) &
  wait
  sleep 2
  shot_and_log "36-text-after-pinch"
  if tap_verse; then
    sleep 1
    shot_and_log "37-verse-card"
    for lbl in "معاني الكلمات" "سبب النزول" "إعراب" "بلاغة" "تفسير" "ترجمة"; do
      if ui_tap "$lbl"; then
        sleep 2
        shot_and_log "38-card-$(echo "$lbl" | tr ' ' '-')"
      else
        log "no card tab: $lbl"
      fi
    done
    back
  else
    log "the verse card did not open in the extra pass"
  fi
else
  log "the written reader did not open for the zoom step"
fi

# a verse tapped on the image page: the page must show the verse's own shading and number
if tap "المصحف" 3 || tap "وضع الصور" 3; then
  sleep 4
  if tap_verse; then
    sleep 1
    shot_and_log "39-image-verse-tap"
    back
  else
    log "no verse highlight on the image page"
  fi
fi

# the tasbih screen with its groups: the texts are logged, so the groups are named even if a tap misses
if tap_nav "المكتبة" 62; then
  sleep 2
  if ui_tap "التسبيح"; then
    sleep 3
    shot_and_log "40-tasbih-groups"
    for g in "مجموعات" "المجموعات" "أذكار الصباح" "أذكار المساء"; do
      if ui_tap "$g"; then sleep 2; shot_and_log "41-tasbih-$(echo "$g" | tr ' ' '-')"; fi
    done
    back
  else
    log "no التسبيح entry in the library"
  fi
fi

# ---------------------------------------------------------------- report
kill "${LOGPID:-0}" 2>/dev/null || true
sleep 1
{
  echo "== walk log =="; cat "$LOG"
  echo; echo "== shots =="; ls -la "$SHOTS" 2>/dev/null
  echo; echo "== per-screen audit =="; cat "$AUDIT" 2>/dev/null
} > "$SHOTS/qa-report.txt" 2>&1
log "audit: $(grep -c ': ok ' "$AUDIT" 2>/dev/null || echo 0) screens clean, $(grep -E ': (EMPTY-SCREEN|CRASH|CUT-OFF|ELLIPSIS)' "$AUDIT" 2>/dev/null | wc -l) flagged"
{
  echo "== FATAL count =="
  grep -c 'FATAL EXCEPTION' "$OUT/logcat.txt" 2>/dev/null || echo 0
  echo "== crashes =="
  grep -n 'FATAL EXCEPTION' -A 12 "$OUT/logcat.txt" 2>/dev/null | head -200 || true
  echo "== app errors =="
  grep -nE 'E/AndroidRuntime|E/.*gprayer|ANR in com.gprayer.app' "$OUT/logcat.txt" 2>/dev/null | head -80 || true
} > "$OUT/crashes.txt" 2>&1
log "FATAL EXCEPTION lines: $(grep -c 'FATAL EXCEPTION' "$OUT/logcat.txt" 2>/dev/null || echo 0)"
log "done"
ls -la "$SHOTS"
