# Keep kotlinx.serialization serializers & models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class cn.feifeiduck.ducklog.**$$serializer { *; }
-keepclassmembers class cn.feifeiduck.ducklog.** {
    *** Companion;
}
-keepclasseswithmembers class cn.feifeiduck.ducklog.** {
    kotlinx.serialization.KSerializer serializer(...);
}
