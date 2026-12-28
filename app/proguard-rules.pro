# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class com.onehappydaemon.tv.**$$serializer { *; }
-keepclassmembers class com.onehappydaemon.tv.** {
    *** Companion;
}
-keepclasseswithmembers class com.onehappydaemon.tv.** {
    kotlinx.serialization.KSerializer serializer(...);
}
