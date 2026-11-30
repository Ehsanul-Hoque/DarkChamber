import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.accessors.dm.LibrariesForLibs

// Convention plugin for a module whose user-facing text lives in Compose Multiplatform resources,
// applied beside its darkchamber.kmp.* plugin. The module keeps its strings in
// src/commonMain/composeResources/values/strings.xml; the build generates an internal `Res` class
// from them, read with stringResource / pluralStringResource in a composable and getString /
// getPluralString elsewhere. One set of files serves Android and iOS.

plugins {
    id("darkchamber.kmp.compose")
}

val libs = the<LibrariesForLibs>()

// The generated class's package, fixed rather than left to the default (built from the Gradle group,
// which these modules do not set): the module's own package plus `.resources`.
val resourcesPackage =
    "dev.ehsanfahad.darkchamber." +
        path.removePrefix(":").replace(":", ".").replace("-", "") +
        ".resources"

kotlin {
    android {
        // The AGP library plugin packages no Android resources unless asked; Compose resources reach
        // the APK as assets through this.
        androidResources {
            enable = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.components.resources)
        }
    }
}

compose.resources {
    packageOfResClass = resourcesPackage
    publicResClass = false
}

// Coverage counts hand-written code only: the generated accessors are excluded by their package, as
// :core:db excludes SQLDelight's classes.
pluginManager.withPlugin("org.jetbrains.kotlinx.kover") {
    extensions.configure<KoverProjectExtension> {
        reports {
            filters {
                excludes {
                    packages(resourcesPackage)
                }
            }
        }
    }
}
