import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractProguardTask
import java.nio.file.FileSystems
import java.nio.file.Files

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(projects.shared)

    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutinesSwing)

    implementation(libs.compose.uiToolingPreview)

    implementation(libs.compose.components.resources)

    // Native window handle access + DWM calls, used to theme the Windows title bar.
    implementation(libs.jna)
}

// add flag for macos trackpad gestures (pink to zoom work)
val macOsTrackpadJvmArgs = if (System.getProperty("os.name").startsWith("Mac")) {
    listOf("--add-exports=java.desktop/com.apple.eawt.event=ALL-UNNAMED")
} else {
    emptyList()
}

//// hot reload (hotRun / hotDev) runs its own tasks, which do not read compose.desktop.application.jvmArgs
//tasks.withType<JavaExec>()
//    .matching { it.name.startsWith("hot") }
//    .configureEach { jvmArgs(macOsTrackpadJvmArgs) }
//
compose.desktop {
    application {
        mainClass = "dev.jotalac.MainKt"

        // used by `run` and written into the packaged app
        jvmArgs += macOsTrackpadJvmArgs

        nativeDistributions {
            packageName = project.findProperty("app.name.display") as? String ?: "GitWriter"
            packageVersion = project.findProperty("app.version.number") as? String ?: "1.0.0"
            description = "Git-backed note-taking app"

            targetFormats = buildSet {
                add(TargetFormat.Deb)
                add(TargetFormat.Rpm)
                add(TargetFormat.Msi)
                add(TargetFormat.Exe)
                add(TargetFormat.Dmg)
            }

            modules(
                "jdk.unsupported",
                "java.sql",
                "java.naming",
                "java.desktop",
                "java.management",
                "java.security.jgss",
                "jdk.security.auth",
                "java.rmi",
                "jdk.crypto.ec",
            )

            buildTypes.release.proguard {
                isEnabled.set(true)
                version.set("7.10.0")
                // only remove unused code - no optimizing or renaming, those break reflection and save little
                optimize.set(false)
                obfuscate.set(false)
                configurationFiles.from(
                    rootProject.file("proguard/shared-rules.pro"),
                    project.file("proguard-rules.pro")
                )
            }

            linux {
                iconFile.set(project.file("launcher_icons/icon.png"))
                shortcut = true
                appCategory = "Office"
            }

            windows {
                shortcut = true
                menu = true

                iconFile.set(project.file("launcher_icons/icon.ico"))
            }

            macOS {
                iconFile.set(project.file("launcher_icons/icon.icns"))
                bundleID = "dev.jotalac.gitwriter"
            }
        }

    }
}

// Cleans up the shrunk jars:
// - ProGuard rewrites the classes of signed jars (JGit, BouncyCastle) but keeps the signature files, and Java
//   refuses to load a class that does not match its signature
// - the Apple Silicon jar of Skiko also contains the Intel library (9 MB), which that build can never load
tasks.withType<AbstractProguardTask>().configureEach {
    val jars = destinationDir
    doLast {
        jars.get().asFileTree.matching { include("*.jar") }.forEach { jar ->
            FileSystems.newFileSystem(jar.toPath()).use { zip ->
                val metaInf = zip.getPath("META-INF")
                if (Files.isDirectory(metaInf)) {
                    Files.newDirectoryStream(metaInf, "*.{SF,RSA,DSA,EC}").use { it.forEach(Files::delete) }
                }
                if (jar.name.startsWith("skiko-awt-runtime-macos-arm64")) {
                    Files.newDirectoryStream(zip.getPath("/"), "libskiko-macos-x64.*").use { it.forEach(Files::delete) }
                }
            }
        }
    }
}
