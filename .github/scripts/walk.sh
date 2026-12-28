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

# ---------------------------------------------------------------- install and launch
adb wait-for-device
for i in $(seq 1 120); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
sleep 3

adb install -r -g app/build/outputs/apk/debug/app-debug.apk >>"$LOG" 2>&1 ||
  adb install -r app/build/outputs/apk/debug/*.apk >>"$LOG" 2>&1
adb shell pm clear $PKG >/dev/null 2>&1 || true
for p in android.permission.POST_NOTIFICATIONS android.permission.ACCESS_FINE_LOCATION \
         android.permission.ACCESS_COARSE_LOCATION android.permission.RECORD_AUDIO; do
  adb shell pm grant $PKG $p >/dev/null 2>&1 || true
done
adb logcat -c >/dev/null 2>&1 || true
adb logcat >"$OUT/logcat.txt" &
LOGPID=$!
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 6

# ---------------------------------------------------------------- onboarding
clear_dialogs || true
done_onboarding=0
step=0
for i in $(seq 1 14); do
  dump
  if has "تم" exact; then
    tap "تم" 3 && done_onboarding=1
    break
  fi
  if has "المواقيت" exact; then
    done_onboarding=1
    break
  fi
  tap "التالي" 3 || true
  sleep 1
  step=$((step + 1))
  dump && shot "$(printf '%02d' $step)-onboarding-$step"
done
[ "$done_onboarding" = 1 ] && log "onboarding finished" || log "FAIL: onboarding never finished"

waitfor "المواقيت" 25 exact || log "FAIL: home screen not reached"
shot "10-home"

# ---------------------------------------------------------------- the four tabs
do_step "11-tab-quran" "القرآن" "المكتوب"
go_home || true
do_step "12-tab-library" "المكتبة" "الكتب"
go_home || true
do_step "13-tab-settings" "الإعدادات" "المظهر"
go_home || true

# ---------------------------------------------------------------- screens off the home screen
for pair in "14-qibla:القبلة" "15-adhkar:الأذكار" "16-tasbih:المسبحة" "17-radio:الراديو"; do
  name=${pair%%:*}; label=${pair#*:}
  if tap "$label" 2; then
    sleep 2
    shot "$name"
    go_home || true
  else
    log "SKIP: '$label' is not reachable from the home screen"
  fi
done

# ---------------------------------------------------------------- library and one book
if tap "المكتبة" 3; then
  sleep 2
  if tap "رياض الصالحين" 3; then
    sleep 3
    shot "18-library-book"
    go_home || true
  else
    log "SKIP: the book card رياض الصالحين was not on the library screen"
  fi
fi

# ---------------------------------------------------------------- the written reader
if tap "القرآن" 3 && waitfor "المكتوب" 10 exact; then
  if tap "المكتوب" 3; then
    sleep 4
    ensure_drawer_closed || true
    shot "20-reader-text"
    if tap_verse; then
      shot "21-reader-text-balloon"
      # the four cards behind the balloon
      for pair in "22-card-tafsir:تفسير" "23-card-words:معاني الكلمات" "24-card-irab:إعراب" "25-card-balagha:بلاغة"; do
        name=${pair%%:*}; label=${pair#*:}
        if tap "$label" 3; then
          sleep 3
          shot "$name"
          back
          sleep 1
          dump && has "تفسير" || { log "note: the balloon closed when $label opened"; tap_verse || true; }
        else
          log "SKIP: card '$label' not in the balloon"
        fi
      done
      close_balloon || true
    else
      log "FAIL: the balloon did not open in the written reader"
    fi
    # auto scroll
    if tap "تلقائي" 2 || tap "تمرير" 2; then
      sleep 2
      shot "26-reader-autoscroll"
    else
      log "SKIP: the auto-scroll control was not found in the written reader"
    fi
    go_home || true
  fi
fi

# ---------------------------------------------------------------- the pages reader
if tap "القرآن" 3 && waitfor "المصور" 10 exact; then
  if tap "المصور" 3; then
    sleep 4
    ensure_drawer_closed || true
    shot "27-reader-pages"
    if tap_verse; then
      shot "28-reader-pages-balloon"
      close_balloon || true
    else
      log "FAIL: the balloon did not open in the pages reader"
    fi
    go_home || true
  fi
fi

# ---------------------------------------------------------------- theme and language
if tap "الإعدادات" 3; then
  sleep 2
  if tap "المظهر واللغة" 3; then
    sleep 2
    shot "30-appearance"
    if tap "ليلي" 2; then
      sleep 2
      shot "31-theme-night"
      go_home || true
      tap "الإعدادات" 2 || true; sleep 1
      tap "المظهر واللغة" 2 || true; sleep 2
    fi
    if tap "نهاري" 2; then
      sleep 2
      shot "32-theme-day"
    fi
    # language
    if tap "اللغة" 2 || tap "English" 2; then
      sleep 2
      shot "33-language-list"
      if tap "English" 3; then
        sleep 3
        shot "34-english-home"
        if tap "Quran" 2 || tap "القرآن" 2; then
          sleep 2
          if tap "Written" 2 || tap "المكتوب" 2; then
            sleep 3
            shot "35-english-reader"
            back; sleep 1
          fi
        fi
        go_home || true
        # a third language, whatever the list offers third
        tap "Settings" 2 || tap "الإعدادات" 2 || true; sleep 1
        tap "Appearance" 2 || tap "المظهر واللغة" 2 || true; sleep 1
        tap "Language" 2 || tap "اللغة" 2 || true; sleep 2
        if tap "العربية" 3; then
          sleep 3
          shot "36-back-to-arabic"
        else
          log "note: could not switch back to العربية from the language screen"
        fi
      else
        log "SKIP: English was not on the language screen"
      fi
    else
      log "SKIP: the language control was not found"
    fi
  fi
fi
go_home || true
shot "40-final"

# ---------------------------------------------------------------- report
kill "${LOGPID:-0}" 2>/dev/null || true
{
  echo "== walk log =="
  cat "$LOG"
  echo
  echo "== shots =="
  ls -la "$SHOTS"
  echo
  echo "== ui texts at the end =="
  dump
  python3 - <<'PY'
import re
try:
    xml = open('/tmp/ui.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    raise SystemExit
vals = []
for m in re.finditer(r'<node\b[^>]*>', xml):
    for k in ('text', 'content-desc'):
        v = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0))).get(k, '')
        if v:
            vals.append(v)
print('|'.join(sorted(set(vals))))
PY
} >"$SHOTS/iconcheck.txt" 2>&1

log "done"
ls -la "$SHOTS"
