# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

-keepclasseswithmembers class * {
    native <methods>;
}
# Keep classes and methods that have the @UsedForTesting annotation
-keep @org.futo.inputmethod.annotations.UsedForTesting class *
-keepclassmembers class * {
    @org.futo.inputmethod.annotations.UsedForTesting *;
}

# Keep classes and methods that have the @ExternallyReferenced annotation
-keep @org.futo.inputmethod.annotations.ExternallyReferenced class *
-keepclassmembers class * {
    @org.futo.inputmethod.annotations.ExternallyReferenced *;
}

# Keep native methods
-keepclassmembers class * {
    native <methods>;
}

# Keep classes that are used as a parameter type of methods that are also marked as keep
# to preserve changing those methods' signature.
-keep class org.futo.inputmethod.latin.AssetFileAddress
-keep class org.futo.inputmethod.latin.Dictionary
-keep class org.futo.inputmethod.latin.NgramContext
-keep class org.futo.inputmethod.latin.makedict.ProbabilityInfo
-keep class org.futo.inputmethod.keyboard.KeyboardLayout { *; }

-dontobfuscate
-optimizations !code/allocation/variable

# JSR 305 annotations are for embedding nullability information.
-dontwarn javax.annotation.**

# Keep mozc protobuf
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    <fields>;
    <methods>;
}
-keep class org.mozc.android.inputmethod.japanese.protobuf.** { *; }

# Keep swipe
-keep class org.futo.ml.inference.** { *; }

# R8 merges kotlin.comparisons.ComparisonsKt into androidx.tracing.Trace, and the device-test APK
# ships its own androidx.tracing.Trace, which hides the merged methods at runtime
-keep class kotlin.comparisons.ComparisonsKt* { *; }

# The device-test APK shares the app's Kotlin stdlib (AGP leaves duplicate dependencies out of the
# test APK), so keep the stdlib classes the test framework and the tests call
-keep class kotlin.Function, kotlin.Lazy, kotlin.LazyKt*, kotlin.Metadata, kotlin.Unit { *; }
-keep class kotlin.Result, kotlin.Result$Companion, kotlin.ResultKt* { *; }
-keep class kotlin.collections.ArraysKt*, kotlin.collections.CollectionsKt*, kotlin.collections.SetsKt* { *; }
-keep class kotlin.coroutines.** { *; }
-keep class kotlin.io.ByteStreamsKt*, kotlin.io.CloseableKt* { *; }
-keep class kotlin.jvm.functions.Function0, kotlin.jvm.functions.Function2 { *; }
-keep class kotlin.jvm.internal.FunctionBase, kotlin.jvm.internal.Intrinsics, kotlin.jvm.internal.Lambda, kotlin.jvm.internal.StringCompanionObject { *; }
-keep class kotlin.text.Charsets, kotlin.text.Regex { *; }
-keep class kotlinx.coroutines.BuildersKt*, kotlinx.coroutines.CoroutineScope { *; }