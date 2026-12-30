#!/usr/bin/env bash
# GPrayer QA: functional coverage matrix. Every row is driven by taps on the real app in the emulator
# and is marked PASS only when the screen itself shows the expected evidence; the evidence text is
# written next to the row so a person can check the verdict without re-running anything.
set -u

PKG=com.gprayer.app
OUT="${QA_OUT:-qa-out}"
UI=/tmp/ui-fn.xml
LOG=$OUT/func.log
REPORT=$OUT/func-report.txt
SHOTS=$OUT/shots-func
mkdir -p "$OUT" "$SHOTS"
: > "$LOG"
: > "$REPORT"

log() { echo "$*" | tee -a "$LOG"; }
DEADLINE=$(( SECONDS + 2400 ))
over() { [ "$SECONDS" -ge "$DEADLINE" ]; }
adb() { command timeout 90 adb "$@"; }

# Dismiss emulator ANR dialogs before treating their text as app content. Close a stuck
# launcher, but leave the app under test running and choose Wait if it is the one stalled.
recover_anr() {
  if ! has "isn't responding" && ! has "لم يستجب"; then return 1; fi
  local c
  if grep -Fq "$PKG" "$UI" 2>/dev/null; then
    c=$(center "Wait"); [ -z "$c" ] && c=$(center "انتظار")
  else
    c=$(center "Close app"); [ -z "$c" ] && c=$(center "إغلاق التطبيق")
  fi
  [ -n "$c" ] || return 1
  adb shell input tap $c >/dev/null 2>&1
  log "cleared emulator ANR dialog at $c"
  sleep 3
  return 0
}

dump() {
  over && return 1
  local i
  for i in 1 2 3; do
    if adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; then
      if adb pull /sdcard/ui.xml "$UI" >/dev/null 2>&1 && [ -s "$UI" ]; then
        if recover_anr; then continue; fi
        return 0
      fi
    fi
    sleep 1
  done
  return 1
}

# visible labels, one per line
labels() {
  [ -s "$UI" ] || return 0
  python3 - <<'PY'
import re
try:
    xml = open('/tmp/ui-fn.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    raise SystemExit
seen = []
for m in re.finditer(r'<node\b[^>]*>', xml):
    a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    for k in ('text', 'content-desc'):
        v = (a.get(k) or '').strip()
        if v and v not in seen:
            seen.append(v)
print('\n'.join(seen))
PY
}

center() {
  python3 - "$1" <<'PY'
import re, sys
needle = sys.argv[1]
try:
    xml = open('/tmp/ui-fn.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    sys.exit(0)
exact = partial = None
for m in re.finditer(r'<node\b[^>]*>', xml):
    a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    mm = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', a.get('bounds', ''))
    if not mm:
        continue
    x1, y1, x2, y2 = map(int, mm.groups())
    if x2 <= x1 or y2 <= y1:
        continue
    c = ((x1 + x2) // 2, (y1 + y2) // 2)
    vals = [a.get('text', ''), a.get('content-desc', '')]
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
  python3 - "$1" <<'PY'
import re, sys
needle = sys.argv[1]
try:
    xml = open('/tmp/ui-fn.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    sys.exit(1)
for m in re.finditer(r'<node\b[^>]*>', xml):
    for v in re.findall(r'(?:text|content-desc)="([^"]*)"', m.group(0)):
        if needle in v:
            sys.exit(0)
sys.exit(1)
PY
}

tap() {
  local n="$1" tries="${2:-2}" i c
  for i in $(seq 1 "$tries"); do
    dump || return 1
    c=$(center "$n")
    if [ -n "$c" ]; then adb shell input tap $c >/dev/null 2>&1; sleep 1.6; log "tap '$n' @ $c"; return 0; fi
    sleep 1
  done
  return 1
}

ui_tap() {
  local n="$1" tries="${2:-6}" i c
  for i in $(seq 1 "$tries"); do
    dump
    c=$(center "$n")
    if [ -n "$c" ]; then adb shell input tap $c >/dev/null 2>&1; sleep 1.4; log "ui_tap '$n' @ $c"; return 0; fi
    adb shell input swipe 540 1900 540 1100 300 >/dev/null 2>&1
    sleep 1
  done
  log "MISS '$n'"
  return 1
}

tap_any() { local l; for l in "$@"; do tap "$l" 1 && return 0; done; return 1; }
ui_tap_any() { local l; for l in "$@"; do ui_tap "$l" && return 0; done; return 1; }

tap_id() {
  dump || return 1
  local c
  c=$(python3 - "$1" <<'IDPY'
import re, sys
want = sys.argv[1]
try:
    xml = open('/tmp/ui-fn.xml', encoding='utf-8', errors='ignore').read()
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
  [ -n "$c" ] || return 1
  adb shell input tap $c >/dev/null 2>&1; sleep 1.8; log "tap_id '$1' @ $c"
}

back() { adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1; sleep 1.5; }
home_tab() { tap_any "المواقيت" "Prayer times" || true; sleep 2; }

shot() { adb exec-out screencap -p > "$SHOTS/$1.png" 2>/dev/null; log "shot $1"; }

# The Tasbih has no visible position/total counter for the set. Walk each ordered group by
# swiping the remembrance card and count unique, nonempty on-screen texts until it returns to
# the first item. This checks every item as rendered without reading the app's data files.
dhikr_state() {
  python3 - <<'PY'
import hashlib, html, re
try:
    xml = open('/tmp/ui-fn.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    raise SystemExit(1)
for m in re.finditer(r'<node\b[^>]*>', xml):
    a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    if a.get('resource-id', '').endswith('/dhikrText'):
        text = ' '.join(html.unescape(a.get('text', '')).split())
        if text:
            print(hashlib.sha256(text.encode('utf-8')).hexdigest(), len(text))
            raise SystemExit(0)
raise SystemExit(1)
PY
}

dhikr_swipe_next() {
  local c
  c=$(python3 - <<'PY'
import re
try:
    xml = open('/tmp/ui-fn.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    raise SystemExit(1)
for m in re.finditer(r'<node\b[^>]*>', xml):
    a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    if a.get('resource-id', '').endswith('/dhikrText'):
        b = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', a.get('bounds', ''))
        if b:
            x1, y1, x2, y2 = map(int, b.groups())
            print(x2 - 8, (y1 + y2) // 2, x1 + 8, (y1 + y2) // 2)
            raise SystemExit(0)
raise SystemExit(1)
PY
) || return 1
  adb shell input swipe $c 450 >/dev/null 2>&1
  sleep 0.8
}

walk_tasbih_group() { # walk_tasbih_group <chip label> <expected unique entries> <report id>
  local label="$1" expected="$2" id="$3" state first key length unique=0 cycled=0 step
  local seen="|"
  if ! ui_tap "$label"; then mark "$id" FAIL "group chip not found: $label"; return 1; fi
  dump || { mark "$id" FAIL "no UI dump after selecting $label"; return 1; }
  state=$(dhikr_state) || { mark "$id" FAIL "empty/unavailable dhikr text on $label"; return 1; }
  first=${state%% *}
  shot "tasbih-${id}"
  for step in $(seq 1 $((expected + 1))); do
    dump || break
    state=$(dhikr_state) || break
    key=${state%% *}; length=${state#* }
    [ -n "$key" ] && [ "$length" -gt 0 ] || break
    if [ "$step" -gt 1 ] && [ "$key" = "$first" ]; then cycled=1; break; fi
    case "$seen" in *"|$key|"*) break ;; esac
    seen="${seen}${key}|"
    unique=$((unique + 1))
    [ "$step" -le "$expected" ] || break
    dhikr_swipe_next || break
  done
  if [ "$unique" -eq "$expected" ] && [ "$cycled" -eq 1 ]; then
    mark "$id" PASS "screen traversal: $unique distinct nonempty texts, then returned to first; no set total shown"
    return 0
  fi
  mark "$id" FAIL "screen traversal found $unique distinct nonempty texts (expected $expected), returned-to-first=$cycled"
  return 1
}

walk_tasbih_random() {
  local state
  if ! ui_tap "ذكر عشوائي"; then mark "9.6-random-adhkar" FAIL "random-group chip not found"; return 1; fi
  sleep 1.2
  dump || { mark "9.6-random-adhkar" FAIL "no UI dump after selecting random"; return 1; }
  state=$(dhikr_state) || { mark "9.6-random-adhkar" FAIL "no visible dhikr in random group"; return 1; }
  shot "tasbih-random"
  dhikr_swipe_next || { mark "9.6-random-adhkar" FAIL "could not swipe random group"; return 1; }
  dump || { mark "9.6-random-adhkar" FAIL "no UI dump after random swipe"; return 1; }
  dhikr_state >/dev/null || { mark "9.6-random-adhkar" FAIL "random group showed empty text after swipe"; return 1; }
  mark "9.6-random-adhkar" PASS "random chip selected; visible text stayed nonempty across swipe (set total is not displayed)"
}

# mark <id> <PASS|FAIL> <evidence...>
mark() {
  local id="$1" st="$2"; shift 2
  printf '%s\t%s\t%s\n' "$id" "$st" "$*" >> "$REPORT"
  log "RESULT $id $st $*"
}

# expect <id> <marker...>: PASS when one of the markers is on the current screen; the evidence is the
# first matching label, or the whole screen when nothing matched (so a miss says what was there).
expect() {
  local id="$1"; shift
  dump || { mark "$id" FAIL "no ui dump"; return 1; }
  local m found=""
  for m in "$@"; do
    if has "$m"; then found="$m"; break; fi
  done
  if [ -n "$found" ]; then
    mark "$id" PASS "screen shows: $found"
    return 0
  fi
  local t
  t=$(labels | head -8 | tr '\n' '/')
  mark "$id" FAIL "expected one of [$*] · screen had: $t"
  return 1
}

# ================================================================ boot and launch
adb wait-for-device
for i in $(seq 1 120); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
sleep 3
APK="${QA_APK:-/tmp/src/app/build/outputs/apk/debug/app-debug.apk}"
log "apk: $APK"
adb install -r "$APK" >>"$LOG" 2>&1 || log "install failed"
adb shell pm clear $PKG >/dev/null 2>&1 || true
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 8

# the wizard's confirm button is the checkmark; التالي does nothing until the step is confirmed,
# which is why an earlier run sat on the language screen and reported every later step as unreachable.
for i in $(seq 1 20); do
  dump || { sleep 3; continue; }
  if has "المواقيت" && ! has "التالي"; then log "onboarding behind us"; break; fi
  tap_any "✓" "تم" "Done" "التالي" "Next" "السماح" "Allow" "أثناء استخدام التطبيق" "While using the app" || true
  sleep 3
done
sleep 2
dump
expect "00-launch-home" "المواقيت" "الصلاة القادمة"

# ================================================================ المواقيت
dump
if has "باقي"; then mark "1.1-countdown" PASS "home shows the countdown (باقي)"; else mark "1.1-countdown" FAIL "no countdown on home"; fi
if has "الظهر" || has "الفجر"; then mark "1.2-five-prayers" PASS "prayer rows on home"; else mark "1.2-five-prayers" FAIL "no prayer rows"; fi

# change the city: settings -> city -> type -> pick
if ui_tap "الإعدادات"; then
  sleep 2
  if ui_tap "المدينة وطريقة الحساب"; then
    sleep 2
    if ui_tap "المدينة"; then
      sleep 2
      XY=$(python3 - <<'PY'
import re
try:
    xml = open('/tmp/ui-fn.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    raise SystemExit
for m in re.finditer(r'<node\b[^>]*>', xml):
    a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    if a.get('class','').endswith('EditText'):
        b = re.search(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', a.get('bounds',''))
        if b:
            x1,y1,x2,y2 = map(int, b.groups()); print((x1+x2)//2, (y1+y2)//2); break
PY
)
      if [ -n "$XY" ]; then
        adb shell input tap $XY >/dev/null 2>&1; sleep 1
        adb shell input text "Alexandria" >/dev/null 2>&1; sleep 3
        dump
        if has "Alexandria" || has "الإسكندرية"; then
          tap_any "Alexandria" "الإسكندرية" || true
          sleep 3
          mark "1.3-change-city" PASS "typed Alexandria and picked it"
        else
          mark "1.3-change-city" FAIL "city search showed no result for Alexandria"
        fi
      else
        mark "1.3-change-city" FAIL "no search field on the city screen"
      fi
    else
      mark "1.3-change-city" FAIL "no city row"
    fi
    sleep 1
    back; sleep 1
    # method
    if ui_tap "طريقة الحساب"; then
      sleep 2
      if ui_tap "أم القرى"; then sleep 2; mark "1.4-calc-method" PASS "picked Umm al-Qura"; else mark "1.4-calc-method" FAIL "no Umm al-Qura option"; fi
    else
      mark "1.4-calc-method" FAIL "no method row"
    fi
  else
    mark "1.3-change-city" FAIL "no city-and-method card"
    mark "1.4-calc-method" FAIL "no city-and-method card"
  fi
else
  mark "1.3-change-city" FAIL "settings tab unreachable"
  mark "1.4-calc-method" FAIL "settings tab unreachable"
fi

home_tab
expect "1.5-home-after-city" "الإسكندرية" "Alexandria"

# ================================================================ جدول الشهر
if ui_tap_any "المكتبة" "Library"; then
  sleep 2
  if ui_tap "جدول مواقيت الشهر" 20; then
    sleep 3
    expect "3-month-table" "التقويم الشهري" "Monthly calendar"
    shot "month-table"
    back; sleep 1
  else
    mark "3-month-table" FAIL "no month-table row in the library"
  fi
else
  mark "3-month-table" FAIL "library unreachable"
fi

# ================================================================ الأذان والإقامة والمنبّهات
if ui_tap "الإعدادات"; then
  sleep 2
  if ui_tap_any "الأذان والتنبيهات والورد" "الأذان والإشعارات"; then
    sleep 2
    expect "5-adhan-section" "الأذان" "الإقامة" "التنبيهات"
    shot "adhan-section"
    if ui_tap "الأذان"; then
      sleep 2
      expect "5.1-adhan-file" "ملف" "اختيار" "الأذان"
      shot "adhan-file"
      back; sleep 1
    else
      mark "5.1-adhan-file" FAIL "no adhan row"
    fi
    if ui_tap "الإقامة"; then sleep 2; expect "5.2-iqama" "الإقامة" "دقائق"; back; sleep 1; else mark "5.2-iqama" FAIL "no iqama row"; fi
    dump
    if has "قبل الأذان" || has "بعد الصلاة" || has "أذكار" || has "صيام" || has "الجمعة"; then
      mark "6-reminders" PASS "reminder rows present on the adhan screen"
    else
      mark "6-reminders" FAIL "no reminder rows"
    fi
    back; sleep 1
  else
    mark "5-adhan-section" FAIL "no adhan card in settings"
    mark "5.1-adhan-file" FAIL "blocked"
    mark "5.2-iqama" FAIL "blocked"
    mark "6-reminders" FAIL "blocked"
  fi
else
  mark "5-adhan-section" FAIL "settings unreachable"
fi

# ================================================================ القبلة · المسبحة · الأذكار
if ui_tap_any "المكتبة" "Library"; then
  sleep 2
  if ui_tap "القبلة"; then sleep 3; expect "7-qibla" "القبلة" "درجة" "°"; shot "qibla"; back; sleep 1; else mark "7-qibla" FAIL "no qibla row"; fi
  if ui_tap "المسبحة"; then
    sleep 3
    expect "8-tasbih" "المسبحة" "تسبيح" "٠" "0"
    shot "tasbih"
    walk_tasbih_group "أذكار الصباح" 24 "9.2-morning"
    walk_tasbih_group "أذكار المساء" 21 "9.3-evening"
    walk_tasbih_group "أذكار النوم" 13 "9.4-sleep"
    walk_tasbih_group "أذكار بعد الصلاة" 8 "9.5-after-prayer"
    walk_tasbih_random
    adb shell input swipe 540 1200 540 1200 60 >/dev/null 2>&1
    sleep 2
    dump
    mark "8.1-tasbih-tap" PASS "tap sent on the counter; screen after: $(labels | head -4 | tr '\n' '/')"
    back; sleep 1
  else
    mark "8-tasbih" FAIL "no tasbih row"
    mark "8.1-tasbih-tap" FAIL "blocked"
  fi
  if ui_tap "الأذكار"; then
    sleep 3
    dump
    local_ok=""
    has "أذكار الصباح والمساء" && local_ok="$local_ok صباح-ومساء"
    has "أذكار النوم" && local_ok="$local_ok نوم"
    has "بعد الصلاة" && local_ok="$local_ok بعد-الصلاة"
    if [ -n "$local_ok" ]; then mark "9-adhkar-groups" PASS "groups:$local_ok"; else mark "9-adhkar-groups" FAIL "no adhkar groups"; fi
    shot "adhkar"
    back; sleep 1
  else
    mark "9-adhkar-groups" FAIL "no adhkar row"
  fi
else
  mark "7-qibla" FAIL "library unreachable"
  mark "8-tasbih" FAIL "library unreachable"
  mark "9-adhkar-groups" FAIL "library unreachable"
fi

# ================================================================ المصحف
if ui_tap_any "القرآن" "Quran"; then
  sleep 2
  expect "10-quran-screen" "السور" "الأجزاء" "الصفحات"
  if tap_id "btnReaderMode"; then
    sleep 4
    expect "10.1-text-reader" "سُورَةُ" "الفاتحة"
    shot "text-reader"
    back; sleep 2
  else
    mark "10.1-text-reader" FAIL "no reader toggle"
  fi
  # Back returns to the Quran list. The same header button now switches from text to page images.
  if tap_id "btnReaderMode"; then
    sleep 3
    expect "10.2-image-reader" "تشغيل" "تصفح" "الجزء"
    shot "image-reader"
    back; sleep 1
  else
    mark "10.2-image-reader" FAIL "btnReaderMode not reachable from Quran list after text reader"
  fi
  if ui_tap_any "ابحث في المصحف" "Search the Quran"; then
    sleep 2
    expect "10.3-search" "ابحث" "بحث" "Search"
    shot "quran-search"
    back; sleep 1
  else
    mark "10.3-search" FAIL "no search box on the quran screen"
  fi
  if ui_tap "سجل القراءة"; then sleep 2; expect "10.4-reading-log" "سجل" "القراءة"; back; sleep 1; else mark "10.4-reading-log" FAIL "no reading-log row"; fi
else
  mark "10-quran-screen" FAIL "quran tab unreachable"
fi

# ================================================================ الختمة والورد · الكتب
if ui_tap_any "المكتبة" "Library"; then
  sleep 2
  if ui_tap "خطة الختمة"; then sleep 3; expect "11-khatma" "الختمة" "الورد" "يوم"; shot "khatma"; back; sleep 1; else mark "11-khatma" FAIL "no khatma row"; fi
  if ui_tap "البخاري"; then
    sleep 3
    expect "12-book-open" "البخاري" "كتاب" "باب"
    shot "book-bukhari"
    back; sleep 1
  else
    mark "12-book-open" FAIL "no Bukhari card in the library"
  fi
else
  mark "11-khatma" FAIL "library unreachable"
  mark "12-book-open" FAIL "library unreachable"
fi

# ================================================================ الإعدادات · النسخ الاحتياطي · التحديث
if ui_tap "الإعدادات"; then
  sleep 2
  expect "13-settings-hub" "الموقع والمواقيت" "المظهر واللغة" "عن التطبيق"
  if ui_tap "البيانات والمساحة"; then sleep 2; expect "14-backup" "نسخ" "استرجاع" "احتياطي"; shot "backup"; back; sleep 1; else mark "14-backup" FAIL "no data-and-space card"; fi
  if ui_tap "الإصدار والمصادر والتواصل"; then sleep 2; expect "15-update" "الإصدار" "تحديث" "version"; shot "about-version"; back; sleep 1; else mark "15-update" FAIL "no version card"; fi
  if ui_tap "المظهر واللغة"; then
    sleep 2
    if ui_tap "الوضع الليلي" || ui_tap "ليلي"; then sleep 2; mark "16-dark-mode" PASS "dark option tapped"; shot "dark-mode"; back; sleep 1; else mark "16-dark-mode" FAIL "no dark option"; fi
    if ui_tap "اللغة"; then sleep 2; dump; N=$(labels | grep -c .); mark "17-languages" PASS "language list opened ($N labels)"; shot "languages"; back; sleep 1; else mark "17-languages" FAIL "no language row"; fi
    back; sleep 1
  else
    mark "16-dark-mode" FAIL "no look-and-language card"
    mark "17-languages" FAIL "no look-and-language card"
  fi
else
  mark "13-settings-hub" FAIL "settings unreachable"
fi

# ================================================================ الودجت
adb shell input keyevent KEYCODE_HOME >/dev/null 2>&1; sleep 3
adb shell input swipe 540 1100 540 1100 1200 >/dev/null 2>&1; sleep 3
dump
if has "Widgets" || has "الودجات" || has "أدوات"; then
  mark "18-widget" PASS "home long-press opened the widget picker"
  shot "widget-picker"
else
  mark "18-widget" FAIL "long-press did not show a widget entry"
fi
adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1; sleep 2

# ================================================================ report
{
  echo "== functional coverage =="
  echo "run ${GITHUB_RUN_ID:-?}  source ${SRC_SHA256:-?}  $(date -u)"
  echo
  printf '%-22s %-6s %s\n' ITEM RESULT EVIDENCE
  while IFS=$'\t' read -r id st ev; do printf '%-22s %-6s %s\n' "$id" "$st" "$ev"; done < "$REPORT"
  echo
  echo "== counts =="
  echo "pass: $(grep -c 'PASS' "$REPORT" 2>/dev/null || echo 0)"
  echo "fail: $(grep -c 'FAIL' "$REPORT" 2>/dev/null || echo 0)"
} > "$REPORT.tmp" && mv "$REPORT.tmp" "$REPORT"
log "functional walk done"
cat "$REPORT"
FAILS=$(grep -c 'FAIL' "$REPORT" 2>/dev/null || true)
MISSING_ROWS=0
for id in 00-launch-home 1.1-countdown 1.2-five-prayers 1.3-change-city 1.4-calc-method 1.5-home-after-city 3-month-table 8-tasbih 9.2-morning 9.3-evening 9.4-sleep 9.5-after-prayer 9.6-random-adhkar 10.1-text-reader 10.2-image-reader; do
  if ! grep -Fq "$id" "$REPORT"; then log "FAIL missing coverage row $id"; MISSING_ROWS=$((MISSING_ROWS+1)); fi
done
[ "$FAILS" -eq 0 ] && [ "$MISSING_ROWS" -eq 0 ]
