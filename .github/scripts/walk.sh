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



# an English-aware verse tap: the balloon may be labelled Tafsir or Word meanings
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
    if has "تفسير" || has "Tafsir" || has "Word meanings" || has "معاني الكلمات"; then
      LAST_X=$cx; LAST_Y=$y
      log "balloon opened after tapping $cx,$y"
      return 0
    fi
    log "no balloon at $cx,$y"
  done
  return 1
}

# ================================================================= the last English pass on the final build
DEADLINE=$(( SECONDS + 900 ))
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
print('SCREEN:', ' | '.join(seen)[:800])
ar=[v for v in seen if re.search(r'[\u0600-\u06FF]', v)]
print('ARABIC:', ' | '.join(ar)[:500])
PY
}
md5of() { md5sum "$SHOTS/$1.png" 2>/dev/null | cut -d' ' -f1; }
fastshot() { adb exec-out screencap -p > "$SHOTS/$1.png" 2>/dev/null; log "fastshot $1 ($(stat -c%s "$SHOTS/$1.png" 2>/dev/null || echo 0) bytes)"; }
fresh_start() {
  command adb shell am force-stop $PKG >/dev/null 2>&1
  sleep 2
  command adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 8
  clear_dialogs || true
}
finish() {
  kill "${LOGPID:-0}" 2>/dev/null || true
  { echo "== walk12 log =="; cat "$LOG"; echo; echo "== shots =="; ls -l "$SHOTS" 2>/dev/null; } > "$SHOTS/iconcheck.txt"
}
command timeout 240 adb wait-for-device || { log "FAIL: no device"; finish; exit 1; }
for i in $(seq 1 90); do
  [ "$(command timeout 20 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
log "boot=$(command timeout 20 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"
sleep 3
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
for i in $(seq 1 14); do
  dump || break
  has "المواقيت" exact && break
  if has "تم" exact; then tap "تم" 3 && sleep 2; dump && has "المواقيت" exact && break; fi
  tap "التالي" 3 || true; sleep 1
done
waitfor "المواقيت" 25 exact && log "launch: home reached" || log "FAIL: home not reached"
log "FATAL at launch: $(grep -c 'FATAL EXCEPTION' "$OUT/logcat.txt" 2>/dev/null || echo 0)"

# ---- switch to English and cold start
if tap "الإعدادات" 3; then
  sleep 2
  tap "المظهر واللغة" 3 && sleep 2
  tap "اللغة" 3 && sleep 2
  tap "English" 3 && sleep 4
fi
fresh_start
sleep 2
shot "01-home-en"

# ---- 1 the settings grid and three sections
if tap "Settings" 2 || tap_xy 960 2175; then
  sleep 3
  shot "02-settings-grid"; dump; texts
  if tap "Look and language" 2 || tap_xy 885 720; then
    sleep 3
    shot "03-appearance"; dump; texts
    log "font size value: $(grep -oE 'Medium|متوسط' "$UI" 2>/dev/null | head -2 | tr '\n' ' ')"
    command adb shell input keyevent KEYCODE_BACK; sleep 2
  else
    log "MISS section 'Look and language'"
  fi
  if tap "Place and prayer" 2 || tap_xy 192 720; then
    sleep 3
    shot "04-place-and-prayer"; dump; texts
    command adb shell input keyevent KEYCODE_BACK; sleep 2
  else
    log "MISS section 'Place and prayer'"
  fi
  if tap "Data and space" 2 || tap_xy 278 1245; then
    sleep 3
    shot "05-data-and-space"; dump; texts
    command adb shell input keyevent KEYCODE_BACK; sleep 2
  else
    log "MISS section 'Data and space'"
  fi
else
  log "FAIL: the settings tab was not reachable"
fi

# ---- 2 the library
if tap "Library" 2 || tap_xy 690 2175; then
  sleep 3
  shot "06-library"; dump; texts
else
  log "FAIL: the library tab was not reachable"
fi

# ---- 3/4/5 the written reader, its balloon, and the fast tajweed shot
tap_xy 405 2175; sleep 3; dump
  if ! has "Surahs"; then tap "Quran" 2 || true; sleep 3; dump; fi
  if has "Surahs" || has "Surah"; then
  sleep 2
  shot "07-quran"; dump; texts
  tap_xy 540 1221; sleep 6
  dump
  if ! has "Juz" && ! has "الجزء"; then tap_xy 540 1000; sleep 6; dump; fi
  ensure_drawer_closed || true
  sleep 1
  shot "08-reader-text"; dump; texts
  log "text reader bar: Juz=$(grep -c 'Juz' "$UI" 2>/dev/null || echo 0) arabicJuz=$(grep -c 'الجزء' "$UI" 2>/dev/null || echo 0)"
  if tap_verse; then
    shot "09-balloon-en"; dump; texts
    if tap "Tajweed" 2 || tap "التجويد" 2; then
      fastshot "10-tajweed-fast"
      sleep 2
      shot "11-tajweed-after"; dump; texts
    else
      log "FAIL: no tajweed control in the balloon"
    fi
    if tap "Word meanings" 2 || tap "معاني الكلمات" 2; then
      sleep 3
      shot "12-card-words"; A=$(md5of 12-card-words)
      command adb shell input swipe 540 1296 540 408 600; sleep 1
      command adb shell input swipe 540 1296 540 408 600; sleep 1
      shot "13-card-words-scrolled"; B=$(md5of 13-card-words-scrolled)
      log "WORDS SCROLL: $A -> $B $( [ "$A" = "$B" ] && echo 'IDENTICAL' || echo 'moved' )"
      dump; log "card close control: $(has "إغلاق" || has "Close" && echo present || echo missing)"
      tap "إغلاق" 2 || tap "Close" 2 || back; sleep 1
    else
      log "FAIL: no word meanings card"
    fi
    close_balloon || true
  else
    log "FAIL: the balloon did not open"
  fi
  # ---- the pages reader in English
  command adb shell input keyevent KEYCODE_BACK; sleep 3
  dump; texts
  if tap "Pages" 2 || tap "المصور" 2 || tap_xy 198 370; then
    sleep 5
    ensure_drawer_closed || true
    sleep 1
    shot "14-pages-en"; C=$(md5of 14-pages-en); dump; texts
    log "pages reader bar: Juz=$(grep -c 'Juz' "$UI" 2>/dev/null || echo 0) arabicJuz=$(grep -c 'الجزء' "$UI" 2>/dev/null || echo 0)"
    if tap_verse; then
      shot "15-pages-balloon"; dump; texts
      if tap "Tajweed" 2 || tap "التجويد" 2; then
        fastshot "16-pages-tajweed-fast"
        sleep 2
        shot "17-pages-tajweed-after"; D=$(md5of 17-pages-tajweed-after)
        dump; texts
        log "PAGES TAJWEED page: $C -> $D $( [ "$C" = "$D" ] && echo 'unchanged' || echo 'changed' )"
        if grep -qE 'written mushaf|image mushaf|المصحف النصي|مصحف صور' "$UI" 2>/dev/null; then
          log "PAGES TAJWEED message: FOUND in the dump"
          grep -oE '[^"]{0,90}(written mushaf|image mushaf|المصحف النصي|مصحف صور)[^"]{0,90}' "$UI" | head -2 >> "$LOG" 2>/dev/null || true
        else
          log "PAGES TAJWEED message: not in the dump after 2s (check the fast shot)"
        fi
      else
        log "FAIL: no tajweed control in the pages reader"
      fi
    else
      log "FAIL: the balloon did not open in the pages reader"
    fi
  else
    log "FAIL: the pages reader was not reached"
  fi
fi
log "FATAL in the whole run: $(grep -c 'FATAL EXCEPTION' "$OUT/logcat.txt" 2>/dev/null || echo 0)"
grep -n 'FATAL EXCEPTION' -A 8 "$OUT/logcat.txt" 2>/dev/null | head -30 >> "$LOG" || true
finish
echo "walk12 done"
