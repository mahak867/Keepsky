# kotlinx.serialization keeps its own rules in the library. Saved files and server answers use generated serializers
# only, so nothing here needs reflection.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# What the sky page calls by name (platform/SkyWeb.kt).
-keepclassmembers class app.keepsky.platform.SkyWeb$Bridge { @android.webkit.JavascriptInterface <methods>; }
