# ============================================================
# إعدادات عامة
# ============================================================

# إبقاء معلومات التتبع (مفيد لتحليل الأعطال في الإصدار النهائي)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ============================================================
# OkHttp - تجاهل مزوّدي TLS الاختياريين (سبب فشل البناء)
# ============================================================
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# ============================================================
# OkHttp / Retrofit
# ============================================================
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-keep class okio.** { *; }

# Retrofit
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn retrofit2.**
-dontwarn javax.annotation.**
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
-dontwarn androidx.room.paging.**

# ============================================================
# Jetpack Compose
# ============================================================
-dontwarn androidx.compose.**
-keep class androidx.compose.runtime.** { *; }

# ============================================================
# Gson (إن كنت تستخدمه)
# ============================================================
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.google.gson.** { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# ============================================================
# أبقِ نماذج البيانات (data classes) الخاصة بالشبكة
# عدّل اسم الحزمة حسب مشروعك
# ============================================================
-keep class gamalsolutions.gamalprojects.autosavecontactscrm.network.** { *; }
-keep class gamalsolutions.gamalprojects.autosavecontactscrm.database.** { *; }

# ============================================================
# Moshi (Codegen & Reflection Adapters)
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
    @com.squareup.moshi.Json <fields>;
}
-keep class **JsonAdapter { *; }

# ============================================================
# إبقاء الخدمات والمستقبلات (Services & Receivers)
# ============================================================
-keep class gamalsolutions.gamalprojects.autosavecontactscrm.services.** { *; }
-keep class gamalsolutions.gamalprojects.autosavecontactscrm.receivers.** { *; }
-keep public class gamalsolutions.gamalprojects.autosavecontactscrm.services.AutoSaveForegroundService { *; }
-keep public class gamalsolutions.gamalprojects.autosavecontactscrm.services.NotificationListenerServiceImpl { *; }
-keep public class gamalsolutions.gamalprojects.autosavecontactscrm.services.CrmCallScreeningService { *; }
-keep public class gamalsolutions.gamalprojects.autosavecontactscrm.services.SubscriptionRefreshJobService { *; }
-keep public class gamalsolutions.gamalprojects.autosavecontactscrm.receivers.BootReceiver { *; }
-keep public class * extends android.app.Service
-keep public class * extends android.app.job.JobService
-keep public class * extends android.service.notification.NotificationListenerService
-keep public class * extends android.telecom.CallScreeningService
-keep public class * extends android.content.BroadcastReceiver
