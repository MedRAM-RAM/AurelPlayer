# Jellyfin SDK models are serialized with kotlinx.serialization.
-keepattributes *Annotation*, InnerClasses
-dontwarn org.slf4j.**

# libmpv calls these classes from native code (JNI) by name.
-keep class dev.jdtech.mpv.** { *; }
