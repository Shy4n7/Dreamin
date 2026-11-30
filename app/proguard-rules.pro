# Keep Gson model classes — prevents R8 from obfuscating serialized field names
-keep class com.shyan.dreamin.data.model.** { *; }

# Keep Retrofit interfaces
-keep interface com.shyan.dreamin.data.network.** { *; }

# Gson
-keepattributes Signature
-keepattributes *Annotation*
-dontwarn sun.misc.**
-keep class com.google.gson.** { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# Retrofit
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# Media3 / ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Coil
-dontwarn coil.**

# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keepclassmembers @androidx.room.Entity class * { *; }

# Gson TypeToken: R8 full mode strips generic signatures from classes it does not keep, which
# makes `object : TypeToken<List<Song>>() {}` fail at runtime. Newer Gson releases bundle these
# rules; they are repeated here so the release build does not depend on which version Retrofit
# pulls in.
-keep,allowobfuscation,allowshrinking class com.google.gson.reflect.TypeToken
-keep,allowobfuscation,allowshrinking class * extends com.google.gson.reflect.TypeToken

# Classes stored as JSON outside data.model keep their field names, so a queue saved by a debug
# build (or an older release) can still be read after an update.
-keep class com.shyan.dreamin.data.local.UserPreferencesDataStore$SavedQueue { *; }

# Retrofit suspend functions under R8 full mode
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
