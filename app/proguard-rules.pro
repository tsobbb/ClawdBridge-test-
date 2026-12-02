# ProGuard / R8 configuration for Clawd Bridge (com.clawdbridge.app)

# Keep line numbers & source file names for CrashReportManager stack traces
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod

# App entry points, Services, Receivers, FileProvider
-keep public class com.clawdbridge.app.ClawdBridgeApplication { *; }
-keep public class com.clawdbridge.app.MainActivity { *; }
-keep public class com.clawdbridge.app.service.MediaListenerService { *; }
-keep public class com.clawdbridge.app.service.MediaBridgeForegroundService { *; }
-keep public class com.clawdbridge.app.updater.PackageUpdatedReceiver { *; }
-keep public class com.clawdbridge.app.updater.InstallStatusReceiver { *; }
-keep class androidx.core.content.FileProvider { *; }

# Keep all enum constants, values(), valueOf(), and string-id resolvers (fromId)
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    public java.lang.String getId();
    public java.lang.String getLabel();
    public static ** fromId(...);
}
-keep enum com.clawdbridge.app.** { *; }

# Keep domain models, per-track overrides, diagnostics, server, network, updater, lyrics & media resolvers
-keep class com.clawdbridge.app.model.** { *; }
-keep class com.clawdbridge.app.state.** { *; }
-keep class com.clawdbridge.app.diagnostics.** { *; }
-keep class com.clawdbridge.app.server.** { *; }
-keep class com.clawdbridge.app.network.** { *; }
-keep class com.clawdbridge.app.updater.** { *; }
-keep class com.clawdbridge.app.lyrics.** { *; }
-keep class com.clawdbridge.app.media.** { *; }
-keep class com.clawdbridge.app.filter.** { *; }
-keep class com.clawdbridge.app.storage.** { *; }
-keep class com.clawdbridge.app.plugin.** { *; }

# Keep org.json classes
-keep class org.json.** { *; }
-dontwarn org.json.**

# Media3 / ExoPlayer / PlayerView (Motion Art)
-keep class androidx.media3.ui.PlayerView { *; }
-keep class androidx.media3.ui.** { *; }
-keep class androidx.media3.exoplayer.** { *; }
-keep class androidx.media3.common.** { *; }
-keep class androidx.media3.datasource.** { *; }
-keep class androidx.media3.decoder.** { *; }
-keepclassmembers class * implements androidx.media3.common.Player { *; }
-dontwarn androidx.media3.**

# OkHttp / Okio
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Kotlin & Coroutines
-keep class kotlin.Metadata { *; }
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**

# Coil (if enabled)
-keep class coil.** { *; }
-dontwarn coil.**
