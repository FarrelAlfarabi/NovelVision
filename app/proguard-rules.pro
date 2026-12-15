# kotlinx.serialization (used in :core for API responses)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.novelvision.core.**$$serializer { *; }
-keepclassmembers class com.novelvision.core.** { *** Companion; }
-keepclasseswithmembers class com.novelvision.core.** { kotlinx.serialization.KSerializer serializer(...); }
# jsoup optional dependency
-dontwarn org.jspecify.annotations.**
-dontwarn com.google.re2j.**
# OkHttp
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
