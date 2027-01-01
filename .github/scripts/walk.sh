#!/usr/bin/env bash
# بند (١ يناير): الجولة الشاملة بقت في fullcheck.sh (كل شاشة وكل زرار بلقطات وPASS/FAIL).
# الملف ده بيسلّم لها فوراً بدل ما يشغّل الجولة القديمة — نفس نقطة الدخول في الـworkflow.
exec bash "$(dirname "$0")/fullcheck.sh"
# Walks the app on a real emulator and takes the four screenshots the reviewer asked for.
#
# Everything is element driven: before each tap the script dumps the UI hierarchy, finds the
# node whose text or content-desc matches, and taps the centre of its bounds. Coordinates are
# used only for the verse itself, because the page is drawn on a canvas and carries no per-verse
# nodes. A screenshot is taken only after the screen has been checked for the state it is
# supposed to show; a failed step is logged and the walk carries on.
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

# has <needle> [exact] : does the last dump carry that text or content-desc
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

# a system permission dialog sits over the app on first launch and blocks everything;
# grant it and carry on. Only a real permission controller window counts.
clear_dialogs() {
  local i
  for i in 1 2 3; do
    dump || return 0
    # an "isn't responding" dialog from the launcher or another app covers the whole walk:
    # wait, never close, so the app under test keeps its state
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

tap() {  # tap <needle> [tries]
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

waitfor() {  # waitfor <needle> [seconds] [exact]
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

# the reader's drawer carries this row; nothing else on the page does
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
  else
    log "drawer already closed"
  fi
  return 0
}

# a verse lives on a canvas: tap the middle band of the screen and confirm the balloon opened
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

# a second tap on the same verse puts the balloon away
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

# ---------------------------------------------------------------- which walk is this run
# الرن الكامل بياخد وقت أطول من مهلة الـjob. عشان كده في وضع سريع «صور بس» بيتفعّل من رسالة
# الكوميت: لو فيها [screens-only] بنصور ست شاشات ونخرج، وده اللي بيتستخدم بعد كل مرحلة.
MODE=full
# وضعان: [screens-only] بيصوّر الست شاشات (آخر المرحلة أو قبل التسليم)، و[screens-only:main]
# بيصوّر الشاشة اللي اتغيّرت بس — الجولة القصيرة دي بتوفّر ربع ساعة من كل دفعة.
LITE=""
git log -1 --pretty=%B 2>/dev/null | grep -q '\[screens-only:main\]' && LITE=main
git log -1 --pretty=%B 2>/dev/null | grep -q '\[screens-only:library\]' && LITE=library
git log -1 --pretty=%B 2>/dev/null | grep -q '\[screens-only:audio\]' && LITE=audio
if [ -n "$LITE" ]; then MODE=screens
elif git log -1 --pretty=%B 2>/dev/null | grep -q '\[screens-only\]'; then MODE=screens
fi
log "walk mode: $MODE ${LITE:+(lite: $LITE)}"

# ---------------------------------------------------------------- the unit-test guard
# tests.yml cannot run in this repository: its "warm the Robolectric SDK jar" step fetches a URL
# that answers 404 and then 429, so the job waits hours and is cancelled. The guard test is plain
# JVM (no Android, no Robolectric), so it runs here instead - twice: on the fixed source and on the
# pre-fix source taken from git, so the run itself shows it fails before and passes after.
GUARD=$SHOTS/junit-guard.txt
: > "$GUARD"
AAPT2_ARG=""
if [ -n "${ANDROID_HOME:-}" ] && [ -x "$ANDROID_HOME/build-tools/35.0.0/aapt2" ]; then
  AAPT2_ARG="-Pandroid.aapt2FromMavenOverride=$ANDROID_HOME/build-tools/35.0.0/aapt2"
fi
run_guard() {  # run_guard <label> [source path]
  local label="$1" src="${2:-}"
  {
    echo "===== $label ====="
    if [ -n "$src" ]; then echo "source under test: $src"; else echo "source under test: the tree as checked out"; fi
    if [ -n "$src" ]; then
      ./gradlew --no-daemon :app:testDebugUnitTest --tests '*AyahBalloonInitOrderTest*' \
        $AAPT2_ARG -DayahBalloonSource="$src" --console=plain 2>&1 | tail -25
    else
      ./gradlew --no-daemon :app:testDebugUnitTest --tests '*AyahBalloonInitOrderTest*' \
        $AAPT2_ARG --console=plain 2>&1 | tail -25
    fi
    echo "gradle exit: $?"
  } >> "$GUARD" 2>&1
}
mkdir -p /tmp/prefix
git show 2889de8:app/src/main/java/com/gprayer/app/ui/AyahBalloon.kt > /tmp/prefix/AyahBalloon.kt 2>/dev/null \
  || echo "the pre-fix file could not be read from git" > /tmp/prefix/AyahBalloon.kt
run_guard "the fix in place (this must pass)"
run_guard "the source before the fix (this must fail)" /tmp/prefix/AyahBalloon.kt
log "unit-test guard finished; see shots/junit-guard.txt"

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
# grant up front so the permission dialog never covers the walk
for p in android.permission.POST_NOTIFICATIONS android.permission.ACCESS_FINE_LOCATION \
         android.permission.ACCESS_COARSE_LOCATION android.permission.RECORD_AUDIO; do
  adb shell pm grant $PKG $p >/dev/null 2>&1 || true
done
adb logcat -c >/dev/null 2>&1 || true
adb logcat >"$OUT/logcat.txt" &
LOGPID=$!
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 6

# ---------------------------------------------------------------- onboarding: التالي ... تم
done_onboarding=0
clear_dialogs || true
for i in $(seq 1 14); do
  dump
  if has "تم" exact; then
    tap "تم" 3 && done_onboarding=1
    break
  fi
  if has "القرآن" exact; then
    log "onboarding already behind us (main screen is up)"
    done_onboarding=1
    break
  fi
  tap "التالي" 3 || true
  sleep 1
done
[ "$done_onboarding" = 1 ] && log "onboarding finished with تم" || log "FAIL: تم never appeared"

if waitfor "القرآن" 25 exact; then log "main screen reached"; else log "FAIL: main screen not reached"; fi
shot "00-main"

# ---------------------------------------------------------------- six screens, fast
if [ "$MODE" = screens ]; then
  log "== screens-only pass =="
  # سيناريو بلاغ الصوت (٣١ ديسمبر): نقفل إشعارات التطبيق من النظام، نتأكد إن البانر بيظهر،
  # وبعدها نشغّل «جرّب الأذان دلوقتي» ونسجّل حالة الصوت من dumpsys.
  if [ "$LITE" = audio ]; then
    AUD=$SHOTS/audio.txt
    : > "$AUD"
    log "== audio scenario =="
    # نفس الرن بياخد لقطة المواقيت على المقاسين قبل ما نقفل الإشعارات، فدليل الصوت
    # ودليل الشكل يطلعوا من رن واحد.
    shot "fast-01-main"
    if timeout 20 adb shell wm size 720x1600 >/dev/null 2>&1 \
       && timeout 20 adb shell wm density 320 >/dev/null 2>&1; then
      sleep 5
      shot "fast-08-main-small"
      timeout 20 adb shell wm size reset >/dev/null 2>&1 || true
      timeout 20 adb shell wm density reset >/dev/null 2>&1 || true
      sleep 3
    fi
    adb shell pm revoke com.gprayer.app android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
    adb shell cmd appops set com.gprayer.app POST_NOTIFICATION ignore >/dev/null 2>&1 || true
    adb shell am force-stop com.gprayer.app >/dev/null 2>&1 || true
    adb shell monkey -p com.gprayer.app 1 >/dev/null 2>&1 || true
    sleep 7
    shot "fast-09-notifications-blocked"
    tap "الإعدادات" 4 || true
    sleep 3
    for i in 1 2 3; do
      tap "الإشعارات" 3 && break
      sleep 1
    done
    sleep 3
    if tap "جرّب الأذان دلوقتي" 4; then
      sleep 4
      shot "fast-10-adhan-test"
      log "adhan test row tapped"
    else
      log "FAIL: the adhan test row was not found"
    fi
    {
      echo "== audio state =="
      adb shell dumpsys audio 2>/dev/null | grep -iE 'player|USAGE_ALARM|Active' | head -30
      echo
      echo "== notification block state =="
      adb shell cmd appops get com.gprayer.app POST_NOTIFICATION 2>/dev/null
      echo
      echo "== logcat (alarm/adhan/notification) =="
      adb logcat -d -t 400 2>/dev/null | grep -iE 'AdhanService|AlarmManager|NotificationService|GpDrawer|FATAL|AndroidRuntime' | tail -60
    } > "$AUD" 2>&1
    cp "$AUD" "$SHOTS/iconcheck.txt" 2>/dev/null || true
    reader_logs
    log "audio scenario done"
    kill "${LOGPID:-0}" 2>/dev/null || true
    exit 0
  fi

  # الجولة القصيرة: الشاشة اللي اتغيّرت بس، وبعدها خروج
  if [ "$LITE" = main ]; then
    shot "fast-01-main"
    log "== small-size pass: 360x800dp =="
    if timeout 20 adb shell wm size 720x1600 >/dev/null 2>&1 \
       && timeout 20 adb shell wm density 320 >/dev/null 2>&1; then
      sleep 5
      shot "fast-08-main-small"
      timeout 20 adb shell wm size reset >/dev/null 2>&1 || true
      timeout 20 adb shell wm density reset >/dev/null 2>&1 || true
    fi
    reader_logs
    log "lite pass done"
    kill "${LOGPID:-0}" 2>/dev/null || true
    { echo "== screens-only lite (main) =="; ls -la "$SHOTS"; } > "$SHOTS/iconcheck.txt" 2>&1
    exit 0
  fi
  shot "fast-01-main"
  tap "القرآن" 4 || true
  waitfor "المكتوب" 12 exact || waitfor "المصور" 12 exact || true
  shot "fast-02-quran"
  if tap "المصور" 4 || tap "المكتوب" 4; then
    sleep 4
    ensure_drawer_closed || true
    shot "fast-03-reader-image"
  fi
  adb shell input keyevent KEYCODE_BACK; sleep 2
  tap "المكتبة" 4 || true
  sleep 2
  shot "fast-04-library"
  # بند ٧: شاشة داخلية كانت من غير سهم رجوع خالص — نتأكد إن السهم بقى ظاهر.
  # بنستنى العنوان نفسه يظهر، مش بس الضغطة تنجح، عشان الصورة تبقى للشاشة الصح.
  opened=0
  for i in 1 2 3 4; do
    if tap "الزكاة" 2; then
      sleep 2
      if waitfor "حاسبة الزكاة" 8; then opened=1; break; fi
    fi
    adb shell input swipe 540 1700 540 800 250; sleep 1
  done
  log "zakat screen opened: $opened"
  shot "fast-07-zakat"
  adb shell input keyevent KEYCODE_BACK; sleep 1
  tap "المكتبة" 3 || true
  sleep 1
  tap "الإعدادات" 4 || true
  sleep 2
  shot "fast-05-settings"
  adb shell input swipe 540 1900 540 700 300; sleep 1
  shot "fast-06-settings-lower"
  # «الرئيسية في صفحة واحدة» (محمد، ٣١ ديسمبر): آخر خطوة، وبعد كل الصور التانية، عشان لو
  # تغيير مقاس الشاشة علّق الإيمولاتير تبقى الصور الباقية اتاخدت خلاص.
  log "== small-size pass: 360x800dp =="
  if timeout 20 adb shell wm size 720x1600 >/dev/null 2>&1 \
     && timeout 20 adb shell wm density 320 >/dev/null 2>&1; then
    sleep 5
    adb shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true
    sleep 2
    tap "المواقيت" 3 || true
    sleep 3
    shot "fast-08-main-small"
    timeout 20 adb shell wm size reset >/dev/null 2>&1 || true
    timeout 20 adb shell wm density reset >/dev/null 2>&1 || true
  else
    log "FAIL: the emulator would not take the small size"
  fi
  reader_logs
  log "screens-only pass done"
  kill "${LOGPID:-0}" 2>/dev/null || true
  {
    echo "== screens-only =="
    cat "$SHOTS/crash.log" 2>/dev/null || echo "no crash.log"
    echo
    ls -la "$SHOTS"
  } > "$SHOTS/iconcheck.txt" 2>&1
  exit 0
fi


# a bottom tab by name, with the slot's position as the fallback
tap_nav() {
  local label="$1" pct="$2" size w h
  tap "$label" 3 && return 0
  size=$(adb shell wm size 2>/dev/null | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p')
  w=${size%% *}; h=${size##* }
  [ -n "${w:-}" ] && [ -n "${h:-}" ] || { w=720; h=1600; }
  log "nav '$label' not on screen by name, tapping its slot at $pct% width"
  tap_xy $((w * pct / 100)) $((h * 93 / 100))
}

# ---------------------------------------------------------------- settings screen
if tap_nav "الإعدادات" 12; then
  if waitfor "طريقة الحساب" 10 || waitfor "المظهر" 6; then
    shot "05-settings"
  else
    log "FAIL: settings screen never showed its cards"
  fi
else
  log "FAIL: settings tab not reachable"
fi

# ---------------------------------------------------------------- library screen
if tap_nav "المكتبة" 62; then
  if waitfor "السنن والنوافل" 10 || waitfor "الأذكار" 6 || waitfor "الكتب" 4; then
    shot "06-library"
  else
    log "FAIL: library screen never showed its cards"
  fi
else
  log "FAIL: library tab not reachable"
fi

# back to the prayer screen before the reader walk
tap_nav "المواقيت" 88 || true
sleep 1

# ---------------------------------------------------------------- quran screen
if tap "القرآن" 4; then
  if waitfor "المكتوب" 15 exact || waitfor "المصور" 10 exact; then
    shot "00-quran"
  else
    log "FAIL: quran screen never showed its mode toggle"
  fi
else
  log "FAIL: bottom tab القرآن not found"
fi

# ---------------------------------------------------------------- the two readers
# The Quran screen's header carries one toggle whose name is the mode it opens, so the mode
# alternates with every visit. Whichever one is up first, both modes get their two shots.
reader_round() {
  local mode="$1" label balloon_shot collapsed_shot
  # the header toggle is named after the mode you are IN, and tapping it opens the other one
  if [ "$mode" = "image" ]; then
    label="المكتوب"; balloon_shot="02-image-balloon"; collapsed_shot="03-image-collapsed"
  else
    label="المصور"; balloon_shot="01-text-balloon"; collapsed_shot="04-text-collapsed"
  fi
  if ! tap "$label" 4; then
    log "FAIL: the '$label' toggle is not on the quran screen, so $mode mode was skipped"
    return 1
  fi
  sleep 4
  ensure_drawer_closed || true
  if tap_verse; then
    shot "$balloon_shot"
  else
    log "FAIL: balloon never opened in $mode mode ($balloon_shot not taken)"
  fi
  close_balloon || true
  sleep 1
  if ensure_drawer_closed; then
    shot "$collapsed_shot"
  else
    log "FAIL: drawer would not collapse for $collapsed_shot"
  fi
  adb shell input keyevent KEYCODE_BACK
  sleep 2
  if ! waitfor "المكتوب" 8 exact && ! waitfor "المصور" 8 exact; then
    log "note: back from $mode mode did not land on the quran screen"
  fi
  return 0
}

if waitfor "المصور" 10 exact; then
  reader_round "text"
  reader_round "image"
elif waitfor "المكتوب" 10 exact; then
  reader_round "image"
  reader_round "text"
else
  log "FAIL: the quran screen never showed its mode toggle"
fi

# ---------------------------------------------------------------- the reader's own crash record
# crash.log and the reader's own logcat lines go into the shots directory so the existing
# artifact carries them, and the publish step copies them into ci-build.log on the branch.
reader_logs() {
  adb shell run-as $PKG cat files/crash.log > "$SHOTS/crash.log" 2>/dev/null ||
    echo "crash.log could not be read with run-as" > "$SHOTS/crash.log"
  adb logcat -d -s GPrayerReader GPrayerCrash GPrayerMushaf AndroidRuntime:E > "$SHOTS/reader-logcat.txt" 2>&1 || true
  log "crash.log: $(wc -c < "$SHOTS/crash.log" 2>/dev/null || echo 0) bytes; reader logcat: $(wc -l < "$SHOTS/reader-logcat.txt" 2>/dev/null || echo 0) lines"
}
reader_logs

# ---------------------------------------------------------------- offline pass
# The field crash arrived on a page whose download failed. With the network cut the page store
# cannot download, so the reader must show its own error card instead of dying.
adb shell cmd connectivity airplane-mode enable >/dev/null 2>&1 || true
adb shell settings put global airplane_mode_on 1 >/dev/null 2>&1 || true
adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true >/dev/null 2>&1 || true
sleep 2
log "network cut for the offline pass"
if tap "القرآن" 4; then
  sleep 3
  ensure_drawer_closed || true
  tap "المصور" 4 || log "note: المصور toggle not found in the offline pass"
  sleep 5
  tap_verse || log "note: no balloon in the offline pass"
  sleep 2
  shot "07-offline"
  dump
  has "التنزيل وقف" && log "OFFLINE: the reader showed its download-failure card" || log "OFFLINE: no download-failure card on screen"
  adb shell input keyevent KEYCODE_BACK
  sleep 2
else
  log "note: القرآن not reachable for the offline pass"
fi
reader_logs
adb shell cmd connectivity airplane-mode disable >/dev/null 2>&1 || true
adb shell settings put global airplane_mode_on 0 >/dev/null 2>&1 || true

# ---------------------------------------------------------------- the whole app, by real taps
# محمد طلب مشي كامل للتطبيق مش للقارئ بس: كل تاب وكل كارت وكل صف في الضبط، بسكرين شوت ولوج لكل
# خطوة، وأي crash أو ANR بيتسجل بالحرف. السكربت بيمشي على العناصر نفسها (uiautomator) مش بالأنشطة.
log "== full-app walk =="
python3 .github/scripts/walk_all.py >> "$LOG" 2>&1 || log "the full walk stopped early"
reader_logs
cp "$SHOTS/sweep-report.txt" "$OUT/sweep-report.txt" 2>/dev/null || true

# ---------------------------------------------------------------- report
kill "${LOGPID:-0}" 2>/dev/null || true
{
  echo "== unit-test guard =="
  cat "$SHOTS/junit-guard.txt" 2>/dev/null || echo "no junit-guard.txt"
  echo
  echo "== full-app walk report =="
  cat "$SHOTS/sweep-report.txt" 2>/dev/null || echo "no sweep-report.txt"
  echo
  echo "== reader crash record =="
  cat "$SHOTS/crash.log" 2>/dev/null || echo "no crash.log"
  echo
  echo "== GPrayerReader / GPrayerCrash logcat =="
  tail -n 200 "$SHOTS/reader-logcat.txt" 2>/dev/null || echo "no reader-logcat.txt"
  echo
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
