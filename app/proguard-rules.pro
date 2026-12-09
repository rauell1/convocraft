# ConvoCraft ProGuard rules

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.convocraft.app.**$$serializer { *; }
-keepclassmembers class com.convocraft.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.convocraft.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep serialized model classes used with kotlinx.serialization
-keep @kotlinx.serialization.Serializable class com.convocraft.app.** { *; }

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# PdfBox-Android
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
-dontwarn com.tom_roush.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn org.apache.commons.logging.**

# Room (schema is generated; keep entities/DAOs)
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Security Crypto / Tink
-dontwarn com.google.errorprone.annotations.**

# Coil
-dontwarn coil.**

# ML Kit Text Recognition
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# Keep line numbers for crash debugging
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
