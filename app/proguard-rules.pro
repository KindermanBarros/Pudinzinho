# Spotify's AAR already preserves protocol Item models, fields and reflective locators.
# Do not keep the whole SDK: that also retains its unused optional Jackson mapper.
# This app uses the default GsonMapper; Jackson dependencies are intentionally absent.
-dontwarn com.fasterxml.jackson.**
# Compile-time Spotify annotation absent from the SDK distribution, not a runtime type.
-dontwarn com.spotify.base.annotations.NotNull
# SnakeYAML calls Class.getPackage().getName() during initialization;
# keeping class names preserves their package so getPackage() is non-null under R8.
-keepnames class org.yaml.snakeyaml.TypeDescription
-keepnames class org.yaml.snakeyaml.introspector.PropertySubstitute
# Spotify AAR's consumer rules keep locator class names without constructors, so R8
# strips <init>() and SpotifyAppRemote.isSpotifyInstalled() always returns false.
-keep class com.spotify.android.appremote.internal.ReleaseSpotifyLocator {
    public <init>();
}
-keep class com.spotify.android.appremote.internal.DebugSpotifyLocator {
    public <init>();
}
