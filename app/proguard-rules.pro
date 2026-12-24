# Workers are created by the system by name.
-keep class * extends androidx.work.ListenableWorker { <init>(...); }

# WorkManager creates its input mergers by reflection from their class name.
-keep class * extends androidx.work.InputMerger { <init>(); }

# ML Kit finds its components by reflection (ComponentDiscovery): their registrars keep a public constructor.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keep class com.google.mlkit.** { <init>(); }
