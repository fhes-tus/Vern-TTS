# Application-specific R8 rules for Veritas Reader

# The base loads the optional implementation after Play Feature Delivery installs it.
-keep class com.veritas.reader.menutranslation.MlKitMenuTranslationEngine { public <init>(); *; }
-keep interface com.veritas.reader.MenuTranslationEngine { *; }
-keep interface com.veritas.reader.MenuTranslator { *; }

# 1. Native methods and Sherpa JNI bindings
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**

# 2. Bouncy Castle
# PDFBox uses Bouncy Castle only for certificate-encrypted PDFs (PublicKeySecurityHandler), which need
# the reader's private key and which Vern cannot open anyway; password and owner-restricted PDFs go
# through the platform's own ciphers. Until 16 December 2026 the whole library was kept here (about a
# third of the app's classes, post-quantum crypto included). Now R8 keeps only what PDFBox's code
# reaches, plus the provider class PDFBox loads by name.
-keep class org.bouncycastle.jce.provider.BouncyCastleProvider { public <init>(); }
# The provider builds its algorithm tables by class name and treats a missing class as absent, but a
# present one without its constructor as an internal error. Any table class R8 keeps keeps its constructor.
-keepclassmembers class org.bouncycastle.**$Mappings { public <init>(); }
-dontwarn org.bouncycastle.**

# 3. PDFBox-Android & Harmony AWT Backport
# PDFBox relies heavily on reflection for font loading, filter streams, and color models.
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.tom_roush.harmony.**

# 4. Jetpack PDF Viewer (alpha fragment components)
-keep class androidx.pdf.** { *; }
-dontwarn androidx.pdf.**

# 5. ML Kit Vision & Text Recognition
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keepclassmembers class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
}
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.internal.mlkit_**

# 6. WorkManager & Background Workers
# WorkManager stores canonical class names in SQLite and instantiates via reflection.
-keep class com.veritas.reader.DocumentImportWorker { *; }
-keep class com.veritas.reader.AutoBackupWorker { *; }
-keep class com.veritas.reader.StreakReminderWorker { *; }
-keepclassmembers class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class androidx.work.impl.WorkDatabase
-keep class androidx.work.impl.WorkDatabase_Impl {
    public <init>();
}
# WorkSpec persists InputMerger class names. WorkManager constructs mergers by
# reflection before it constructs/runs a worker; full mode must retain the
# public zero-argument constructors as well as the classes themselves.
-keep class * extends androidx.work.InputMerger {
    public <init>();
}
-dontwarn androidx.work.**

# 7. Jetpack Glance & App Widgets
# Glance renders RemoteViews via worker sessions and resolves ActionCallbacks reflectively.
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { *; }
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
-keep class * implements androidx.glance.action.ActionCallback {
    public <init>();
}
-keep class com.veritas.reader.**WidgetReceiver { *; }
-keep class com.veritas.reader.VeritasPlayerWidgetProvider { *; }
-keep class com.veritas.reader.**Callback { *; }

# 8. Kyant Backdrop & Runtime Shaders
-keep class com.kyant.backdrop.** { *; }
-dontwarn com.kyant.backdrop.**

# jsoup is built with these annotations, which are not part of the app.
-dontwarn org.jspecify.annotations.**

# The page of Original View calls the app by name.
-keepclassmembers class com.veritas.reader.** {
    @android.webkit.JavascriptInterface <methods>;
}
