# TeleVault Android — keep rules for release minification.

# TDLib JNI bridge: method names + fields are part of the C++ contract.
-keep class org.drinkless.tdlib.** { *; }
-keepclassmembers class org.drinkless.tdlib.** { *; }
-dontwarn org.drinkless.tdlib.**

# Native core: JNI entry points are resolved by name.
-keepclasseswithmembernames class com.itamadersomajinc.mycloud.core.native.NativeCore {
    native <methods>;
}
-keep class com.itamadersomajinc.mycloud.core.native.NativeCore { *; }

# WorkManager instantiates worker class names from persisted work specifications.
-keep class com.itamadersomajinc.mycloud.core.sync.** extends androidx.work.ListenableWorker { *; }

# MediaSessionService is bound by the Android framework/Media3 session token.
-keep class com.itamadersomajinc.mycloud.media.PlaybackService { *; }

# Room
-keep class androidx.room.** { *; }
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# Kotlin metadata / coroutines
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
-dontwarn kotlinx.coroutines.**

# MediaPipe Tasks (uses reflection + protobuf)
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.protobuf.**

# ML Kit
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-keep class com.google.android.gms.internal.mlkit_vision_** { *; }

# Tesseract
-keep class com.googlecode.tesseract.** { *; }
-keep class com.rmtheis.tess.** { *; }

# Coil / OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class coil.** { *; }

# Compile-time model interfaces used only by annotation processors.
-dontwarn javax.lang.model.SourceVersion
-dontwarn javax.lang.model.element.Element
-dontwarn javax.lang.model.element.ElementKind
-dontwarn javax.lang.model.type.TypeMirror
-dontwarn javax.lang.model.type.TypeVisitor
-dontwarn javax.lang.model.util.SimpleTypeVisitor8

# ExoPlayer / Media3
-dontwarn androidx.media3.**

# JSON (org.json is platform)
-keep class org.json.** { *; }
