# R8 / ProGuard optimization rules for WhatsApp Contact Collector (Release)

# Preserve line numbers and source file attribute safely for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve SQLCipher native JNI classes and callbacks
-keep class net.zetetic.database.** { *; }
-keep class net.zetetic.database.sqlcipher.** { *; }
-dontwarn net.zetetic.database.sqlcipher.**

# Preserve Room database, entities, DAOs, and generated *_Impl classes
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.example.data.* { *; }
-keep class com.example.security.DatabaseMigrationStatus { *; }

# Preserve AndroidX BiometricPrompt internal reflection/callback classes
-keep class androidx.biometric.** { *; }

# Preserve Parcelable/Serializable models
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

# Remove verbose debug/info logging calls in release builds (preserve warnings & errors)
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}
