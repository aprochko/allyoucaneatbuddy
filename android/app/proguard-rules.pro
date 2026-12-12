# kotlinx.serialization: keep the generated serializers of the API models.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class eu.psapps.nyam.api.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class eu.psapps.nyam.api.**$$serializer { *; }
-dontwarn org.slf4j.**
