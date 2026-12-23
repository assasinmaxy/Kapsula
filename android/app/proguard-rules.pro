# Kapsula release ProGuard/R8 rules.
# Keep Room entities and DAO interfaces (Room ships consumer rules, but
# explicit keeps protect against field/annotation stripping across versions).
-keep class app.kapsula.data.db.** { *; }
-keepclassmembers class app.kapsula.data.db.** { *; }

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Kotlin coroutines and metadata
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
-keep class kotlin.Metadata { *; }

# JSON parsing uses org.json (platform), no reflection rules needed.
# Keep entry points referenced from the manifest.
-keep class app.kapsula.MainActivity { *; }
-keep class app.kapsula.KapsulaApp { *; }
-keep class app.kapsula.sync.SyncWorker { *; }
-keep class app.kapsula.sync.KapsulaMessagingService { *; }
