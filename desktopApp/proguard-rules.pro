# Desktop-only additions to proguard/shared-rules.pro.

# JNA resolves the interface method names of its callback structs by reflection.
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-dontwarn com.sun.jna.**

# Skiko is loaded as a native library and reached through JNI.
-keep class org.jetbrains.skiko.** { *; }
-dontwarn org.jetbrains.skiko.**

# Compose desktop reads its resources from the classpath by name.
-keep class git_writer.shared.generated.resources.** { *; }

# --- git over SSH -------------------------------------------------------------
# JGit, the SSH client and BouncyCastle pick algorithms, key formats and agents by class name, so nothing
# of it looks used. Kept whole: a missing cipher only fails on a user's machine, with their server.
-keep class org.eclipse.jgit.** { *; }
-keep class org.apache.sshd.** { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }
-keep class org.bouncycastle.pqc.jcajce.provider.** { *; }
-dontwarn org.apache.sshd.**

# --- classes found through META-INF/services ----------------------------------
# ProGuard does not read those files, so it removes the implementations.
-keep class * implements coil3.util.FetcherServiceLoaderTarget { *; }
-keep class * implements coil3.util.DecoderServiceLoaderTarget { *; }
-keep class * implements dev.whyoleg.cryptography.CryptographyProviderContainer { *; }
-keep class * extends org.apache.commons.logging.LogFactory { *; }

# --- reflection and JNI -------------------------------------------------------
# EnumSet and valueOf reach these by name - the SSH client does not start without them
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
# protobuf (the settings file) reads the fields of its messages by name
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}
# called from the native SQLite library
-keep class androidx.sqlite.driver.bundled.** { *; }
# the Linux file dialogs talk to the desktop over D-Bus, through proxies of annotated interfaces
-keep class org.freedesktop.** { *; }
-keep class * implements org.freedesktop.dbus.interfaces.DBusInterface { *; }
-keep class * extends org.freedesktop.dbus.Struct { *; }

# --- optional runtime integrations that are not on the desktop classpath ------
# Ktor references these for TLS providers and GraalVM native-image support; their absence is
# expected and handled at runtime, so the unresolved references are not errors.
-dontwarn com.oracle.svm.**
-dontwarn org.graalvm.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# --- inconsistent third-party input -------------------------------------------
# The latex renderer and filekit were compiled against a different Skiko build and reference members
# that do not exist in the Skiko this project resolves, which makes ProGuard refuse to run:
#   LatexExporter_jvmKt -> org.jetbrains.skia.Data encodeToData(EncodedImageFormat, int)
#   LatexTokenizer$Companion -> boolean[] TEXT_STOP_CHARS
# These paths are never executed, and the same mismatch would throw NoSuchMethodError without
# ProGuard too, so it is a dependency-version issue rather than something shrinking introduced.
-ignorewarnings
