# مساران متوازيان — خريطة الملفات وقواعد الدمج

الهدف: مسار (أ) عندي للقارئ، ومسار (ب) لوكيل تاني للحفظ/الختمة/العد التنازلي.
القاعدة الحاكمة: **ملف واحد ما بيتعدلش من الاتنين**، وأي واجهة مشتركة بتتكتب عندي الأول
وبعدها بس يبدأ (ب) يستخدمها.

## المسار (أ) — القارئ (ملكي)

| الملف | الدور |
|---|---|
| `ui/QuranReaderActivity.kt` | شاشة القارئ: الأوضاع، الانتقال بينها، شريط التلاوة (مضيف) |
| `ui/QuranModeActivity.kt` | اختيار الوضع (أفقي / رأسي / تجويد) |
| `ui/QuranActivity.kt`, `ui/QuranIndexActivity.kt` | مدخل القرآن والفهرس |
| `ui/reader/VerticalReaderView.kt` *(جديد)* | RecyclerView متصل + تبليط/رسم مخزّن |
| `ui/reader/AutoScroller.kt` *(جديد)* | التمرير التلقائي ١–١٠ وربطه بالموضع |
| `core/QuranDisplay.kt`, `core/QuranPages.kt`, `core/QuranMeta.kt` | رسم النص والصفحات |
| `core/TajweedRepository.kt`, `core/TajweedSpans.kt` *(جديد)* | بيانات التجويد وتلوين الأحكام |
| `core/RecitationController.kt` *(جديد، واجهة مشتركة)* | تشغيل/إيقاف/موضع/مقطع/تكرار — الواجهة اللي (ب) يستخدمها |
| `core/ReadingPosition.kt` *(جديد، واجهة مشتركة)* | آخر موضع قراءة + موضع الآية، مصدر واحد للحقيقة |
| `core/Prefs.kt`, `core/QuranAudio.kt` | تفضيلات ومشغل الصوت |
| `AndroidManifest.xml`, `app/build.gradle` | صلاحيات واعتماديات — **ملكي وحدي** |
| `res/values/strings_reader.xml`, `res/values-en/strings_reader.xml` | نصوص القارئ |

## المسار (ب) — الحفظ والختمة والعد التنازلي (وكيل تاني)

| الملف | الدور |
|---|---|
| `core/Memorization.kt` *(جديد)* | إخفاء تدريجي، تكرار موزّع، تقدم الحفظ |
| `ui/MemorizationActivity.kt`, `ui/HifzTestActivity.kt` *(جديد)* | واجهة الحفظ والاختبار الذاتي |
| `ui/RecitationBarView.kt` *(جديد)* | شريط التلاوة جوه القارئ (بيتحقن في شاشتي عبر واجهة) |
| `core/KhatmaScheduler.kt`, `ui/KhatmaActivity.kt`, `notify/KhatmaReceiver.kt` | الختمة كنظام |
| `core/CountdownNotification.kt`, `ui/CountdownTileService.kt` *(جديد)* | العد التنازلي على القفل + QS tile |
| `core/HifzPrefs.kt` *(جديد)* | تفضيلات المسار (ب) — **ممنوع يلمس `Prefs.kt`** |
| `res/values/strings_hifz.xml`, `res/values-en/strings_hifz.xml` | نصوص المسار (ب) |

## نقاط الدمج (بتتكتب مرة واحدة، عندي، قبل ما (ب) يبدأ)

1. **`core/ReadingPosition.kt`**: `fun lastPage(context): Int` / `fun savePage(context, page)` /
   `fun lastAyah(context): String?` / `fun saveAyah(context, ref)`. القارئ والختمة والحفظ كلهم بيقروا من هنا.
2. **`core/RecitationController.kt`**: واجهة مجردة: `play(ayahRef)`, `pause()`, `setSpeed(1f..1.75f)`,
   `setSegment(from, to)`, `setRepeat(count, gapMs)`, `state: State`. (ب) بيبني الشريط عليها،
   وأنا بضيف الشريط في شاشة القارئ بنداء واحد.
3. **تسجيل في المانيفست**: (ب) يبعتلي الأسطر، وأنا بضيفها (أو بضيف صلاحية/خدمة).
4. **النصوص**: كل مسار في ملف strings خاص بيه، عشان مفيش تعارض في نفس الملف.
5. **الاختبارات**: كل مسار في كلاس اختبار باسمه (`ReaderModesTest`, `HifzTest`...) — مفيش ملف اختبار مشترك.

## قواعد صارمة

- أي ملف مش في جدول مساره = **ممنوع** على صاحبه؛ التغيير بيتبعت لصاحب الملف.
- `Prefs.kt` و`AndroidManifest.xml` و`app/build.gradle` و`activity_main.xml`: ملكي وحدي.
- أي واجهة جديدة محتاجة الطرف التاني: تتكتب عندي الأول، وتتسجل هنا قبل الاستخدام.
- أي تعارض: الملف لصاحبه، والتاني يبعت patch مش commit.
