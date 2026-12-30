# تسليم المسار (ب) — الأسطر المطلوبة في ملفاتي

المسار (ب) بيشتغل في ساندبوكس منفصل وبيسلّم patch + bundle. الملفات دي ملكي، فبتتطبق
**مع الباتش نفسه في كوميت واحد** — إضافتها قبل وصول الكلاسات بتكسر البناء.

## ١) سطور المانيفست (تُضاف مع الباتش)

```xml
<activity
    android:name=".ui.MemorizationActivity"
    android:exported="false"
    android:configChanges="orientation|screenSize|keyboardHidden" />

<activity
    android:name=".ui.HifzTestActivity"
    android:exported="false"
    android:configChanges="orientation|screenSize|keyboardHidden" />

<service
    android:name=".ui.CountdownTileService"
    android:exported="true"
    android:label="@string/hifz_tile_label"
    android:icon="@drawable/ic_notification"
    android:permission="android.permission.BIND_QUICK_SETTINGS_TILE">
    <intent-filter>
        <action android:name="android.service.quicksettings.action.QS_TILE" />
    </intent-filter>
</service>
```

## ٢) `notify/BootReceiver.kt` — سطر بعد إعادة التشغيل

```kotlin
com.gprayer.app.core.CountdownNotification.refresh(this)
```

## ٣) شريط التلاوة

القارئ بيستخدم `core/RecitationController` (يكتبه المسار ب) وممنوع أي `MediaPlayer` جديد
في شاشة القارئ. ده بيغطي التظليل والسرعة والتكرار.

## ٤) الخطوط

القرار: **Tajawal** للواجهة و**Amiri** للمصحف — زي الموجود. مفيش أصل خط جديد ومفيش زيادة حجم،
و`Fonts.kt` مبيتغيّرش.
