# Keep NanoHTTPD / NanoWSD classes intact under R8
-keep class fi.iki.elonen.** { *; }
-dontwarn fi.iki.elonen.**

# Keep ZXing QR encoder
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**
