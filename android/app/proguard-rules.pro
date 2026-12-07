# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class nl.lrvdlinden.weekdot.**$$serializer { *; }
-keepclassmembers class nl.lrvdlinden.weekdot.** { *** Companion; }
-keepclasseswithmembers class nl.lrvdlinden.weekdot.** { kotlinx.serialization.KSerializer serializer(...); }

# Tink (used by androidx.security-crypto) references compile-only annotations
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
# Glance / WorkManager receivers and workers are created by name
-keep class nl.lrvdlinden.weekdot.widget.** { *; }
-keep class nl.lrvdlinden.weekdot.sync.** { *; }
