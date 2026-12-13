# Aether GUI ProGuard / R8 rules.

# Keep the JNI bridge of the tun2socks engine; native code calls these entry points.
-keep class org.amnezia.awg.hevtunnel.** { *; }

# kotlinx-serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.aethergui.app.**$$serializer { *; }
-keepclassmembers class com.aethergui.app.** { *** Companion; }
-keepclasseswithmembers class com.aethergui.app.** { kotlinx.serialization.KSerializer serializer(...); }

# Keep crash reporting useful traces for native core invocation.
-keepattributes SourceFile,LineNumberTable
