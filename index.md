---
title: "GPrayer :global free prayer android app"
---

<style>
.hero-wrap { text-align: center; margin: 26px 0 10px; }
a.hero {
  display: inline-block; background: #0b6b3a; color: #ffffff !important;
  font-size: 22px; font-weight: 700; padding: 18px 34px; border-radius: 14px;
  text-decoration: none !important; box-shadow: 0 4px 14px rgba(0,0,0,.18); line-height: 1.45;
}
a.hero:hover { background: #095a31; }
.hero-sub { text-align: center; font-size: 15px; color: #444; margin: 10px 0 4px; }
.hero-stable { text-align: center; font-size: 13px; color: #666; margin: 4px 0; word-break: break-all; }
.hero-stable:last-of-type { margin-bottom: 26px; }
.gallery { display: grid; grid-template-columns: repeat(3, 1fr); gap: 12px; margin: 18px 0 8px; }
.gallery img { width: 100%; height: auto; border-radius: 10px; border: 1px solid #dddddd; }
@media (max-width: 640px) {
  .gallery { grid-template-columns: repeat(2, 1fr); gap: 8px; }
  a.hero { font-size: 19px; padding: 16px 22px; width: 86%; box-sizing: border-box; }
}
</style>

# GPrayer :global free prayer android app

<p dir="rtl">مواقيت الصلاة والقرآن والأذكار، تعمل أوفلاين على أندرويد ٨ وأحدث.</p>

<p dir="ltr">Prayer times, Quran and adhkar. Works offline on Android 8 and later.</p>

<div class="hero-wrap">
  <a class="hero" href="https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app/releases/latest/download/GPrayer-latest.apk">⬇︎ تحميل آخر إصدار<br><span style="font-size:15px;font-weight:400">Download the latest APK</span></a>
</div>

<p class="hero-sub" id="dl-meta">آخر إصدار</p>
<p class="hero-stable" dir="rtl">لينك ثابت لا يتغير مع التحديثات:</p>
<p class="hero-stable" dir="ltr">Permanent link, unchanged across updates:</p>
<p class="hero-stable" dir="ltr"><a href="https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app/releases/latest/download/GPrayer-latest.apk">github.com/mohamedtayep/GPrayer-global-free-prayer-android-app/releases/latest/download/GPrayer-latest.apk</a></p>

## صور من التطبيق · Screenshots

<div class="gallery">
  <img src="screenshots/01_prayer.png" alt="مواقيت الصلاة">
  <img src="screenshots/02_prayer_dark.png" alt="المواقيت في الثيم الغامق">
  <img src="screenshots/03_mushaf.png" alt="صفحة المصحف">
  <img src="screenshots/04_mushaf_dark.png" alt="المصحف في الثيم الغامق">
  <img src="screenshots/05_adhkar.png" alt="أذكار الصباح والمساء">
  <img src="screenshots/06_reader_panel.png" alt="لوحة المصحف">
  <img src="screenshots/07_qibla.png" alt="اتجاه القبلة">
  <img src="screenshots/08_radio.png" alt="الإذاعة">
  <img src="screenshots/09_settings.png" alt="الضبط">
  <img src="screenshots/10_reading_sheet.png" alt="إعدادات القراءة">
</div>

## التحميل · Download

- [أحدث إصدار — لينك ثابت · Latest (permanent link)](https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app/releases/latest/download/GPrayer-latest.apk)
- [نسخة مرآة على الموقع · Site mirror](download/GPrayer-latest.apk)
- [نسخة مرقّمة 1.0.25 · Versioned file](download/GPrayer-1.0.25.apk)
- [بيانات آخر إصدار · version.json](version.json)

- [سياسة الخصوصية · Privacy policy](privacy.md)
- [الدعم · Support](support.html)
- [المشروع على GitHub](https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app)
- [كل الإصدارات](https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app/releases)

<script>
fetch('version.json', {cache: 'no-store'}).then(function (r) { return r.json(); }).then(function (v) {
  document.getElementById('dl-meta').textContent =
    'آخر إصدار: ' + v.versionName + ' (vc' + v.versionCode + ')' +
    (v.size ? ' · ' + (Math.round(v.size / 104857.6) / 10) + ' MB' : '');
}).catch(function () {});
</script>
