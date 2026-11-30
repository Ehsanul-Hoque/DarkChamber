plugins {
    id("darkchamber.kmp.compose")
    id("darkchamber.compose.uitest")
    id("darkchamber.compose.resources")
}

kotlin {
    // The iOS umbrella framework: one static "Shared" framework the iosApp links.
    // export(...) the modules whose public types cross into Swift via :app's API — core:model
    // (Outcome/VaultError), core:crypto (VaultSession/CryptoEngine/SecureKeyStore), core:db
    // (CatalogStore via CatalogProvider). Exported deps must be api() (below). core:storage /
    // core:logging stay internal to :app's public surface, so they are not exported.
    // linkerOpts: SQLDelight's native driver (sqliter) binds system sqlite3 via cinterop and the
    // driver reaches :app transitively through core:db, whose linker options do not propagate
    // across the module boundary — so link it on every native binary (tests + framework).
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
            export(project.dependencies.project(":core:model"))
            export(project.dependencies.project(":core:crypto"))
            export(project.dependencies.project(":core:db"))
        }
        target.binaries.all { linkerOpts("-lsqlite3") }
    }

    sourceSets {
        commonMain.dependencies {
            // Composition-root home: depends on every engine module (model/crypto/storage/db)
            // plus the graduated logging module.
            // api(...) for the three modules exported into the iOS Shared framework.
            api(project(":core:model"))
            api(project(":core:crypto"))
            api(project(":core:db"))
            implementation(project(":core:storage"))
            implementation(project(":core:vault"))
            implementation(project(":core:logging"))
            // First shared UI: the session gate lives here. Compose comes via the theme module.
            implementation(project(":core:designsystem"))
            // The vault feature: the gallery child of the unlocked subtree. The app is the only
            // module that may depend on a feature (docs/engineering/MODULES.md §1).
            implementation(project(":feature:vault"))
            // The camera: another child of the unlocked subtree, opened from the gallery. The two
            // features do not know each other — this module hands one's thumbnail to the other.
            implementation(project(":feature:camera"))
            implementation(libs.koin.core)
            // The gallery's image loader is session-scoped, so the composition root builds it and
            // the session's teardown empties it — :app needs Coil's ImageLoader/PlatformContext
            // types for that, not for any loading of its own.
            implementation(libs.coil.compose)
            // The Decompose session gate (RootComponent: Locked | Unlocked) + its Compose integration
            // and the Essenty lifecycle that drives background-lock.
            implementation(libs.decompose)
            implementation(libs.decompose.compose)
            implementation(libs.essenty.lifecycle)
            // LockedComponent intents launch create/unlock on a lifecycle-scoped CoroutineScope.
            implementation(libs.kotlinx.coroutines.core)
            // Path/root types for VaultRootResolver + VaultStorage(root) — kotlinx-io is core:storage's
            // API type. :app holds Path values only; every filesystem op stays in core:storage.
            implementation(libs.kotlinx.io.core)
        }
        // Android launcher threads the Context via androidContext(); koin-android
        // carries that seam. sqldelight-runtime: the platform Koin module builds the real
        // driver (DriverFactory.create()) and passes it to CatalogStore.create (SqlDriver type).
        androidMain.dependencies {
            implementation(libs.koin.android)
            implementation(libs.sqldelight.runtime)
            // The Android biometric authenticator actual: BiometricPrompt (needs a FragmentActivity)
            // + the main executor. :app only *presents* the CryptoObject — no cipher primitive here.
            implementation(libs.androidx.biometric)
            implementation(libs.androidx.fragment.ktx)
            // Dispatchers.Main for the session-gate component intents on Android.
            implementation(libs.kotlinx.coroutines.android)
            // Reads one tag: the EXIF orientation, so a portrait photo's preview is not drawn
            // sideways. BitmapFactory ignores it, and the compressed preview carries no EXIF of its
            // own, so unread here means lost for good.
            implementation(libs.androidx.exifinterface)
            // The camera seam's Android actual. A photo is captured to memory only: the JPEG plane is
            // copied into a ByteArray and handed to the vault's encrypting import (hard rule #1). A
            // video records to one app-private tmp/ file that the import reads and then deletes.
            implementation(libs.androidx.camera.core)
            implementation(libs.androidx.camera.camera2)
            implementation(libs.androidx.camera.lifecycle)
            implementation(libs.androidx.camera.view)
            implementation(libs.androidx.camera.video)
            // The player's Android actual. ExoPlayer reads an item through a DataSource of our own
            // that asks the vault for byte ranges, so decrypted bytes stay in memory and nothing is
            // written to a cache. Its controls are drawn in Compose and its picture goes to a bare
            // TextureView, so media3-ui's PlayerView (its own layout, controls and resources) is not
            // needed.
            implementation(libs.media3.exoplayer)
            implementation(libs.media3.common)
        }
        // iOS platform module builds the native driver + opens the catalog (SqlDriver type).
        listOf("iosArm64Main", "iosSimulatorArm64Main").forEach { name ->
            getByName(name).dependencies {
                implementation(libs.sqldelight.runtime)
            }
        }
        // Bootstrap tests inject an in-memory driver into CatalogProvider (SqlDriver type);
        // the biometric unlock paths are suspend, so runTest drives them.
        commonTest.dependencies {
            implementation(libs.sqldelight.runtime)
            implementation(libs.kotlinx.coroutines.test)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.sqldelight.driver.sqlite)
        }
        listOf("iosArm64Test", "iosSimulatorArm64Test").forEach { name ->
            getByName(name).dependencies {
                implementation(libs.sqldelight.driver.native)
            }
        }
    }
}
