# ML Kit is consumed through its public API. Keep model/runtime classes intact.
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# OpenCV exposes native methods through JNI; keep their names and wrappers intact.
-keep class org.opencv.** { *; }
