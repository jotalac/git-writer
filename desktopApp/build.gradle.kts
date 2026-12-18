import org.jetbrains.compose.desktop.application.dsl.TargetFormat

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
                isEnabled.set(false)
//                version.set("7.10.0")
//                configurationFiles.from(
//                    rootProject.file("proguard/shared-rules.pro"),
//                    project.file("proguard-rules.pro")
//                )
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