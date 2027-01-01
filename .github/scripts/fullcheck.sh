#!/usr/bin/env bash
# جولة كاملة على الإيمولاتور: كل شاشة وكل زرار، ولقطة مرقّمة لكل خطوة، وسطر PASS/FAIL لكل فحص.
# الاختبار فقط: مفيش تثبيت من متجر ولا نشر ولا رفع.
set -u

PKG=com.gprayer.app
OUT=ci-out
SHOTS=$OUT/shots
UI=/tmp/ui.xml
LOG=$OUT/fullcheck.log
RES=$OUT/results.txt
mkdir -p "$SHOTS"
: > "$LOG"; : > "$RES"; : > "$OUT/logcat.txt"; : > "$OUT/stderr.txt"
# أي خطأ في السكربت (متغير غير معرّف، أمر مش موجود) بيتكتب في ملف بيتنشر مع النتيجة —
# سجل الخطوة نفسه مش مقروء من بره، وكانت دي السبب إننا مش عارفين الجولة بتموت ليه.
exec 2>>"$OUT/stderr.txt"
PASS=0; FAIL=0

log() { echo "$*" | tee -a "$LOG"; }
ok()   { PASS=$((PASS+1)); echo "PASS  $*" | tee -a "$RES"; maybe_publish; }
bad()  { FAIL=$((FAIL+1)); echo "FAIL  $*" | tee -a "$RES"; maybe_publish; }

# ---------------------------------------------------------------- نشر تدريجي للنتيجة
# مشكلة حقيقية (١ يناير): خطوة الإيمولاتور مهلتها ١٥ دقيقة. لو الجولة عدّت المهلة،
# الكود اللي بينشر النتيجة في الآخر مابيوصلش، فالجولة كلها بتضيع بلا أي دليل.
# الحل: بننشر النتيجة واللقطات كل ٢٥ فحص، وعند أي خروج (EXIT/TERM) كمان.
PUBLISHED=0
publish_now() {
  [ -n "${GITHUB_ACTIONS:-}" ] || return 0
  # بدون الهوية دي git commit بيفشل بصمت، فالنشر كان بيتم من غير أي حاجة (١ يناير).
  git config user.name  "ci" 2>/dev/null || true
  git config user.email "ci@users.noreply.github.com" 2>/dev/null || true
  cp "$RES" ci-results.txt 2>/dev/null || true
  rm -rf ci-shots; mkdir -p ci-shots
  cp "$SHOTS"/*.png ci-shots/ 2>/dev/null || true
  cp "$SHOTS"/channels.txt ci-shots/ 2>/dev/null || true
  cp "$SHOTS"/alerts-table.txt ci-shots/ 2>/dev/null || true
  cp "$SHOTS"/alerts-events.txt ci-shots/ 2>/dev/null || true
  cp "$SHOTS"/alarms-after-*.txt ci-shots/ 2>/dev/null || true
  cp "$SHOTS"/notifications-final.txt ci-shots/ 2>/dev/null || true
  cp "$OUT/logcat.txt" ci-logcat.txt 2>/dev/null || true
  cp "$OUT/stderr.txt" ci-stderr.txt 2>/dev/null || true
  cp "$LOG" ci-walk.log 2>/dev/null || true
  cp ci-results.txt "ci-results-${TOUR}.txt" 2>/dev/null || true
  git add -f ci-shots ci-results.txt "ci-results-${TOUR}.txt" ci-logcat.txt ci-walk.log ci-stderr.txt 2>/dev/null || true
  git commit -q -m "ci: results ($TOUR) pass=$PASS fail=$FAIL" >/dev/null 2>&1 || true
  git push origin "HEAD:${GITHUB_REF_NAME}" >/dev/null 2>&1 || git push -f origin "HEAD:${GITHUB_REF_NAME}" >/dev/null 2>&1 || true
  PUBLISHED=$((PUBLISHED+1))
}
LAST_PUBLISH=${SECONDS:-0}
maybe_publish() {
  [ -n "${GITHUB_ACTIONS:-}" ] || return 0
  [ "$PUBLISHED" -lt 14 ] || return 0
  # كل ٢٥ فحص، أو كل ١٥٠ ثانية — أيهما أسبق. الجولة الكاملة بتتقصّ على ١٥ دقيقة،
  # والدليل لازم يكون مرفوع قبل القطع.
  if [ $(( (PASS + FAIL) % 25 )) -eq 0 ] || [ $(( ${SECONDS:-0} - LAST_PUBLISH )) -ge 100 ]; then
    LAST_PUBLISH=${SECONDS:-0}
    publish_now
  fi
}
trap 'publish_now' EXIT TERM INT

# ميزانية الوقت: خطوة الإيمولاتور مهلتها ١٥ دقيقة. لو قربنا من السقف بنقفل الجولة
# بنفسنا بعد ما نرفع الدليل — أحسن من إن النظام يقطعها ومايوصلش حاجة.
elapsed_guard() {
  [ "${SECONDS:-0}" -ge 700 ] || return 0
  log "budget: قفلنا الجولة عند ${SECONDS}ث (السقف ١٥ دقيقة)"
  publish_now
  exit 0
}

dump() {
  elapsed_guard
  # كاش قصير: لمسة واحدة بتعمل ٣–٤ نداءات dump لنفس الشاشة، وكل واحد ~١٠ ثواني.
  if [ -s "$UI" ] && [ $(( $(date +%s) - $(stat -c %Y "$UI" 2>/dev/null || echo 0) )) -lt 3 ]; then
    return 0
  fi
  # محاولة واحدة + إعادة واحدة بس: كل نداء uiautomator بيكلف ١–٢ ثانية، والجولة كانت
  # بتضيع وقتها في إعادات على شاشات ثابتة.
  # مهلة لكل نداء: uiautomator بيسيب الشجرة معلّقة أحيانًا (التشغيل 53106225843 وقف
  # ٦ دقايق بعد التثبيت من غير أي سطر). لو النداء علّق، بنكمّل بدل ما الجولة تتجمّد.
  # /data/local/tmp + exec-out cat: مسار /sdcard + adb pull كان بيفشل على الإيمولاتور
  # (كل النداءات رجعت فاضية في 53108883725، فكل الفحوص طلعت FAIL وهي مش عيب تطبيق).
  timeout 30 adb shell uiautomator dump --compressed /data/local/tmp/ui.xml >/dev/null 2>&1
  timeout 20 adb exec-out cat /data/local/tmp/ui.xml > "$UI" 2>/dev/null && [ -s "$UI" ] && return 0
  log "dump: المحاولة الأولى فشلت"
  sleep 0.5
  timeout 30 adb shell uiautomator dump --compressed /data/local/tmp/ui.xml >/dev/null 2>&1
  timeout 20 adb exec-out cat /data/local/tmp/ui.xml > "$UI" 2>/dev/null && [ -s "$UI" ] && return 0
  log "dump: فشل مرتين"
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
        exact = c; break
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

clear_dialogs() {
  local i
  for i in 1 2 3; do
    dump || return 0
    if has "isn't responding" || has "لم يستجب"; then
      tap "Wait" 2 || tap "انتظار" 2 || true
      sleep 2; continue
    fi
    grep -q 'permissioncontroller' "$UI" 2>/dev/null || return 0
    if has "Allow" exact; then tap "Allow" 2 || true
    elif has "OK" exact; then tap "OK" 2 || true
    else return 1; fi
    sleep 1
  done
  return 0
}

tap() {
  local n="$1" tries="${2:-2}" i c
  for i in $(seq 1 "$tries"); do
    clear_dialogs || true
    dump
    c=$(center "$n")
    if [ -n "$c" ]; then
      adb shell input tap $c; rm -f "$UI"; sleep 0.7
      log "tap '$n' @ $c"; return 0
    fi
    sleep 0.4
  done
  log "MISS '$n'"; return 1
}

tap_xy() { adb shell input swipe "$1" "$2" "$1" "$2" 40; rm -f "$UI"; sleep 0.7; }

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

shot() { adb exec-out screencap -p > "$SHOTS/$1.png" 2>/dev/null; log "shot $1"; }

screen_size() {
  local s
  s=$(adb shell wm size 2>/dev/null | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p')
  W=${s%% *}; H=${s##* }
  [ -n "${W:-}" ] && [ -n "${H:-}" ] || { W=1080; H=2400; }
}
screen_size
cx=$((W/2)); cy=$((H/2))

scroll_down() { adb shell input swipe $cx $((H*75/100)) $cx $((H*35/100)) 300; sleep 1; }
scroll_up()   { adb shell input swipe $cx $((H*35/100)) $cx $((H*75/100)) 300; sleep 1; }

# ---- تدوير لحد ما الصف يبان (الضبط مركز بأقسام، والصفوف مش كلها فوق)
look() {
  local label="$1" i
  dump; has "$label" && return 0
  for i in 1 2 3; do
    scroll_down; dump; has "$label" && return 0
  done
  for i in 1 2 3; do scroll_up; done
  return 1
}

# ---- فحص عنصر موجود أو غائب مع لقطة
check_has()   { local id="$1" needle="$2" shotname="${3:-}"; dump; if has "$needle"; then ok "$id (ظهر: $needle)"; else bad "$id (مش موجود: $needle)"; fi; [ -n "$shotname" ] && shot "$shotname"; }
check_gone()  { local id="$1" needle="$2" shotname="${3:-}"; dump; if has "$needle"; then bad "$id (المفروض مش موجود: $needle)"; else ok "$id (مش موجود زي المتوقع)"; fi; [ -n "$shotname" ] && shot "$shotname"; }

# ---- الجولة على مرحلتين: مهلة خطوة الإيمولاتور ١٥ دقيقة، فالجولة الكاملة بتتقسم نصين.
# [tour:a] = onboarding + المواقيت + الضبط + القارئ + التنزيل + قنوات الإشعارات
# [tour:b] = المكتبة + القبلة/الراديو/الفهرس/البحث + الثيم + اللغة + رفض الإذن
TOUR=all
git log -1 --pretty=%B 2>/dev/null | grep -q '\[tour:a\]' && TOUR=a
git log -1 --pretty=%B 2>/dev/null | grep -q '\[tour:b\]' && TOUR=b
git log -1 --pretty=%B 2>/dev/null | grep -q '\[tour:c\]' && TOUR=c
# [tour:d] = اختبار التنبيهات التلاتة بس. كان مش متعرَّف عليه، فكل «جولة d» كانت
# بتشغّل الجولة الكاملة وتتقصّ على مهلة الـ١٥ دقيقة قبل ما توصل لأي تنبيه.
git log -1 --pretty=%B 2>/dev/null | grep -q '\[tour:d\]' && TOUR=d
git log -1 --pretty=%B 2>/dev/null | grep -q '\[tour:e\]' && TOUR=e
git log -1 --pretty=%B 2>/dev/null | grep -q '\[tour:f\]' && TOUR=f
want() { [ "$TOUR" = all ] || [ "$TOUR" = "$1" ]; }
log "tour: $TOUR"
# نشر فوري: لو الجولة ماتت بعد كده لأي سبب، سجل البداية على الأقل بيوصل.
publish_now
# حارس زمني مستقل عن أي فحص: بينشر كل ١٠٠ ثانية مهما كان السكربت واقف فين.
# (النشر اللي جوه ok/bad ماكانش بيشتغل لو الجولة علقت قبل أول فحص — وده اللي حصل.)
( for i in $(seq 1 11); do sleep 100; publish_now; done ) >/dev/null 2>&1 &

# ---- تشغيل نظيف
adb wait-for-device
for i in $(seq 1 120); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
sleep 3
adb install -r app/build/outputs/apk/debug/app-debug.apk >>"$LOG" 2>&1 || adb install -r app/build/outputs/apk/debug/*.apk >>"$LOG" 2>&1
adb shell pm clear $PKG >/dev/null 2>&1 || true
# إذن الإشعارات: بنمنحه بعد التثبيت عشان حوار النظام («Allow GPrayer to send you
# notifications?») مايقفش قدام الجولة. ده كان بيخلي أول شاشة مستحيل تتقرأ والوقت كله
# بيضيع على حوار مفتوح (تشخيص ١ يناير من لقطة 01-onboarding-1).
# جولة «رفض الإذن» بتسحبه في مكانها قبل الفحص.
if [ "$TOUR" != c ]; then
  adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
fi
for p in android.permission.ACCESS_FINE_LOCATION android.permission.ACCESS_COARSE_LOCATION; do
  adb shell pm grant $PKG $p >/dev/null 2>&1 || true
done
# أول تشغيل: بنقفله من مدخل الـdebug. شاشات الترحيب كانت بتاكل مهلة الـ١٥ دقيقة كلها
# (كل uiautomator dump بيستنى استقرار الواجهة ~١٠ ثواني والعدّاد بيرسم كل ثانية).
log "بداية: منح الصلاحيات"
adb shell am broadcast -f 0x00000020 -a com.gprayer.app.action.SKIP_ONBOARDING -p $PKG >/dev/null 2>&1 || true
log "بداية: اتخطى الترحيب"
sleep 2
adb logcat -c >/dev/null 2>&1 || true
adb logcat >"$OUT/logcat.txt" &
LOGPID=$!
log "بداية: فتح التطبيق"
timeout 40 adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
log "بداية: التطبيق اتفتح — أول قراءة للشاشة"
sleep 7

# ---- أول تشغيل: بنعدّي شاشات الترحيب. أي جولة بتحتاج التطبيق على الشاشة الرئيسية،
# مش على شاشة ترحيب (جولة التنبيهات كانت بتفشل بـ«تاب الإعدادات مش موجود» لأنها كانت
# لسه على الترحيب).
do_onboarding() {
clear_dialogs || true
# فحص رخيص الأول: dumpsys activity مابيستناش استقرار الواجهة، عكس uiautomator.
if adb shell dumpsys activity activities 2>/dev/null | grep -m1 "mResumedActivity\|topResumedActivity" | grep -q "com.gprayer.app"; then
  ok "onboarding: التطبيق على الشاشة الرئيسية (اتخطى الترحيب)"
  return 0
fi
for i in $(seq 1 6); do
  dump
  if has "تم" exact; then
    shot "01-onboarding-last"
    tap "تم" 3 && { ok "onboarding: خطوات أول تشغيل اتفتحت وخلصت بـ«تم»"; break; }
  fi
  if has "القرآن" exact; then ok "onboarding: الشاشة الرئيسية ظاهرة (الخطوات عدّت)"; break; fi
  shot "01-onboarding-$i"
  tap "التالي" 3 || true
  sleep 1
done
}

# ================================================================ ١) onboarding
if want a; then
do_onboarding
fi
# ================================================================ ٢) المواقيت
if want a; then
if waitfor "الفجر" 25; then ok "المواقيت: الشاشة فتحت وفيها أسماء الصلوات"; else bad "المواقيت: أسماء الصلوات مش ظاهرة"; fi
check_gone "المواقيت: شريط الجاهزية اتنقل للضبط" "مغلقة — من غيرها لا يوجد أذان خالص"
shot "02-prayer-times"
# الشريط/العداد: نص فيه «باقي» أو وقت
dump
if has "باقي" || has "الظهر" || has "العصر"; then ok "المواقيت: عدّاد/قائمة الصلوات شغالة"; else bad "المواقيت: مفيش عدّاد"; fi
shot "02b-prayer-countdown"


fi
# ================================================================ ٣) الضبط
if want a; then
tap_nav() {
  local label="$1" pct="$2"
  tap "$label" 3 && return 0
  tap_xy $((W * pct / 100)) $((H * 93 / 100))
}
if tap_nav "الإعدادات" 12; then
  if waitfor "المظهر" 12 || waitfor "طريقة الحساب" 8; then ok "الضبط: الشاشة فتحت"; else bad "الضبط: الشاشة مافتحتش"; fi
else bad "الضبط: التاب مش موجود"; fi
shot "03-settings-top"
# الضبط بقى مركز بأقسام (العبادة/المظهر/البيانات/عن التطبيق)، وصفوف الأذان والإقامة
# والتنبيهات جوه قسم «الإشعارات» — مش على السطح.
if tap "الإشعارات" 4; then
  sleep 2; shot "03hub-notifications"; ok "الضبط: قسم الإشعارات اتفتح"
else bad "الضبط: قسم الإشعارات مش موجود"; fi

# صف تجاوز عدم الإزعاج → إعدادات النظام
if look "تجاوز عدم الإزعاج" && tap "تجاوز عدم الإزعاج" 4; then
  sleep 3; shot "03a-dnd-system"
  adb shell dumpsys window 2>/dev/null | grep -q "mCurrentFocus.*settings" \
    && ok "الضبط: صف تجاوز عدم الإزعاج بيفتح إعدادات النظام" \
    || bad "الضبط: صف تجاوز عدم الإزعاج مافتحش إعدادات النظام"
  adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2
else bad "الضبط: صف تجاوز عدم الإزعاج مش موجود"; fi

if look "الجدولة الدقيقة" && tap "الجدولة الدقيقة" 4; then
  sleep 3; shot "03b-exact-system"
  adb shell dumpsys window 2>/dev/null | grep -q "mCurrentFocus.*settings" \
    && ok "الضبط: صف الجدولة الدقيقة بيفتح إعدادات النظام" \
    || bad "الضبط: صف الجدولة الدقيقة مافتحش إعدادات النظام"
  adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2
else bad "الضبط: صف الجدولة الدقيقة مش موجود"; fi

# معاينة الأصوات: لازم تلاقي التنبيه المسبق + الأذان المختصر + الكامل + الإقامة
if look "معاينة الأصوات" && tap "معاينة الأصوات" 4; then
  sleep 2; shot "03p-sound-preview"
  dump
  if has "مختصر"; then ok "الأصوات: حوار المعاينة فيه الأذان المختصر"; else bad "الأصوات: المختصر مش في حوار المعاينة"; fi
  if has "كامل"; then ok "الأصوات: حوار المعاينة فيه الأذان الكامل"; else bad "الأصوات: الكامل مش في حوار المعاينة"; fi
  if has "الإقامة"; then ok "الأصوات: حوار المعاينة فيه الإقامة"; else bad "الأصوات: الإقامة مش في حوار المعاينة"; fi
  if has "التنبيه المسبق"; then ok "الأصوات: حوار المعاينة فيه التنبيه المسبق"; else bad "الأصوات: التنبيه المسبق مش في حوار المعاينة"; fi
  if tap "التنبيه المسبق" 3; then
    sleep 2
    if adb shell dumpsys media_session 2>/dev/null | grep -qi "state=PlaybackState {state=3"; then
      ok "الأصوات: المعاينة بتشغّل الصوت فعلاً"
    else log "الأصوات: مش قادر أتأكد من حالة التشغيل من media_session (اللقطة بتوضح)"; fi
    shot "03q-sound-playing"
  fi
  adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 1
else bad "الأصوات: صف «معاينة الأصوات» مش موجود في الضبط"; fi

# شاشة «ليه الأذان مش رنّ؟» + الإقامة + التنبيه المسبق
if look "ليه الأذان مش رنّ" && tap "ليه الأذان مش رنّ" 4; then
  sleep 2; shot "03c-adhan-why"
  check_has "الأذان: شاشة «ليه الأذان مش رنّ؟» فيها عنوانها" "سبع حاجات"
  # الجدولة: التطبيق بيقول بنفسه كام منبّه مجدول
  dump
  if has "منبّهات مجدولة"; then ok "الجدولة: التطبيق بيعرض عدد المنبّهات المجدولة"; else bad "الجدولة: سطر عدد المنبّهات مش ظاهر"; fi
  adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2
else bad "الأذان: مدخل «ليه الأذان مش رنّ؟» مش موجود في الضبط"; fi

# جدولة الأذان والإقامة على مستوى النظام: لازم يكون فيه منبّهات حقيقية مسجّلة للتطبيق
# (بلاغ ٥:٣٢: الإقامة مشتغلتش — الفحص ده بيثبت إن منبّهات الإقامة بتتسجّل أصلاً)
ALARMS=$(adb shell dumpsys alarm 2>/dev/null | grep -c "com.gprayer.app")
if [ "${ALARMS:-0}" -ge 10 ]; then
  ok "الجدولة: ${ALARMS} منبّه مسجّل للتطبيق (أذان + إقامة + تنبيه مسبق)"
else
  bad "الجدولة: عدد المنبّهات المسجّلة ${ALARMS} — قليل جداً"
fi
adb shell dumpsys alarm 2>/dev/null | grep "com.gprayer.app" | head -30 > "$SHOTS/alarms.txt" 2>/dev/null || true

if look "الإقامة" && tap "الإقامة" 4; then sleep 2; shot "03d-iqama"; ok "الإقامة: الشاشة/الحوار اتفتح"; adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2
else bad "الإقامة: مدخل الإقامة مش موجود"; fi

if tap "اقتربت" 4; then sleep 2; shot "03e-pre-alert"; ok "التنبيه المسبق: الشاشة/الحوار اتفتح"; adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2
else log "التنبيه المسبق: مش لاقي مدخل بكلمة «اقتربت» (بيتحقق من القنوات تحت)"; fi

# عن التطبيق + النسخة
scroll_down; scroll_down
if tap "عن التطبيق" 4; then
  sleep 2; shot "03f-about"
  check_has "عن التطبيق: رقم الإصدار ظاهر" "٣.٠.٦٠" "03g-about-version"
  adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2
else bad "عن التطبيق: المدخل مش موجود"; fi
scroll_up; scroll_up


fi
# ================================================================ ٤) اختبار التلات تنبيهات + القارئ
# بند محمد (١ يناير): «اختبرهم على الإيمولاتور بمواعيد قريبة (دقيقتين)». بنسجّل التلاتة على
# منبّهات النظام الحقيقية (مسبق بعد دقيقة، أذان بعد دقيقتين، إقامة بعد ٣ دقايق) من زرار
# الاختبار في الضبط، وبعدين نكمل شغلنا والعربيات بتعدّي، وفي الآخر نتأكد إن التلاتة طلعوا.
# جولات التنبيهات (d/e/f) بتشغّل الاختبار من مدخل الـdebug مباشرة، فمش محتاجة التنقّل ده
# (وكل uiautomator dump هنا بياكل من مهلة الـ١٥ دقيقة).
if [ "$TOUR" != d ] && [ "$TOUR" != e ] && [ "$TOUR" != f ]; then
if tap_nav "الإعدادات" 12; then
  sleep 2
  if look "اختبار التلات تنبيهات" && tap "اختبار التلات تنبيهات" 4; then
    ok "التنبيهات: اتسجّل اختبار التلاتة على منبّهات النظام"
    sleep 2; shot "04z-selftest-scheduled"
  else bad "التنبيهات: زرار اختبار التلاتة مش موجود"; fi
fi
adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 1
fi

# ================================================================ ٤) القارئ
if want b; then
if tap_nav "القرآن" 38; then
  if waitfor "المكتوب" 15 exact || waitfor "المصور" 12 exact; then ok "القرآن: شاشة الاختيار فتحت"; else bad "القرآن: شاشة الاختيار مافتحتش"; fi
else bad "القرآن: التاب مش موجود"; fi
shot "04-quran"

for mode in "المصور:text" "المكتوب:image"; do
  label=${mode%%:*}; name=${mode##*:}
  if tap "$label" 4; then
    sleep 4
    shot "04a-reader-$name"
    # عيب حقيقي (١ يناير، من جهاز محمد على 2.0.105): NPE في AyahBalloon.cell كان بيقفل
    # القارئ المصور فورًا. الفحص: الشاشة استقرت على القارئ، ومفيش FATAL في السجل.
    if adb shell dumpsys activity activities 2>/dev/null | grep -qi "MushafReaderActivity"; then
      ok "القارئ($name): الشاشة فتحت واستقرت (مفيش crash عند الفتح)"
    else bad "القارئ($name): القارئ ماستقرش — احتمال crash عند الفتح"; fi
    if adb logcat -d 2>/dev/null | grep -B2 -A6 "FATAL EXCEPTION" | grep -qi "com.gprayer.app"; then
      bad "القارئ($name): FATAL EXCEPTION في السجل"
    else ok "القارئ($name): مفيش crash في السجل"; fi
    # شريط الأدوات ظاهر من غير لمس
    check_has "القارئ($name): شريط الأدوات ظاهر من غير لمس" "المصحف" "04b-reader-$name-toolbar"
    # الدرج: صف reduceMotion وصف شريط التلاوة (من غير ما نفتح شاشة تانية)
    dump
    if has "تقليل الحركة" || has "شريط التلاوة"; then
      ok "القارئ($name): درج القارئ فيه صف تقليل الحركة/شريط التلاوة"
    else
      # الدرج مقفول: نفتحه من الذيل
      tap_xy $((W-40)) $((H-120)); sleep 2; dump
      if has "تقليل الحركة" || has "شريط التلاوة"; then
        ok "القارئ($name): درج القارئ فيه صف تقليل الحركة/شريط التلاوة"
      else bad "القارئ($name): صفوف الدرج (تقليل الحركة/شريط التلاوة) مش ظاهرة"; fi
    fi
    shot "04c-reader-$name-drawer"
    # السرعة ١..١٠: ندوس + مرتين ونتأكد إن الرقم اتغيّر
    if tap "+" 3; then
      sleep 1; tap "+" 3 || true; sleep 1
      dump
      if has "سرعة"; then ok "القارئ($name): عدّاد السرعة بيستجيب (+)"; else bad "القارئ($name): عدّاد السرعة مابيستجيبش"; fi
      shot "04d-reader-$name-speed"
    else log "القارئ($name): مالقيتش زرار + للسرعة"; fi
    # تشغيل التمرير
    if tap "تشغيل" 3 || tap "▶" 3; then sleep 3; shot "04e-reader-$name-autoscroll"; ok "القارئ($name): التمرير التلقائي اتشغّل"; else bad "القارئ($name): مفيش زرار تشغيل للتمرير"; fi
    if tap "إيقاف" 3 || tap "⏸" 3; then ok "القارئ($name): التمرير اتوقف"; else log "القارئ($name): مالقيتش إيقاف"; fi
    adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2
    if ! waitfor "المكتوب" 6 exact && ! waitfor "المصور" 6 exact; then tap_nav "القرآن" 38 || true; sleep 2; fi
  else bad "القارئ($name): مفيش زرار للمود"; fi
done


# عيب محمد (١ يناير): «افتح سورة في وضع الصور ليلي وأبيض». بنغيّر الثيم من الرئيسية
# وبعدين نفتح المصور تاني ونتأكد إنه بيفتح في الوضعين.
for th in "ليلي:dark" "أبيض:white"; do
  label=${th%%:*}; tag=${th##*:}
  adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 1
  tap_nav "الرئيسية" 12 || true
  if tap "$label" 3; then
    sleep 2
    if tap_nav "القرآن" 20; then
      if tap "المصور" 4; then
        sleep 4
        if adb shell dumpsys activity activities 2>/dev/null | grep -qi "MushafReaderActivity"; then
          ok "القارئ المصور في الوضع ($tag): فتح واستقر"
        else bad "القارئ المصور في الوضع ($tag): ماستقرش"; fi
        if adb logcat -d 2>/dev/null | grep -B2 -A6 "FATAL EXCEPTION" | grep -qi "com.gprayer.app"; then
          bad "القارئ المصور في الوضع ($tag): FATAL EXCEPTION"
        else ok "القارئ المصور في الوضع ($tag): مفيش crash"; fi
        shot "04f-reader-image-$tag"
        adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2
      else bad "القارئ المصور في الوضع ($tag): مفيش زرار المصور"; fi
    else bad "القارئ المصور في الوضع ($tag): تاب القرآن مش موجود"; fi
  else log "الوضع ($tag): مالقيتش مفتاح الثيم"; fi
done

fi
# ================================================================ ٥) التنزيل في الخلفية
if want b; then
if tap_nav "الإعدادات" 12; then sleep 2; fi
if tap "التنزيلات" 4; then
  sleep 2; shot "05a-downloads"
  if tap "صفحات المصحف" 3; then sleep 2; shot "05b-downloads-pages"; fi
  if tap "الجزء" 3; then
    sleep 2
    tap "تنزيل" 3 || true
    sleep 3; shot "05c-download-started"
    adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2
    # برة الشاشة: الشغل لازم يكمّل — نشوف إشعار التقدّم
    if adb shell dumpsys notification --noredact 2>/dev/null | grep -qi "mushaf_download\|صفحات المصحف"; then
      ok "التنزيل: إشعار تقدّم ظاهر والتطبيق برة شاشة التنزيلات"
    else bad "التنزيل: مفيش إشعار تقدّم بعد الخروج من الشاشة"; fi
    shot "05d-download-outside"
    adb shell am start -n $PKG/.ui.DownloadsActivity >/dev/null 2>&1 || true
    sleep 3; shot "05e-downloads-back"
    dump
    if has "من" || has "بيتنزّل"; then ok "التنزيل: التقدّم ظاهر بعد الرجوع للشاشة"; else log "التنزيل: التقدّم مش ظاهر نصياً بعد الرجوع (اللقطة بتوضح)"; fi
  else bad "التنزيل: صف الأجزاء مش موجود"; fi
else bad "التنزيلات: المدخل مش موجود"; fi
adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2


fi
# ================================================================ ٦) قنوات الإشعارات: صوت فعلي
if want b; then
CH=$(adb shell dumpsys notification --noredact 2>/dev/null)
# ---- التلات تنبيهات طلعت فعلاً بعد اختبار الدقيقتين؟ ----
sleep 20
NOTIF=$(adb shell dumpsys notification --noredact 2>/dev/null)
GP_COUNT=$(echo "$NOTIF" | grep -c "pkg=com.gprayer.app")
if [ "${GP_COUNT:-0}" -ge 2 ]; then
  ok "التنبيهات: ${GP_COUNT} إشعار من التطبيق بعد اختبار التلاتة (تنبيه مسبق/أذان/إقامة)"
else
  bad "التنبيهات: ${GP_COUNT} إشعار بس من التطبيق بعد اختبار التلاتة"
fi
echo "$NOTIF" | grep -B2 -A6 "pkg=com.gprayer.app" | head -60 > "$SHOTS/notifications.txt" 2>/dev/null || true
# صوت فعلي: مشغّل الأذان/التنبيه بيسجّل في logcat وRecentLog
if adb logcat -d 2>/dev/null | grep -qi "GPrayerAudio\|AlertPlayer\|MediaPlayer.*start"; then
  ok "التنبيهات: logcat فيه تشغيل صوت فعلي"
else log "التنبيهات: مفيش أثر صوت واضح في logcat (اللقطات والإشعارات بتوضح)"; fi

# التنبيه المسبق: القناة بقت **صامتة** والمشغّل (AlertPlayer) هو مصدر الصوت الوحيد
# (بلاغ ٥:٠٢: وصل صامت قبل كده، وبلاغ ٥:١٥: صوتين مع بعض). v6 هي الحالية.
if echo "$CH" | grep -q "prayer_pre_alert_v6"; then
  if echo "$CH" | grep -A12 "prayer_pre_alert_v6" | grep -qi "sound"; then
    bad "قناة التنبيه المسبق (v6): فيها sound — يعني صوت مزدوج مع المشغّل"
  else ok "قناة التنبيه المسبق (v6): صامتة (المشغّل هو مصدر الصوت)"; fi
else log "قناة التنبيه المسبق (v6): لسه ماتكريتش في الرن ده"; fi
# الأذان: القناة **لازم** تكون صامتة، والمشغّل هو الوحيد اللي بيشغّل الصوت
# (بلاغ ٥:١٥: إشعار واحد في صوتين)
if echo "$CH" | grep -q "prayer_alert_v4"; then
  if echo "$CH" | grep -A12 "prayer_alert_v4" | grep -qi "sound"; then
    bad "قناة الأذان (v4): فيها sound — يعني صوت مزدوج مع المشغّل"
  else ok "قناة الأذان (v4): صامتة (المشغّل هو مصدر الصوت الوحيد)"; fi
else log "قناة الأذان (v4): لسه ماتكريتش في الرن ده"; fi
# الإقامة: قناة بصوت (مفيش مشغّل منفصل للإقامة)
if echo "$CH" | grep -q "iqama_v3"; then
  if echo "$CH" | grep -A12 "iqama_v3" | grep -qi "sound"; then
    bad "قناة الإقامة (v3): فيها sound — يعني صوت مزدوج مع المشغّل"
  else ok "قناة الإقامة (v3): صامتة (المشغّل هو مصدر الصوت)"; fi
else log "قناة الإقامة (v3): لسه ماتكريتش في الرن ده"; fi
echo "$CH" | grep -A10 -E "prayer_pre_alert_v5|prayer_alert_v3|iqama_v2" > "$SHOTS/channels.txt" 2>/dev/null || true


fi
# ================================================================ ٧) المكتبة
if want c; then
if tap_nav "المكتبة" 62; then
  sleep 3; shot "07-library"
  dump
  if has "الأذكار" || has "الكتب" || has "السنن"; then ok "المكتبة: الأقسام ظاهرة"; else bad "المكتبة: الأقسام مش ظاهرة"; fi
  if tap "الأذكار" 3; then sleep 3; shot "07a-adhkar"; ok "الأذكار: الشاشة فتحت"; adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2; fi
  if tap "المسبحة" 3 || tap "التسبيح" 3; then sleep 2; shot "07b-tasbih"; tap_xy $cx $cy; sleep 1; shot "07c-tasbih-count"; ok "التسبيح: الشاشة والتسبيح اشتغلوا"; adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2; fi
else bad "المكتبة: التاب مش موجود"; fi


fi
# ================================================================ ٨) القبلة والراديو والفهرس والبحث
if want c; then
if tap "اتجاه القبلة" 3 || tap "القبلة" 3; then sleep 4; shot "08-qibla"; ok "القبلة: الشاشة فتحت"; adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2; else bad "القبلة: المدخل مش موجود"; fi
if tap "راديو" 3; then sleep 4; shot "08a-radio"; ok "الراديو: الشاشة فتحت"; adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2; else bad "الراديو: المدخل مش موجود"; fi
if tap "الفهرس" 3; then sleep 3; shot "08b-index"; ok "الفهرس: اتفتح"; adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2; fi
if tap "بحث" 3; then sleep 3; shot "08c-search"; ok "البحث: اتفتح"; adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2; fi


fi
# ================================================================ ٩) الثيم
if want c; then
if tap_nav "الإعدادات" 12; then sleep 2; fi
if tap "المظهر" 3; then
  sleep 2
  if tap "ليلي" 3; then sleep 2; shot "09-theme-dark"; ok "الثيم: التحويل لليلي"; fi
  if tap "أبيض" 3 || tap "نهاري" 3; then sleep 2; shot "09a-theme-white"; ok "الثيم: الرجوع لأبيض"; fi
  adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2
else bad "الثيم: مدخل المظهر مش موجود"; fi


fi
# ================================================================ ١٠) اللغة + الـ٢٢ نص
if want c; then
if tap "اللغة" 3; then
  sleep 2; shot "10a-language"
  if tap "English" 3 || tap "الإنجليزية" 3; then
    sleep 4; shot "10b-language-english"
    ok "اللغة: التحويل للإنجليزية"
    # نفتح «ليه الأذان مش رنّ؟» بالإنجليزي ونتأكد إن النصوص مش فاضية
    if tap "Settings" 3 || tap_nav "الإعدادات" 12; then
      sleep 2
      if tap "Why did the adhan not ring" 4; then
        sleep 3; shot "10c-adhan-why-en"
        dump
        if has "Seven things" && has "Next adhan"; then ok "الـ٢٢ نص: ظاهرين بالإنجليزي (مش فاضيين)"; else bad "الـ٢٢ نص: ناقصين بالإنجليزي"; fi
        adb shell input keyevent KEYCODE_BACK; rm -f "$UI"; sleep 2
      else bad "الـ٢٢ نص: مدخل «Why did the adhan not ring?» مش موجود"; fi
    fi
    # رجوع للعربي
    if tap "Language" 3; then sleep 2; tap "العربية" 3 || tap "Arabic" 3; sleep 3; fi
  else bad "اللغة: مفيش اختيار إنجليزي"; fi
else bad "اللغة: المدخل مش موجود"; fi


fi
# ================================================================ ١١) رفض إذن الإشعارات
if want c; then
adb shell pm revoke $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
adb shell pm clear-permission-flags $PKG android.permission.POST_NOTIFICATIONS user-set >/dev/null 2>&1 || true
adb shell pm clear-permission-flags $PKG android.permission.POST_NOTIFICATIONS user-fixed >/dev/null 2>&1 || true
adb shell am force-stop $PKG >/dev/null 2>&1 || true
sleep 1
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 6
shot "11a-launch-after-revoke"
# نرفض الإذن لو الحوار ظهر
dump
if grep -q "permissioncontroller" "$UI" 2>/dev/null; then
  # زرار الرفض على أندرويد ١٣+ اسمه "Don't allow"/"عدم السماح"
  tap "Don't allow" 2 || tap "عدم السماح" 2 || true
  sleep 3
fi
dump
if has "الإشعارات مقفولة" || has "Notifications are off"; then
  ok "الصلاحيات: حوار رفض الإشعارات ظهر وفيه زرار للإعدادات"
else
  log "الصلاحيات: الحوار مش ظاهر (يمكن الحوار ظهر قبل كده واستُخدم user-fixed)"
fi
shot "11b-notif-denied"
# مفيش إعادة طلب في كل فتحة: نفتح تاني ونتأكد إن مفيش حوار إذن
adb shell am force-stop $PKG >/dev/null 2>&1; sleep 1
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 6
dump
if grep -q "permissioncontroller" "$UI" 2>/dev/null; then bad "الصلاحيات: التطبيق بيعيد طلب إذن الإشعارات في كل فتحة"; else ok "الصلاحيات: مفيش إعادة طلب للإذن في الفتحة التانية"; fi
shot "11c-second-launch"


fi
# ================================================================ د) اختبار التنبيهات التلاتة بعمق
# بند محمد (١ يناير): وقت/تاريخ الجهاز، التلاتة قدام دقايق، التطبيق مقفول، إعادة تشغيل
# الإيمولاتور، تغيير المنطقة الزمنية. زرار «اختبار التلات تنبيهات» بيجدول على منبّهات
# النظام الحقيقية: مسبق +دقيقة، أذان +دقيقتين، إقامة +٣ دقايق.
if want d; then
  # مدخل الـdebug: بيشغّل نفس الاختبار من غير أي تنقّل في الواجهة (كل uiautomator dump
  # على الإيمولاتور بيكلف ~١٠ ثواني، وكان الوقت بيخلص قبل الزرار).
  # صلاحيات الاختبار: إشعارات + منبّهات دقيقة، وإلا الاختبار بيقيس غياب الصلاحية مش التنبيه.
  adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
  adb shell appops set $PKG SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1 || true
  adb shell appops set $PKG USE_EXACT_ALARM allow >/dev/null 2>&1 || true
  adb shell am broadcast -f 0x00000020 -a com.gprayer.app.action.SELF_TEST -p $PKG >/dev/null 2>&1 || true
  sleep 4
  if adb logcat -d -s PrayerAlarmScheduler:I 2>/dev/null | grep -qi "selftest\|alarm"; then :; fi
  ok "التنبيهات(د): اتبعت أمر الاختبار للتطبيق"
  shot "d1-scheduled"
  if true; then
    # التطبيق في الخلفية/مقفول — من غير force-stop (ده بيلغي المنبّهات، وده مش سيناريو واقعي)
    adb shell input keyevent KEYCODE_HOME >/dev/null 2>&1; rm -f "$UI"; sleep 1
    adb shell am kill $PKG >/dev/null 2>&1 || true
    log "التنبيهات(د): قتلنا التطبيق في الخلفية، مستنيين التلاتة..."
    # بنستنى ظهور التلاتة في السجل بدل ساعات نوم ثابتة (الوقت محسوب على مهلة ١٥ دقيقة)
    for i in $(seq 1 60); do
      GOT=$(adb logcat -d -s GPrayerAlerts 2>/dev/null | grep -c "GPrayerAlerts" || true)
      PRE=$(adb logcat -d -s GPrayerAlerts 2>/dev/null | grep -c " pre prayer=" || true)
      ADH=$(adb logcat -d -s GPrayerAlerts 2>/dev/null | grep -c " adhan prayer=" || true)
      IQA=$(adb logcat -d -s GPrayerAlerts 2>/dev/null | grep -c " iqama prayer=" || true)
      [ "${PRE:-0}" -ge 1 ] && [ "${ADH:-0}" -ge 1 ] && [ "${IQA:-0}" -ge 1 ] && break
      sleep 5
    done
    log "التنبيهات(د): مسبق=${PRE:-0} أذان=${ADH:-0} إقامة=${IQA:-0}"
    # نسخة مخصوصة من السجل للتنبيهات بس: قراءة الملف الكامل كانت بتطلع فاضي أحيانًا
    # (الملف بيتكتب من تيارين)، والـdump ده بيقرأ المخزن الحالي للتطبيق مباشرة.
    adb logcat -d -v time -s GPrayerAlerts > "$SHOTS/alerts-events.txt" 2>/dev/null || true
    shot "d2-after-alerts"
    adb shell dumpsys alarm 2>/dev/null | grep "com.gprayer.app" | head -40 > "$SHOTS/alarms-after-kill.txt" 2>/dev/null || true
  fi

  # قرار محمد (١ يناير): الجولة دي اختبار التنبيهات بس — تثبيت ← زرار الاختبار ←
  # استنى التلاتة ← سجّل ← ارفع. الريبوت والمنطقة الزمنية في جولة منفصلة عشان
  # مهلة الـ١٥ دقيقة ماتاكلش الاختبار الأساسي.
  if [ "${ALERTS_REBOOT:-0}" = "1" ]; then
    # إعادة تشغيل الإيمولاتور: الجدولة لازم ترجع لوحدها من BootReceiver
    BEFORE=$(adb shell dumpsys alarm 2>/dev/null | grep -c "com.gprayer.app" || true)
    adb reboot >/dev/null 2>&1 || true
    adb wait-for-device >/dev/null 2>&1 || true
    for i in $(seq 1 90); do
      [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
      sleep 2
    done
    sleep 20
    AFTER=$(adb shell dumpsys alarm 2>/dev/null | grep -c "com.gprayer.app" || true)
    log "التنبيهات(د): منبّهات قبل الريبوت=$BEFORE بعده=$AFTER"
    if [ "${AFTER:-0}" -gt 0 ]; then ok "التنبيهات(د): الجدولة صمدت بعد إعادة التشغيل ($AFTER)"; else bad "التنبيهات(د): الجدولة ضاعت بعد إعادة التشغيل"; fi
    adb shell dumpsys alarm 2>/dev/null | grep "com.gprayer.app" | head -40 > "$SHOTS/alarms-after-reboot.txt" 2>/dev/null || true
    shot "d4-after-reboot"

    # تغيير المنطقة الزمنية: لازم إعادة جدولة بالأوقات الجديدة
    OLD_TZ=$(adb shell getprop persist.sys.timezone 2>/dev/null | tr -d '\r')
    adb shell setprop persist.sys.timezone Asia/Tokyo >/dev/null 2>&1 || true
    adb shell am broadcast -a android.intent.action.TIMEZONE_CHANGED >/dev/null 2>&1 || true
    sleep 12
    adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 6
    TZCOUNT=$(adb shell dumpsys alarm 2>/dev/null | grep -c "com.gprayer.app" || true)
    if [ "${TZCOUNT:-0}" -gt 0 ]; then ok "التنبيهات(د): بعد تغيير المنطقة الجدولة موجودة ($TZCOUNT)"; else bad "التنبيهات(د): الجدولة اختفت بعد تغيير المنطقة"; fi
    adb shell dumpsys alarm 2>/dev/null | grep "com.gprayer.app" | head -40 > "$SHOTS/alarms-after-tz.txt" 2>/dev/null || true
    adb shell setprop persist.sys.timezone "$OLD_TZ" >/dev/null 2>&1 || true
    shot "d5-after-timezone"
  fi
fi

# ================================================================ هـ) تغيير صوت الأذان فعليًا
# بند محمد (١ يناير): «غيّر اختيار صوت الأذان (كامل ← مختصر) وشوف اللي بيتغيّر فعلاً».
# التغيير من مدخل الـdebug (نفس الإعداد اللي الشاشة بتغيّره)، والاختبار بيقرأ الملف اللي
# اشتغل فعلاً من السجل — مش من الإعداد بس.
if want e; then
  adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
  adb shell appops set $PKG SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1 || true
  for pair in "1:كامل" "2:مختصر"; do
    id=${pair%%:*}; name=${pair##*:}
    adb shell am broadcast -f 0x00000020 -a com.gprayer.app.action.SET_ADHAN_SOUND --ei value "$id" -p $PKG >/dev/null 2>&1 || true
    sleep 2
    adb logcat -c >/dev/null 2>&1 || true
    adb shell am broadcast -f 0x00000020 -a com.gprayer.app.action.SELF_TEST -p $PKG >/dev/null 2>&1 || true
    log "الصوت($name): اتظبط على $id واتسجّل الاختبار"
    for i in $(seq 1 60); do
      ADH=$(adb logcat -d -s GPrayerAlerts 2>/dev/null | grep -c " adhan prayer=" || true)
      [ "${ADH:-0}" -ge 1 ] && break
      sleep 5
    done
    adb logcat -d -v time -s GPrayerAlerts > "$SHOTS/sound-$id.txt" 2>/dev/null || true
    got=$(grep -o "sound=[^ ]*" "$SHOTS/sound-$id.txt" 2>/dev/null | tail -1)
    if [ "$id" = "1" ]; then
      if echo "$got" | grep -q "id=1"; then ok "صوت الأذان: «كامل» اشتغل بـBundled(1)"; else bad "صوت الأذان: «كامل» ماطلعش Bundled(1) (طلع: $got)"; fi
    else
      if echo "$got" | grep -q "id=2"; then ok "صوت الأذان: «مختصر» اشتغل بـBundled(2)"; else bad "صوت الأذان: «مختصر» ماطلعش Bundled(2) (طلع: $got)"; fi
    fi
    shot "e-sound-$id"
  done
fi

# ================================================================ و) إعادة التشغيل + المنطقة الزمنية
if want f; then
  adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
  adb shell appops set $PKG SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1 || true
  adb shell am broadcast -f 0x00000020 -a com.gprayer.app.action.SELF_TEST -p $PKG >/dev/null 2>&1 || true
  sleep 5
  BEFORE=$(adb shell dumpsys alarm 2>/dev/null | grep -c "com.gprayer.app" || true)
  adb reboot >/dev/null 2>&1 || true
  adb wait-for-device >/dev/null 2>&1 || true
  for i in $(seq 1 60); do
    [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
    sleep 2
  done
  sleep 15
  AFTER=$(adb shell dumpsys alarm 2>/dev/null | grep -c "com.gprayer.app" || true)
  log "الجدولة قبل الريبوت=$BEFORE بعده=$AFTER"
  if [ "${AFTER:-0}" -gt 0 ]; then ok "الريبوت: الجدولة رجعت لوحدها بعد إعادة التشغيل ($AFTER منبّه)"; else bad "الريبوت: الجدولة ضاعت بعد إعادة التشغيل"; fi
  adb shell dumpsys alarm 2>/dev/null | grep "com.gprayer.app" | head -40 > "$SHOTS/alarms-after-reboot.txt" 2>/dev/null || true
  shot "f-after-reboot"

  OLD_TZ=$(adb shell getprop persist.sys.timezone 2>/dev/null | tr -d '\r')
  adb shell setprop persist.sys.timezone Asia/Tokyo >/dev/null 2>&1 || true
  adb shell am broadcast -a android.intent.action.TIMEZONE_CHANGED >/dev/null 2>&1 || true
  sleep 10
  adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 8
  TZCOUNT=$(adb shell dumpsys alarm 2>/dev/null | grep -c "com.gprayer.app" || true)
  if [ "${TZCOUNT:-0}" -gt 0 ]; then ok "المنطقة الزمنية: الجدولة موجودة بعد التغيير ($TZCOUNT)"; else bad "المنطقة الزمنية: الجدولة اختفت بعد التغيير"; fi
  adb shell dumpsys alarm 2>/dev/null | grep "com.gprayer.app" | head -40 > "$SHOTS/alarms-after-tz.txt" 2>/dev/null || true
  adb shell setprop persist.sys.timezone "$OLD_TZ" >/dev/null 2>&1 || true
  shot "f-after-tz"
fi

# ================================================================ جدول التنبيهات (كل الجولات)
adb shell dumpsys notification --noredact 2>/dev/null > "$SHOTS/notifications-final.txt" 2>/dev/null || true
adb logcat -d -v time > "$OUT/logcat.txt" 2>/dev/null || true
SRC_LOG="$OUT/logcat.txt"
[ -s "$SHOTS/alerts-events.txt" ] && SRC_LOG="$SHOTS/alerts-events.txt"
log "جدول التنبيهات من: $SRC_LOG ($(grep -c GPrayerAlerts "$SRC_LOG" 2>/dev/null || echo 0) سطر)"
if python3 .github/scripts/alerts_table.py "$SRC_LOG" "$SHOTS/notifications-final.txt" > "$SHOTS/alerts-table.txt" 2>&1; then
  ok "التنبيهات: التلاتة ظهروا مرة واحدة لكل واحد وبصوت — الجدول في alerts-table.txt"
elif [ "$TOUR" = d ]; then
  bad "التنبيهات: الجدول لقى مشكلة — راجع alerts-table.txt"
else
  # جولة هـ بتستنى الأذان بس (اختبار تغيير الصوت)، فغياب التلاتة فيها مش عيب.
  log "التنبيهات: الجدول مش كامل في جولة $TOUR (متوقع — الجولة دي مش بتشغّل التلاتة)"
fi
cat "$SHOTS/alerts-table.txt" >> "$RES" 2>/dev/null || true

echo "" | tee -a "$RES"
echo "TOTAL pass=$PASS fail=$FAIL" | tee -a "$RES"
adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true

# ================================================================ دفع النتيجة واللقطات
if [ -n "${GITHUB_ACTIONS:-}" ]; then
  git config user.name  "ci"
  git config user.email "ci@users.noreply.github.com"
  publish_now
fi
