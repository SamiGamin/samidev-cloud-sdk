-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keep,includedescriptorclasses class com.samidev.cloud.data.remote.dto.**$$serializer { *; }
-keepclassmembers class com.samidev.cloud.data.remote.dto.** {
    *** Companion;
}
-keepclasseswithmembers class com.samidev.cloud.data.remote.dto.** {
    kotlinx.serialization.KSerializer serializer(...);
}