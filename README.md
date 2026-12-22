# GPrayer :global free prayer android app

مواقيت الصلاة والمصحف والأذكار والقبلة — كل شيء يعمل على الجهاز بلا إنترنت.

Prayer times, the mushaf, adhkar and qibla — everything runs on the device, offline.

**تحميل · Download:** https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app/releases/latest

## التطبيق · The app

**بالعربي:** GPrayer رفيق الصلاة اليومي، ويعمل بالكامل على الجهاز بلا إنترنت. يحسب المواقيت لموقعك بطريقة الهيئة المصرية العامة للمساحة، مع تعديل يدوي بالدقائق لكل صلاة، وأذان كامل أو تنبيه صامت لكل صلاة على حدة. وفيه المصحف كاملًا بقراءة الصفحة والتكبير وعلامات الحفظ، وخطة ختمة تتابع وردك يومًا بيوم، وخطة حفظ مع اختبار ذاتي يخفي الكلمات لتختبر نفسك. ومعها القبلة بالبوصلة، والمسبحة، ومكتبة أذكار وأدعية ورقية وأحاديث وأسماء الله الحسنى، وجدول الشهر وإمساكية رمضان. الواجهة عربية وتعمل بـ٢٢ لغة، وترجمة القرآن متاحة بـ٢٢ لغة كلها على الجهاز، ومكتبة الحديث ستة كتب كاملة (البخاري ومسلم والسنن الأربعة) بأكثر من ٣٤ ألف حديث، والمواقيت تُحسب على الجهاز.

**In English:** GPrayer is a daily prayer companion that runs entirely on the device, with no connection needed. It works out the prayer times for your location with the Egyptian General Survey Authority method, lets you adjust each prayer by minutes, and gives a full adhan or a silent notice for every prayer separately. It carries the complete mushaf with page reading, zoom and memorisation marks, a khatma plan that follows your daily portion, and a memorisation plan with a self-test that hides words as you recite. Alongside them: a qibla compass, a tasbih counter, a library of adhkar, duas, ruqya, hadith collections and the 99 names, the month table and the Ramadan imsakiyya. The interface is Arabic and runs in 22 languages, the Quran is translated into 22 languages, all on the device, the hadith library holds six complete collections (Bukhari, Muslim and the four Sunan) with more than 34,000 hadiths, and the times are computed on the device.

## الشاشات · Screenshots

<p align="center">
  <img src="screenshots/01_prayer.png" width="200" alt="مواقيت الصلاة">
  <img src="screenshots/02_prayer_dark.png" width="200" alt="المواقيت في الثيم الغامق">
  <img src="screenshots/03_mushaf.png" width="200" alt="صفحة المصحف">
  <img src="screenshots/04_mushaf_dark.png" width="200" alt="المصحف في الثيم الغامق">
  <img src="screenshots/05_adhkar.png" width="200" alt="أذكار الصباح والمساء">
  <img src="screenshots/06_reader_panel.png" width="200" alt="لوحة المصحف">
  <img src="screenshots/07_qibla.png" width="200" alt="اتجاه القبلة">
  <img src="screenshots/08_radio.png" width="200" alt="الإذاعة">
  <img src="screenshots/09_settings.png" width="200" alt="الضبط">
  <img src="screenshots/10_reading_sheet.png" width="200" alt="إعدادات القراءة">
</p>

لقطات من التطبيق نفسه: المواقيت · المصحف (فاتح وغامق) · الأذكار · لوحة المصحف · القبلة · الإذاعة · الضبط · إعدادات القراءة.

## مصادر البيانات والتراخيص · Data sources and licences

كل مكتبة وأصل في التطبيق مجاني ومفتوح الترخيص. التفاصيل الكاملة في [ATTRIBUTION.md](ATTRIBUTION.md).

- **المواقيت والقبلة:** تُحسب على الجهاز بمكتبة Adhan Java (MIT) بطريقة الهيئة المصرية العامة للمساحة.
- **نص القرآن:** Tanzil Quran Text، النسخة البسيطة 1.1 — رخصة CC BY 3.0.
- **المصحف:** صفحات مصحف المدينة بخط المصحف، تُقرأ من ملفات الصور داخل التطبيق بلا إنترنت.
- **الحديث:** ستة كتب (البخاري، مسلم، أبو داود، الترمذي، النسائي، ابن ماجه) — النص العربي فقط، من `fawazahmed0/hadith-api` المخصص للملكية العامة (The Unlicense).
- **الأذكار:** حصن المسلم — 132 بابًا و267 ذكرًا، من موقع الكتاب.
- **أسماء المدن للترميز العكسي دون إنترنت:** GeoNames `cities15000` — CC BY 4.0.
- **الأذان:** تسجيل «The Adhan — Muslim Call of Prayer» لمؤذن عاقب عزيز — CC0 1.0.
- **الخطوط:** Tajawal وAmiri وScheherazade New — SIL Open Font License 1.1.
- **صورة الخلفية:** المسجد الأقصى، تصوير Godot13 — CC BY-SA 4.0 عبر ويكيميديا كومنز.

## كيف تبني · How to build

```bash
# نسخة كاملة
./gradlew assembleRelease

# نسخة معمارية واحدة (arm64-v8a) — أصغر حجمًا
./gradlew assembleRelease -PabiOnly=arm64-v8a
```

- المتطلبات: JDK 17، Android SDK مع build-tools 35 وplatform 35.
- التوقيع: ضع `keystore.properties` في جذر المشروع (غير مُتتبَّع في git):
  `storeFile` و`storePassword` و`keyAlias` و`keyPassword`.
- `minSdk 26` (أندرويد 8) · `targetSdk 35` · `compileSdk 35`.

## الإصدار الحالي · Current version

- **1.0.45** — versionCode 49.
- ملف التثبيت على صفحة الإصدارات: [Releases](https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app/releases/latest).

## الاختبارات · Tests

الاختبارات تعمل على GitHub Actions مع كل push: `./gradlew testDebugUnitTest` (Robolectric). الوركفلو في `.github/workflows/tests.yml`.

## الخصوصية · Privacy

[privacy.md](privacy.md) — التطبيق لا يجمع بيانات ولا يطلب حسابًا.
