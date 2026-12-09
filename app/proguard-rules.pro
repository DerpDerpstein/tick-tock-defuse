# Keep Ktor CIO HTTP + WebSocket engine intact under R8
-keep class io.ktor.server.cio.** { *; }
-keep class io.ktor.server.websocket.** { *; }
-keep class io.ktor.websocket.** { *; }
-keep class io.ktor.network.** { *; }
-keep class io.ktor.http.** { *; }
-keep class io.ktor.utils.io.** { *; }
-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-dontwarn kotlinx.atomicfu.**
-dontwarn java.lang.management.**

# Keep ZXing QR encoder
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**
