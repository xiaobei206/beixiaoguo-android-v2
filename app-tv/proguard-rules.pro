-keep class com.beixiaoguo.core.** { *; }
-keep interface com.beixiaoguo.core.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
-dontwarn android.os.SystemProperties
