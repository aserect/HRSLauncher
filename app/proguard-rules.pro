# kotlinx.serialization: keep generated serializers for the persisted data model.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keep,includedescriptorclasses class com.hrslauncher.data.**$$serializer { *; }
-keepclassmembers class com.hrslauncher.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.hrslauncher.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Filament (3D models) calls into Java from native code
-keep class com.google.android.filament.** { *; }
