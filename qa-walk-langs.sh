#!/usr/bin/env bash
# GPrayer QA: the four main screens in five languages (en, fr, ur, id, tr), plus the full twelve-screen
# pass in English, and a scan of every screen for text that stayed Arabic on a non-Arabic screen.
# Navigation never depends on the current language: every label is tried in all five languages.
set -u

PKG=com.gprayer.app
OUT="${QA_OUT:-qa-out}"
UI=/tmp/ui-lang.xml
LOG=$OUT/walk-langs.log
REPORT=$OUT/walk-langs-report.txt
mkdir -p "$OUT"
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
  over && { log "deadline reached"; return 1; }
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
  log "dump produced no file"
  return 1
}

center() {
  python3 - "$1" <<'PY'
import re, sys
needle = sys.argv[1]
try:
    xml = open('/tmp/ui-lang.xml', encoding='utf-8', errors='ignore').read()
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
    xml = open('/tmp/ui-lang.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    sys.exit(1)
for m in re.finditer(r'<node\b[^>]*>', xml):
    for v in re.findall(r'(?:text|content-desc)="([^"]*)"', m.group(0)):
        if needle in v:
            sys.exit(0)
sys.exit(1)
PY
}

texts() {
  [ -s "$UI" ] || return 0
  python3 - <<'PY' >> "$LOG" 2>&1
import re
try:
    xml = open('/tmp/ui-lang.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    raise SystemExit
seen = []
for m in re.finditer(r'<node\b[^>]*>', xml):
    a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    for k in ('text', 'content-desc'):
        v = a.get(k, '').strip()
        if v and v not in seen:
            seen.append(v)
print('SCREEN:', ' | '.join(seen)[:1600])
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
  local n="$1" tries="${2:-8}" i c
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

tap_any() {  # every label is tried in all five languages
  local l
  for l in "$@"; do tap "$l" 1 && return 0; done
  return 1
}

ui_tap_any() {
  local l
  for l in "$@"; do ui_tap "$l" && return 0; done
  return 1
}

tap_id() {
  dump || return 1
  local c
  c=$(python3 - "$1" <<'IDPY'
import re, sys
want = sys.argv[1]
try:
    xml = open('/tmp/ui-lang.xml', encoding='utf-8', errors='ignore').read()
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

back() { adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1; sleep 1.6; }

shot() {  # shot <dir> <name>
  mkdir -p "$OUT/$1"
  adb exec-out screencap -p > "$OUT/$1/$2.png" 2>/dev/null
  log "shot $1/$2 ($(stat -c%s "$OUT/$1/$2.png" 2>/dev/null || echo 0) bytes)"
}

audit() {  # audit <lang> <shot-name>
  python3 - "$1" "$2" "$REPORT" <<'ARPY'
import re, sys
lang = lang.replace('shots-', '', 1)
try:
    xml = open('/tmp/ui-lang.xml', encoding='utf-8', errors='ignore').read()
except OSError:
    xml = ''
labels = []
for m in re.finditer(r'<node\b[^>]*>', xml):
    a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
    for k in ('text', 'content-desc'):
        v = (a.get(k) or '').strip()
        if v and v not in labels:
            labels.append(v)
# Arabic script is expected in ur; everywhere else it means a string that stayed Arabic
arabic = [] if lang in ('ur', 'ar') else [t for t in labels if re.search(r'[\u0600-\u06FF]', t)]
line = '%s/%s: %d labels, %d Arabic left' % (lang, name, len(labels), len(arabic))
with open(report, 'a', encoding='utf-8') as f:
    f.write(line + '\n')
    for t in arabic[:20]:
        f.write('    AR: ' + t[:110] + '\n')
print('AUDIT ' + line)
ARPY
}

shot_audit() { dump && texts; shot "$1" "$2"; audit "$1" "$2"; }

# labels, each in the five languages plus Arabic, so navigation never depends on the current one
L_TIMES=("المواقيت" "Prayer times" "Horaires" "اوقات" "Waktu salat" "Vakitler")
L_QURAN=("القرآن" "Quran" "Coran" "قرآن" "Al-Quran" "Kur'an")
L_LIBRARY=("المكتبة" "Library" "Bibliothèque" "کتب خانہ" "Perpustakaan" "Kütüphane")
L_SETTINGS=("الإعدادات" "Settings" "Paramètres" "ترتیبات" "Pengaturan" "Ayarlar")
L_LOOK=("المظهر واللغة" "Look and language" "Apparence et langue" "ظاہری شکل اور زبان" "Tampilan dan bahasa" "Görünüm ve dil")
L_LANG=("اللغة" "Language" "Langue" "زبان" "Bahasa" "Dil")

# ================================================================ install and launch
adb wait-for-device
for i in $(seq 1 120); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
sleep 3
APK="${QA_APK:-/tmp/src/app/build/outputs/apk/debug/app-debug.apk}"
log "apk under test: $APK"
adb install -r "$APK" >>"$LOG" 2>&1 || log "install failed"
adb shell pm clear $PKG >/dev/null 2>&1 || true
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 8

sleep 10
for i in $(seq 1 20); do
  dump || { sleep 3; continue; }
  if has "المواقيت" && ! has "التالي"; then log "onboarding behind us"; break; fi
  tap_any "✓" "تم" "Done" "التالي" "Next" "Allow" "السماح" "While using the app" "أثناء استخدام التطبيق" || true
  sleep 3
done
sleep 2

switch_to() {  # switch_to <native label>
  ui_tap_any "${L_SETTINGS[@]}" || { log "FAIL: settings tab not reachable"; return 1; }
  sleep 2
  ui_tap_any "${L_LOOK[@]}" || { log "FAIL: no look-and-language row"; return 1; }
  sleep 2
  ui_tap_any "${L_LANG[@]}" || { log "FAIL: no language row"; return 1; }
  sleep 2
  ui_tap "$1" || { log "FAIL: no '$1' entry in the language list"; return 1; }
  sleep 4
  adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 5
  return 0
}

four_screens() {  # four_screens <code>
  local c="$1"
  if ui_tap_any "${L_TIMES[@]}"; then sleep 2; shot_audit "shots-$c" "$c-01-home"; else log "MISS $c home"; fi
  if ui_tap_any "${L_QURAN[@]}"; then sleep 2; shot_audit "shots-$c" "$c-02-quran"; else log "MISS $c quran"; fi
  if ui_tap_any "${L_LIBRARY[@]}"; then sleep 2; shot_audit "shots-$c" "$c-03-library"; else log "MISS $c library"; fi
  if ui_tap_any "${L_SETTINGS[@]}"; then sleep 2; shot_audit "shots-$c" "$c-04-settings"; else log "MISS $c settings"; fi
}

# ================================================================ the five languages
switch_to "English" && four_screens en

# the rest of the twelve screens, English only
if ui_tap_any $L_QURAN; then
  sleep 2
  tap_id "btnReaderMode" && { sleep 4; shot_audit shots-en en-05-text-reader; back; sleep 2; } || log "MISS en text reader"
  tap_id "btnReaderMode" && { sleep 3; shot_audit shots-en en-06-image-reader; back; sleep 2; } || log "MISS en image reader"
fi
if ui_tap_any $L_LIBRARY; then
  sleep 2
  ui_tap_any "الأذكار" "Adhkar" "Remembrances" && { sleep 3; shot_audit shots-en en-07-adhkar; back; sleep 2; } || log "MISS en adhkar"
  ui_tap_any "المسبحة" "Tasbih counter" "Tasbih" && { sleep 3; shot_audit shots-en en-08-tasbih; back; sleep 2; } || log "MISS en tasbih"
  ui_tap_any "القبلة" "Qibla" && { sleep 3; shot_audit shots-en en-09-qibla; back; sleep 2; } || log "MISS en qibla"
  ui_tap "جدول مواقيت الشهر" 20 && { sleep 3; shot_audit shots-en en-10-month-table; back; sleep 2; } || log "MISS en month table"
  ui_tap_any "الأسماء الحسنى" "The Names" && { sleep 3; shot_audit shots-en en-11-names; back; sleep 2; } || log "MISS en names"
fi
if ui_tap_any $L_SETTINGS; then
  sleep 2
  ui_tap_any "الأذان والإشعارات" "الأذان والتنبيهات والورد" "Adhan and sound" "Adhan and notifications" && { sleep 3; shot_audit shots-en en-12-alerts; back; sleep 2; } || log "MISS en alerts"
  ui_tap_any "عن التطبيق" "About the app" && { sleep 3; shot_audit shots-en en-13-about; back; sleep 2; } || log "MISS en about"
fi

switch_to "Français"  && four_screens fr
switch_to "اردو"      && four_screens ur
switch_to "Bahasa Indonesia" && four_screens id
switch_to "Türkçe"    && four_screens tr
switch_to "English"   || log "could not switch back to English"

# ================================================================ report
{
  echo "== multi-language walk =="
  echo "run ${GITHUB_RUN_ID:-?}  source ${SRC_SHA256:-?}"
  echo
  cat "$REPORT"
  echo
  echo "== shots =="
  ls -la "$OUT"/shots-* 2>/dev/null
} > "$REPORT.tmp" && mv "$REPORT.tmp" "$REPORT"
log "done"
ls -la "$OUT"/shots-* 2>/dev/null
MISSING=0
for code in en fr ur id tr; do
  for view in 01-home 02-quran 03-library 04-settings; do
    file="$OUT/shots-$code/$code-$view.png"
    if [ ! -s "$file" ]; then log "FAIL missing screenshot $file"; MISSING=$((MISSING+1)); fi
  done
done
for name in en-05-text-reader en-06-image-reader en-10-month-table; do
  file="$OUT/shots-en/$name.png"
  if [ ! -s "$file" ]; then log "FAIL missing screenshot $file"; MISSING=$((MISSING+1)); fi
done
if [ "$MISSING" -eq 0 ]; then log "all required language screenshots are present"; fi
[ "$MISSING" -eq 0 ]
