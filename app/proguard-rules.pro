# ProGuard / R8 configuration for TriGlobe release bundles.
# Generates the Play Console R8 deobfuscation mapping file (mapping.txt / proguard.map)
# while preserving fast release bundling and full runtime reflection safety.

-dontoptimize
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod

# Keep application classes & members safe for Compose, Room, Moshi, Retrofit, and Firestore
-keep class com.example.** { *; }
-dontwarn com.example.**
-dontwarn com.google.**
-dontwarn okhttp3.**
-dontwarn retrofit2.**
-dontwarn okio.**
