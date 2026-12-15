-dontobfuscate
-dontoptimize
-keepattributes *
# Protoc generated classes are only used by extension code, so unused generated methods are
# removed. Lite messages read their fields by name through reflection, so fields are kept.
-keep class !app.morphe.extension.youtube.innertube.**,app.morphe.** {
  *;
}
-keepclassmembers class app.morphe.extension.youtube.innertube.** extends com.google.protobuf.GeneratedMessageLite {
  <fields>;
}
# Guava comes in whole with androidx.javascriptengine and is left to shrinking.
-keep class com.google.protobuf.** {
  *;
}
-keep class com.google.gson.** {
  *;
}
-dontwarn java.lang.reflect.AnnotatedType
-dontwarn javax.lang.model.element.Modifier
# Keep the embedded VideoLAN LibVLC Java API; native ARM64 libraries are supplied by the patched YouTube host.
-keep class org.videolan.** { *; }
# DefaultRenderersFactory loads this AV1 renderer by its binary class name.
-keep class androidx.media3.decoder.av1.** { *; }
