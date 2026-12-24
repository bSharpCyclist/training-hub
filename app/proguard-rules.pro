# Keep Kotlinx Serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.traininghub.app.**$$serializer { *; }
-keepclassmembers class com.traininghub.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.traininghub.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
