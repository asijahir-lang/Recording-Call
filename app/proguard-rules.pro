# ProGuard / R8 rules for Smart All Call Recorder release builds

# Preserve line numbers for readable crash reports without exposing paths
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Room database, entities, and DAOs
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class com.example.data.** { *; }
-keep @androidx.room.Dao interface com.example.data.** { *; }

# Keep AndroidManifest-referenced components
-keep public class com.example.SmartCallRecorderApp
-keep public class com.example.MainActivity
-keep public class com.example.recording.CallRecordingService
-keep public class com.example.recording.CallOverlayService
-keep public class com.example.recording.CallStateReceiver

# Keep reflection access for read-only HyperOS/MIUI SystemProperties checks
-keep class android.os.SystemProperties {
    public static java.lang.String get(java.lang.String, java.lang.String);
}

# Preserve Compose & Coroutines metadata
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    <init>(android.app.Application);
}

# Keep org.json models used for ZIP backup manifest.json
-keep class org.json.** { *; }
