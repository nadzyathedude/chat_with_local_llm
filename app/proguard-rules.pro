# Add project specific ProGuard rules here.

# Keep model classes
-keep class com.example.myapplication.model.** { *; }

# JNI bridge - keep native method declarations
-keep class com.example.myapplication.inference.LlamaBridge {
    native <methods>;
    *;
}

# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Hilt
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }
