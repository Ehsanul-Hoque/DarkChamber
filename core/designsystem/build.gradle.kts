plugins {
    id("darkchamber.kmp.compose")
    id("darkchamber.compose.uitest")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // The design system's public surface is Compose: DarkChamberTheme + Aperture.
            // Feature UI consumes these roles (never raw hex, docs/DESIGN.md).
            api(libs.compose.runtime)
            api(libs.compose.foundation)
            api(libs.compose.ui)
            api(libs.compose.material3)
            // Copy names a string in another module's resources by that library's types.
            api(libs.compose.components.resources)
        }
    }
}
