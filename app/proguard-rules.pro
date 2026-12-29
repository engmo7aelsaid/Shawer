# MediaPipe reaches these from native code and by reflection.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
-dontwarn javax.lang.model.**
-dontwarn com.google.auto.value.**

# Flogger looks for its own class names on the stack, and MediaPipe cannot start when they are inlined or renamed.
-keep class com.google.common.flogger.** { *; }
-dontobfuscate
