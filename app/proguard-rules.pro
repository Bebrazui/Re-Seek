# Keep WebView JS bridges
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep Shumei anti-fraud SDK
-keep class com.ishumei.** { *; }
-dontwarn com.ishumei.**

# Keep Shizuku IPC / AIDL
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**

# Keep JLaTeXMath
-keep class ru.noties.jlatexmath.** { *; }
-keep class org.scilab.forge.jlatexmath.** { *; }
-dontwarn org.scilab.forge.jlatexmath.**

# Keep OkHttp optional dependencies quiet
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Keep TensorFlow Lite (YAMNet)
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**
