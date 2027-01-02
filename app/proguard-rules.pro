# Audited R8 / ProGuard rules for Anime Tracker Nova (proguard-android-optimize.txt)

# Preserve readable crash line numbers without leaking original file paths
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Room v8 database, generated _Impl, DAOs, entities, and relation projections
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
-keep class com.example.data.local.NovaDatabase_Impl { *; }
-keep @androidx.room.Entity class com.example.data.local.** { *; }
-keep @androidx.room.Dao interface com.example.data.local.** { *; }
-keep class com.example.data.local.WorkWithUnits { *; }

# WorkManager CoroutineWorkers (instantiated reflectively by WorkManager)
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# BroadcastReceiver & FileProvider registered in AndroidManifest.xml
-keep class com.example.platform.ReleaseDropReceiver {
    public <init>();
}
-keep class androidx.core.content.FileProvider { *; }

# Firebase App Check: release uses RecaptchaAppCheckProviderFactory;
# debugImplementation-only DebugAppCheckProviderFactory is loaded via Class.forName in debug only.
-keep class com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory {
    public static ** getInstance(...);
}
-dontwarn com.google.firebase.appcheck.debug.**

# SharedRecapClient & org.json safety
-keep class com.example.ai.SharedRecapClient { *; }
-dontwarn org.json.**

# Optional runtime-only JVM/TLS classes referenced by OkHttp / Coroutines / Firebase SDKs
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**
-dontwarn javax.annotation.**
-dontwarn java.lang.instrument.**
-dontwarn sun.misc.**
