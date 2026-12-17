---
title: GPrayer :global free prayer android app
---

# GPrayer :global free prayer android app

مواقيت الصلاة والقرآن والأذكار — أوفلاين على أندرويد ٨+.
Prayer times, Quran and adhkar — offline, Android 8+.

- [سياسة الخصوصية · Privacy policy](privacy.md)
- [الدعم · Support](support.html)
- [المشروع على GitHub](https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app)
- [أحدث إصدار](https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app/releases)

## التحميل · Download

[<span id="dl-label">نزّل آخر نسخة · Download the latest version</span>](download/GPrayer-1.0.13.apk)
<p id="dl-meta"></p>

<script>
fetch('version.json', {cache: 'no-store'}).then(function (r) { return r.json(); }).then(function (v) {
  var a = document.getElementById('dl-label').parentNode;
  a.href = v.downloadUrl;
  document.getElementById('dl-meta').textContent =
    v.versionName + ' (vc' + v.versionCode + ')' + (v.size ? ' · ' + (Math.round(v.size / 104857.6) / 10) + ' MB' : '');
}).catch(function () {});
</script>
