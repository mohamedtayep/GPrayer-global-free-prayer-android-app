---
title: الخصوصية · Privacy
---

# الخصوصية · Privacy

آخر تحديث: ١٧ ديسمبر ٢٠٢٦ · Last updated: 17 December 2026

## بالعربي

«العائد» (GPrayer) تطبيق مواقيت صلاة وقرآن وأذكار. مفيش حساب، مفيش تسجيل دخول، مفيش إعلانات، مفيش أدوات تتبّع أو تحليل، ومفيش بيانات عنك بتتجمع عندنا — إحنا مفيش عندنا سيرفر بنخزّن فيه حاجة.

**اللي بيفضل على جهازك:** إحداثيات موقعك واسم المدينة، إعداداتك (طريقة الحساب، الأذان، الثيم)، العلامات، خطة الختمة، آخر آية وقفت عندها، وتفضيلات القارئ والراديو. كل ده متخزن على جهازك بس، ومش بيتبعت لحد، وبيتمسح لما تمسح بيانات التطبيق أو تشيله.

**الصلاحيات وليه:**
- الموقع: عشان نحسب المواقيت واتجاه القبلة على الجهاز نفسه.
- الإشعارات والمنبهات الدقيقة: عشان الأذان والتنبيهات.
- الإنترنت: عشان الاتصالات اللي تحت دي بس.
- تثبيت التطبيقات (REQUEST_INSTALL_PACKAGES): عشان التحديث اللي إنت بتوافق عليه بنفسك.

**اتصالات الشبكة، كلها بالتفصيل:**
1. **فحص التحديث** — طلب GET لملف الإصدار بتاعنا على GitHub (`raw.githubusercontent.com/mohamedtayep/GPrayer-global-free-prayer-android-app`). بيحصل مرة واحدة كل أسبوع كحد أقصى أول ما تفتح التطبيق، أو لما تدوس «تحقق من التحديث». الطلب مابيبعتش أي حاجة عنك؛ GitHub بتشوف عنوان IP زي أي زيارة موقع.
2. **تنزيل التحديث** — لو دوست «تحديث»، التطبيق بينزّل ملف APK من صفحة إصدارات المشروع على GitHub، وبيسلّمه لمثبّت أندرويد الرسمي اللي بيطلب موافقتك. مفيش تثبيت من غير موافقتك.
3. **تلاوات القرآن** — لما تشغّل آية، التطبيق بيطلب ملف الصوت من `cdn.islamic.network` (خدمة الصوت بتاعة quran.com)، وبيحفظه على جهازك عشان يشتغل أوفلاين بعد كده.
4. **الراديو** — لو شغّلت راديو، التطبيق بيتصل بمصدر البث: `radiojar.com` أو `qurango.net` أو `radioca.st`. بعض المصادر دي بتبث على HTTP غير مشفّر، وده اختيارهم هما.
5. **اسم المدينة** — لما تحدّد موقعك، أندرويد بيستخدم خدمة تحديد المواقع الجغرافية من جوجل لتحويل الإحداثيات لاسم مدينة (زي «القاهرة»). يعني الإحداثيات بتروح لجوجل في اللحظة دي بس، من خلال نظام أندرويد نفسه. لو مفيش إنترنت، التطبيق بيكمّل عادي من غير اسم المدينة.

**اللي مابنعملهوش:** مابنبيعش ولا بنشارك أي بيانات، مفيش معرّفات إعلانية، مفيش تتبّع للاستخدام، ومفيش وصول لملفاتك أو صورك أو جهات اتصالك.

**الأطفال:** التطبيق مناسب لكل الأعمار ومش بيجمع أي بيانات من حد.

**تغييرات:** لو إصدار جديد زوّد أي اتصال شبكة جديد، الصفحة دي هتتحدّث قبل نشر الإصدار ده.

**للتواصل:** صفحة الدعم — https://mohamedtayep.github.io/GPrayer-global-free-prayer-android-app/support.html

## English

«العائد» (GPrayer) is a prayer times, Quran and adhkar app. There is no account, no sign-in, no ads, no analytics or tracking, and no data about you is collected by us — we do not run a server that stores anything.

**What stays on your device:** your location coordinates and city name, your settings (calculation method, adhan, theme), bookmarks, khatma plan, the last verse you were reading, and your reciter and radio preferences. All of it is stored only on your device, never uploaded, and it is removed when you clear the app's data or uninstall it.

**Permissions and why:**
- Location: to compute prayer times and the qibla direction on the device itself.
- Notifications and exact alarms: for the adhan and reminders.
- Internet: only for the connections listed below.
- Install packages (REQUEST_INSTALL_PACKAGES): only for an update you approve yourself.

**Network connections, in full:**
1. **Update check** — a GET request to our version file on GitHub (`raw.githubusercontent.com/mohamedtayep/GPrayer-global-free-prayer-android-app`). It runs at most once a week when you open the app, or when you tap "Check for updates". The request sends nothing about you; GitHub sees your IP address, as with any website visit.
2. **Update download** — if you tap "Update", the app downloads an APK from the project's GitHub releases page and hands it to Android's own installer, which asks for your approval. Nothing is installed without you agreeing.
3. **Quran recitations** — when you play a verse, the app requests the audio file from `cdn.islamic.network` (the quran.com audio service) and keeps it on your device so it plays offline afterwards.
4. **Radio** — if you play a radio station, the app connects to that station's stream host: `radiojar.com`, `qurango.net` or `radioca.st`. Some of those hosts stream over plain HTTP; that is their choice, not something the app can change.
5. **City name** — when you set your location, Android uses Google's geocoding service to turn coordinates into a city name (for example "Cairo"). That means the coordinates go to Google at that moment, through Android itself. Without a connection, the app carries on without a city name.

**What we never do:** we do not sell or share data, there are no advertising identifiers, no usage tracking, and no access to your files, photos or contacts.

**Children:** the app is suitable for all ages and collects no data from anyone.

**Changes:** if a future version adds a new network connection, this page will be updated before that version is published.

**Contact:** the support page — https://mohamedtayep.github.io/GPrayer-global-free-prayer-android-app/support.html
