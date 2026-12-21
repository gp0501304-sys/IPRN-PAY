# Keep JavaScript bridge methods exposed to Android WebView.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Preserve annotation metadata used by WebView bridge annotations.
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
