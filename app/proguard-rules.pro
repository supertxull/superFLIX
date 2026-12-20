-dontobfuscate
-keep class com.superflix.app.** { *; }
-keep class org.libtorrent4j.** { *; }
-dontwarn org.libtorrent4j.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keep class androidx.media3.exoplayer.DefaultRenderersFactory { *; }

# Reproductores: FFmpeg (JNI) y VLC (JNI)
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keep class org.videolan.libvlc.** { *; }
-dontwarn org.videolan.**
