# Keep Media3 RTMP native JNI bridge and reflection constructors
-keep class androidx.media3.datasource.rtmp.** { *; }
-keep class io.antmedia.rtmp_client.** { *; }
-dontwarn io.antmedia.rtmp_client.**
-keep class androidx.media3.decoder.** { *; }
-keep class androidx.media3.exoplayer.** { *; }

# Keep Room entities, DAOs, and generated database classes
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.example.data.local.** { *; }

# Keep DataStore & OkHttp cleanly
-dontwarn okhttp3.**
-dontwarn okio.**
-keepclassmembers class * implements java.io.Serializable { *; }
