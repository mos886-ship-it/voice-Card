# Room instantiates WorkManager's generated database through its no-argument constructor.
-keepclassmembers class androidx.work.impl.WorkDatabase_Impl {
    <init>();
}
