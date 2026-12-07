# --- No logging in release -------------------------------------------------------------------------------------------
# Every android.util.Log call is removed by R8, including ones inside libraries. Timber ships (core:data uses it)
# but release plants no tree, so its calls log nothing.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
    public static boolean isLoggable(java.lang.String, int);
}
-assumenosideeffects class java.io.PrintStream {
    public void println(...);
    public void print(...);
}

# --- No stack traces with file names in a crash dump --------------------------------------------------------------------
-renamesourcefileattribute SourceFile
-keepattributes SourceFile,LineNumberTable

# --- SQLCipher: JNI looks these up by name ---------------------------------------------------------------------------
-keep class net.zetetic.database.** { *; }

# --- kotlinx.serialization: generated serializers are looked up reflectively for @Serializable classes --------------------
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    static ** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class **$$serializer { *; }

# --- OkHttp / BouncyCastle optional platform bits ----------------------------------------------------------------------
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn javax.naming.**
