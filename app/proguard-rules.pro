# Keep Kotlinx Serialization generated serializers and descriptors
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.deutschpath.**$$serializer { *; }
-keepclassmembers class com.deutschpath.** {
    *** Companion;
}
-keepclasseswithmembers class com.deutschpath.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Navigation 3 route keys serialized across process death
-keep class com.deutschpath.app.navigation.** { *; }

# ML Kit GenAI optional system service adapters
-dontwarn com.google.mlkit.genai.**
-dontwarn com.google.android.gms.**
-dontwarn io.grpc.**
-keep class com.google.mlkit.common.internal.CommonComponentRegistrar {
    public <init>();
}

# Room
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }

# Hilt WorkManager workers
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
