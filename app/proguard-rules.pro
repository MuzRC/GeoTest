# Keep source file and line numbers for debugging crashes
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# GeoTest: keep ViewModel constructor (manifest components are kept automatically by AAPT2/AGP)
-keep class com.muzrc.geotest.ui.GeoTestViewModel {
    public <init>(android.app.Application);
}

# MapLibre Native Android SDK (kept conservatively for JNI/runtime stability)
-keep class org.maplibre.android.** { *; }
-dontwarn org.maplibre.android.**
-keep class org.maplibre.geojson.** { *; }
-dontwarn org.maplibre.geojson.**

# Google Play Services Location (consumer rules inside AAR handle most shrinking safely)
-dontwarn com.google.android.gms.**

# OkHttp & Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**
-dontwarn org.slf4j.**

# Kotlin Coroutines
-dontwarn kotlinx.coroutines.**
