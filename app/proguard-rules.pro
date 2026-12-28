# Adhan is plain Java; nothing reflective to keep.
-dontwarn java.time.**
-keep class com.batoulapps.adhan.** { *; }

# Never let resource ids be stripped: any reflective or dynamic lookup must still work.
-keepclassmembers class **.R$* {
    public static <fields>;
}
