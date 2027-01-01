# GPrayer

**تحميل آخر إصدار (لينك ثابت لا يتغير مع التحديثات):**

https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app/releases/latest/download/GPrayer-latest.apk

**Download the latest APK (permanent link, unchanged across updates):**

https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app/releases/latest/download/GPrayer-latest.apk

## صور من التطبيق

<p align="center">
  <img src="screenshots/00_library.png" width="165" alt="المكتبة">
  <img src="screenshots/01_prayer.png" width="165" alt="مواقيت الصلاة">
  <img src="screenshots/02_mushaf.png" width="165" alt="المصحف">
  <img src="screenshots/03_tools.png" width="165" alt="المكتبة">
  <img src="screenshots/04_qibla.png" width="165" alt="القبلة">
  <img src="screenshots/05_month.png" width="165" alt="التقويم">
  <img src="screenshots/06_settings.png" width="165" alt="الإعدادات">
  <img src="screenshots/07_zakat.png" width="165" alt="الزكاة">
  <img src="screenshots/08_topics.png" width="165" alt="المواضيع">
</p>

<p align="center">
  <img src="screenshots/library-all.png" width="300" alt="المكتبة: الكتب والأذكار والسنن والأدوات في مكان واحد">
</p>

المكتبة في 3.0.60: الكتب والأذكار والسنن والنوافل والأدوات كلها شبكة مربعات واحدة، ومعاها خطة الحفظ وباب الحج والعمرة.

تطبيق أندرويد لمواقيت الصلاة مع ويدجت، وقراءة القرآن، والسنن والصلوات. يعمل بالكامل بدون إنترنت بعد أول إعداد.
لا حساب، لا تسجيل دخول، لا جمع بيانات، ولا مكتبة مدفوعة.

## التشغيل

1. افتح مجلد المشروع في Android Studio (Hedgehog أو أحدث) واختر Open على `settings.gradle`.
2. أول مزامنة تنزّل مكتبة Adhan من Maven Central تلقائيًا.
3. شغّل `app` على جهاز أو محاكي أندرويد 8.0 (API 26) أو أحدث.

من سطر الأوامر:

```bash
./gradlew assembleDebug      # APK للتجربة
./gradlew assembleRelease    # APK مصغّر (R8 + إزالة موارد) وموقّع بمفتاح المشروع
```

مفتاح التوقيع الرسمي مع صاحبه فقط ومش موجود في الريبو. لو بتبني نسخة بنفسك، حطّ
بياناتك في `keystore.properties` (شوف `keystore.properties.example`).

## ما داخل التطبيق

- **ويدجت** مرسوم بالكامل على Canvas (لا Glance) بأربعة أشكال تتكيّف مع الحجم: 2×2، 4×2، 2×4، 4×4.
  دايرة تقدّم للوقت المتبقي، عدّاد تنازلي، التاريخ الهجري والميلادي، وقائمة الصلوات.
- **الشاشة الرئيسية**: الصلاة القادمة في دايرة تقدّم مع عدّاد تنازلي بالثانية، وقائمة اليوم كاملة.
- **الإعدادات**: الموقع (GPS أو إحداثيات يدوية)، عشر طرق حساب (الهيئة المصرية، أم القرى، رابطة العالم الإسلامي،
  كراتشي، ISNA، ديانت، دبي، الكويت، قطر، سنغافورة)، مذهب العصر (شافعي/حنفي)، قاعدة خطوط العرض العالية،
  تعديل التاريخ الهجري، صوت الأذان، الاهتزاز، إشعار كل صلاة، اللغة، والمظهر.
- **الأذان**: صوت إشعار النظام افتراضيًا، أو الأذان المرفق (CC0)، أو أي ملف صوتي من الجهاز.
  يُشغّل عبر خدمة أمامية مع زر إيقاف.
- **التقويم الشهري**: كل يوم من الشهر بمواقيته الخمس، وتُحسب السنة كاملة وتُخزّن محليًا.
- **القبلة**: بوصلة تستخدم حساس الدوران مع بديل تسارع + مغناطيسي.
- **القرآن الكريم**: النص الكامل (٦٢٦٦ آية، ١١٤ سورة) من Tanzil بترخيص CC BY، مع تنقل بالسور والأجزاء،
  تكبير/تصغير الخط، وعلامة آخر موضع وصل إليه القارئ.
- **السنن والصلوات**: النوافل (الرواتب، الفجر، الوتر، الضحى، التهجد، تحية المسجد، الاستخارة، سجود التلاوة)
  وصلوات المناسبات (العيد، الجنازة، الاستسقاء، الكسوف)، وتحت كل بند مصدره من الصحيحين والسنن.
- **اللغات**: عربي وإنجليزي، وتخطيط RTL كامل. الأرقام لاتينية في الجدولين.

## البنية

```
app/src/main/java/com/mawaqiti/prayer/
  core/      Prayer, CalcMethod, Prefs, TimesRepository (Adhan + تخزين سنة), HijriTable, Formats, Palette, Fonts
  notify/    PrayerAlarmScheduler, PrayerAlarmReceiver, BootReceiver, NotificationHelper, AdhanService
  widget/    PrayerWidgetProvider, WidgetRenderer (Canvas), WidgetScheduler
  ui/        MainActivity, SettingsActivity, MonthActivity, QiblaActivity, NextPrayerView, QiblaCompassView
```

- **الحساب**: Adhan 1.2.1 (MIT) لكل المواقيت والقبلة، مع تثبيت المنطقة الزمنية أثناء الحساب.
- **الهجري**: جدول أم القرى (1400–1500هـ) مُولّد مسبقًا ومضمّن كبتات، فيعمل على أندرويد 5 بدون java.time.
- **التخزين**: SharedPreferences فقط. مواقيت السنة تُحسب مرة وتُخزن، وتُعاد الحسابة عند تغيير الموقع أو طريقة الحساب.
- **الجدولة**: AlarmManager لكل صلاة (٣ أيام قادمة)، ويُعاد بناؤها بعد الإقلاع وتغيير الوقت أو المنطقة الزمنية.
- **الويدجت**: يُحدَّث كل دقيقة عبر AlarmManager، ويتوقف تمامًا عند إزالة آخر ويدجت.

## المرخّصات

كل المكتبات والأصول مجانية ومفتوحة: انظر `ATTRIBUTION.md`.

## الدعم

صفحة الدعم: https://mohamedtayep.github.io/GPrayer-global-free-prayer-android-app/support.html

## المحتوى داخل التطبيق (نسخة المكتبة)

| الملف | المحتوى | الحجم داخل الـAPK |
|---|---|---|
| `assets/content/hadith_bukhari.xz` … `hadith_ibnmajah.xz` | البخاري ٧٥٨٠، مسلم ٧٣٦٠، أبو داود ٥٢٧٢، الترمذي ٣٩٢٤، النسائي ٥٦٧٩، ابن ماجه ٤٣٣٨ = **٣٤٬١٥٣ حديث** | ٣٫٢ ميجا |
| `assets/content/hadith_meta.txt` | أسماء الكتب والأبواب العربية ونطاق أرقام كل باب | ١٧ ك.ب |
| `assets/content/adhkar.xz` | حصن المسلم: ١٣٢ بابًا، ٢٦٧ ذكرًا مع عدد التكرار | ١٨ ك.ب |
| `assets/content/cities.xz` | ٦٬٤٦٣ مدينة (كل مدن مصر + مدن العالم فوق ١٠٠ ألف) لتحديد اسم المدينة أوفلاين | ١١٥ ك.ب |

النص محفوظ بـ XZ ويُفكّ عند الطلب: كل باب يُقرأ لوحده، فالتطبيق لا يحمّل ٣٤ ألف حديث في الذاكرة مرة واحدة.

## الواجهة

- **شريط سفلي ثابت** بأربع تابات: المواقيت / القرآن / المكتبة / الضبط. ثابت تحت في كل الشاشات ولا يتحرك مع السكرول (ما عدا قارئ المصحف، اللي بيفضل صفحة كاملة).
- **المكتبة**: كلها كروت متجمّعة في أقسام بعناوين — الكتب (البخاري، مسلم، السنن الأربعة)، الأذكار (صباح ومساء، حصن المسلم)، السنن والنوافل، والأدوات.
- **ثيمين بس** في الإعدادات: أبيض وداكن، بمعاينة قبل التطبيق؛ كل الشاشات والويدجت بيتبعوا نفس التوكنز.
- **أربعة ويدجت** بتصاميم وأحجام مختلفة: مزخرف ٤×٤، هندسي ٤×٢، مختصر ٢×٢، شريط ٤×١.

## الأذان

ثلاثة تسجيلات مفتوحة الترخيص (CC0 / ملك عام / CC BY 3.0)، مطبَّعة على نفس المستوى (‎-10 LUFS، ذروة ‎-1 dBFS)، mono 64 kbps.
بيشتغل على `AudioAttributes.USAGE_ALARM` و`STREAM_ALARM` بأقصى صوت للقناة، مع طلب audio focus، وقناة إشعارات بأهمية `IMPORTANCE_MAX` و full-screen intent.

## Privacy / الخصوصية

كل حاجة أوفلاين. التطبيق بيعمل طلب شبكة واحد بس: `GET` لملف الإصدار بتاعنا (`version.json` في جذر الريبو) عشان يعرف لو فيه تحديث — مرة كل ٧ أيام أو لما المستخدم يدوس «تحقق من التحديث». مفيش أي بيانات بتتبعت ومفيش تحليلات. التفاصيل في [PRIVACY.md](PRIVACY.md).

The app is fully offline. It makes a single network request: a `GET` for our own `version.json` (repo root) to see whether a newer release exists — at most once a week, or when the user taps "Check for updates". Nothing is sent, no analytics. See [PRIVACY.md](PRIVACY.md).

## المصادر والتراخيص

- **صفحات المصحف**: مجمع الملك فهد لطباعة المصحف الشريف بالمدينة المنورة — الصور من نسخة `SakinaDevGroup/mushaf-tajweed-cdn` كما هي بدون تعديل.
- **نص القرآن**: مشروع تزيل — [tanzil.net](https://tanzil.net) — مستخدم وفق شروط ترخيص تزيل. سطر الحقوق مش بيتعرض في شاشة القراءة؛ الترخيص مذكور في «عن التطبيق ← التراخيص الكاملة» وهنا.
- **أيقونة التطبيق**: خاتم النبي ﷺ — ويكيميديا كومنز، `File:Muhammad Seal.svg` — ملكية عامة (Public domain).
- **Adhan** — MIT. **خطوط** Tajawal / Amiri / Scheherazade — SIL OFL 1.1. **تسجيلات الأذان** — CC0 / ملك عام / CC BY 3.0.
- **التلاوات الصوتية**: Islamic Network — [cdn.islamic.network](https://cdn.islamic.network) — خدمة مجانية مفتوحة، بدون نص ترخيص منشور. ملف لكل آية، فالتحميل والتزامن مع المكتوب دقيق (مش تقديري). التنزيل الافتراضي سورة-سورة؛ المصحف كامل ≈٧٦٠ ميجا بجودة ٦٤kbps.
