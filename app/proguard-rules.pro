# Adhan is plain Java; nothing reflective to keep.
-dontwarn java.time.**
-keep class com.batoulapps.adhan.** { *; }

# Never let resource ids be stripped: any reflective or dynamic lookup must still work.
-keepclassmembers class **.R$* {
    public static <fields>;
}

# Our own classes stay: the widget providers, the receivers and the JSON readers are reached by
# name from the manifest and from strings, and a minified build must not rename them away.
-keep class com.gprayer.app.** { *; }
-keepclassmembers class com.gprayer.app.** { *; }
