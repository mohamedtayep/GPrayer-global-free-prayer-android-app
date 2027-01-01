# GPrayer — قواعد R8. المشروع مابيستخدمش أي مكتبة JSON بالـreflection (كله org.json)،
# فالاحتياجات الحقيقية هنا: كلاسات بتتبني بالاسم من المانيفست/الريسورس، والـenums اللي
# بتتقري بالاسم (Prayer.fromKey)، وأي كلاس بيتفتح من الـXML.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# نقاط دخول أندرويد (مانيفست + الريسيفرات + الخدمات + الـView اللي في الـXML)
-keep class com.gprayer.app.MawaqitiApp { *; }
-keep class com.gprayer.app.ui.** extends android.app.Activity { *; }
-keep class com.gprayer.app.ui.** extends android.app.Service { *; }
-keep class com.gprayer.app.ui.** extends android.view.View { *; }
-keep class com.gprayer.app.notify.** extends android.content.BroadcastReceiver { *; }
-keep class com.gprayer.app.notify.** extends android.app.Service { *; }
-keep class com.gprayer.app.notify.** extends androidx.work.** { *; }
-keep class com.gprayer.app.radio.** extends android.app.Service { *; }
-keep class * extends androidx.work.ListenableWorker { *; }
-keep class * extends android.appwidget.AppWidgetProvider { *; }
-keep class * extends android.service.quicksettings.TileService { *; }
-keep class * extends android.content.ContentProvider { *; }
-keep class * extends android.app.job.JobService { *; }

# enums بتتقري بالاسم (Prayer.fromKey, PrayerMode, AdhanSound...)
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    public static ** fromKey(java.lang.String);
}

# الويدجت بتتبني بالاسم من appwidget-provider XML
-keep class com.gprayer.app.widget.** { *; }

# مكتبات androidx اللي بتستخدم reflection داخليًا
-keep class androidx.work.** { *; }
-keep class androidx.lifecycle.** { *; }
-dontwarn androidx.**
-dontwarn org.slf4j.**

# رسائل الـstack traces تفضل مقروءة
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
