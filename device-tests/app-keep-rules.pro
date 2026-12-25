# Added to the app's release build only when BENBOARD_RELEASE_TESTS is set, see build.gradle.
# The test APK runs inside the shrunk app and calls these classes, so R8 must leave them as they are.
# Never add Asr4AllNative or other classes the tests don't call: the tests check that R8 keeps those.

# The app functions Asr4AllTest calls
-keep class org.futo.inputmethod.latin.uix.DataStoreHelper { *; }
-keep class org.futo.inputmethod.latin.uix.DataStoreHelper$Companion { *; }
-keep class org.futo.inputmethod.latin.uix.FileKind { *; }
-keep class org.futo.inputmethod.latin.uix.ImportResourceActivityKt {
    androidx.datastore.preferences.core.Preferences$Key preferenceKeyFor(org.futo.inputmethod.latin.uix.FileKind, java.lang.String);
}
-keep class org.futo.inputmethod.latin.uix.ResourceHelper {
    org.futo.inputmethod.latin.uix.ResourceHelper INSTANCE;
    org.futo.voiceinput.shared.types.ModelLoader tryFindingVoiceInputModelForLocale(android.content.Context, java.util.Locale);
    void deleteResourceForLanguage(android.content.Context, org.futo.inputmethod.latin.uix.FileKind, java.util.Locale);
}
-keep class org.futo.inputmethod.latin.uix.SettingsKt {
    java.lang.Object setSetting(android.content.Context, androidx.datastore.preferences.core.Preferences$Key, java.lang.Object, kotlin.coroutines.Continuation);
}
-keep class org.futo.voiceinput.shared.asr4all.Asr4AllModel { *; }
-keep class org.futo.voiceinput.shared.engine.CreateSpeechEngineKt { *; }
-keep class org.futo.voiceinput.shared.engine.SpeechConfig { *; }
-keep interface org.futo.voiceinput.shared.engine.SpeechEngine { *; }
-keep interface org.futo.voiceinput.shared.engine.SpeechListener { *; }
-keep interface org.futo.voiceinput.shared.engine.SpeechSession { *; }
-keep class org.futo.voiceinput.shared.types.Language { *; }
-keep class org.futo.voiceinput.shared.whisper.ModelManager { <init>(android.content.Context); }

# The Kotlin library is only in the app, because the Android Gradle plugin leaves it out of the test APK
-keep class kotlin.Function, kotlin.Lazy, kotlin.LazyKt*, kotlin.Metadata, kotlin.Unit { *; }
-keep class kotlin.Result, kotlin.Result$*, kotlin.ResultKt* { *; }
-keep class kotlin.collections.ArraysKt*, kotlin.collections.CollectionsKt*, kotlin.collections.SetsKt* { *; }
-keep class kotlin.coroutines.** { *; }
-keep class kotlin.io.ByteStreamsKt*, kotlin.io.CloseableKt* { *; }
-keep class kotlin.jvm.functions.Function0, kotlin.jvm.functions.Function2 { *; }
-keep class kotlin.jvm.internal.FunctionBase, kotlin.jvm.internal.Intrinsics, kotlin.jvm.internal.Lambda, kotlin.jvm.internal.StringCompanionObject { *; }
-keep class kotlin.text.Charsets, kotlin.text.Regex { *; }
-keep class kotlinx.coroutines.BuildersKt*, kotlinx.coroutines.CoroutineScope { *; }

# These are in both APKs and Android loads the test APK's copy, so R8 must not move app code into them
-keep class androidx.lifecycle.** { *; }
-keep class androidx.tracing.** { *; }
