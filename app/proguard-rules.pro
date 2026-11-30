# Spotify's AAR already preserves protocol Item models, fields and reflective locators.
# Do not keep the whole SDK: that also retains its unused optional Jackson mapper.
# This app uses the default GsonMapper; Jackson dependencies are intentionally absent.
-dontwarn com.fasterxml.jackson.**
# Compile-time Spotify annotation absent from the SDK distribution, not a runtime type.
-dontwarn com.spotify.base.annotations.NotNull
# Preserve EdgeTTS JNI bridge entrypoints
-keep class com.kinderman.pudinzinho.data.tts.EdgeTtsBridge { *; }
