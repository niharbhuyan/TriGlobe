# ProGuard / R8 configuration for TriGlobe release bundles.
# Enables R8 shrinking and embeds the Play Console deobfuscation mapping file (proguard.map)
# while preserving runtime reflection safety for Compose, Room, Firebase, Auth, Maps, Ads, and WorkManager.

-dontoptimize
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions

# Keep application classes & members safe for Compose, Room, Firestore, and reflection
-keep class com.example.** { *; }

# Keep AndroidX Room & WorkManager worker constructors
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Keep Credential Manager & Google Sign-In classes
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Keep Firebase model & SDK reflection entry points
-keep class com.google.firebase.** { *; }
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

# Keep OkHttp / Coil / Maps / Ads / ZXing runtime classes safe
-keepattributes *Annotation*
-dontwarn com.example.**
-dontwarn com.google.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn java.lang.invoke.**
-dontwarn kotlin.jvm.functions.**
-dontwarn androidx.credentials.**
-dontwarn com.google.android.gms.**
-dontwarn com.google.errorprone.**
-dontwarn org.slf4j.**
