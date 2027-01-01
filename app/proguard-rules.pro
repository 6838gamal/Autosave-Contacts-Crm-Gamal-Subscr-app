# ============================================================
# إعدادات عامة
# ============================================================

-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ============================================================
# OkHttp - تجاهل مزوّدي TLS الاختياريين
# ============================================================
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# ============================================================
# OkHttp / Retrofit
# ============================================================
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-dontwarn javax.annotation.**

-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations

-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation

# ============================================================
# Kotlin Coroutines
# ============================================================
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**

# ============================================================
# Room Database
# ============================================================
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep @androidx.room.Dao class *
-keepclassmembers class * {
    @androidx.room.* <methods>;
    @androidx.room.* <fields>;
}
-dontwarn androidx.room.paging.**

# ============================================================
# Jetpack Compose
# ============================================================
-dontwarn androidx.compose.**

# ============================================================
# Moshi (Codegen)
# ============================================================
-dontwarn com.squareup.moshi.**
-keep class com.squareup.moshi.** { *; }
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class * extends com.squareup.moshi.JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
}
-keepclassmembers class ** {
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}

# ============================================================
# نماذج البيانات (Network & Database)
# ============================================================
-keep class gamalsolutions.gamalprojects.autosavecontactscrm.network.** { *; }
-keep class gamalsolutions.gamalprojects.autosavecontactscrm.database.** { *; }

# ============================================================
# Services & Receivers
# ============================================================
-keep class gamalsolutions.gamalprojects.autosavecontactscrm.services.** { *; }
-keep class gamalsolutions.gamalprojects.autosavecontactscrm.receivers.** { *; }
-keep public class * extends android.app.Service
-keep public class * extends android.app.job.JobService
-keep public class * extends android.service.notification.NotificationListenerService
-keep public class * extends android.telecom.CallScreeningService
-keep public class * extends android.content.BroadcastReceiver
