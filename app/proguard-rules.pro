# CustomLand v2 R8 / ProGuard Rules

# Preserve line numbers for clean crash diagnostics
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,*Annotation*

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.lntano.customland.**$$serializer { *; }
-keepclassmembers class com.lntano.customland.** {
    *** Companion;
}
-keepclasseswithmembers class com.lntano.customland.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Preserve incremental enums & Room entities/DAOs under R8
-keep enum com.lntano.customland.data.prefs.ThinkingEffort { *; }
-keep enum com.lntano.customland.data.db.LogCategory { *; }
-keep enum com.lntano.customland.data.db.LogLevel { *; }
-keep class com.lntano.customland.data.db.AppLogEntity { *; }
-keep interface com.lntano.customland.data.db.AppLogDao { *; }
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# OkHttp & Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Google Play Services ML Kit Text Recognition
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_text_common.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_text_bundled_common.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# libsu
-keep class com.topjohnwu.superuser.** { *; }
-dontwarn com.topjohnwu.superuser.**