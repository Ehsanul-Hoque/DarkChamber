plugins {
    id("darkchamber.kmp.library")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // Outcome / VaultError only. Nothing that holds a key, a file or a catalog row: the scrubber
            // reads bytes it is handed and writes bytes to a sink it is handed (Konsist pins this).
            implementation(project(":core:model"))
            // Source and sink types only — never kotlinx.io.files.
            implementation(libs.kotlinx.io.core)
        }
    }
}
