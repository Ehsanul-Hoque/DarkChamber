package dev.ehsanfahad.darkchamber.app

import dev.ehsanfahad.darkchamber.app.di.CatalogProvider
import dev.ehsanfahad.darkchamber.core.crypto.CryptographyKotlinEngine
import dev.ehsanfahad.darkchamber.core.db.CatalogStore
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.storage.VaultStorage
import dev.ehsanfahad.darkchamber.feature.vault.api.ShareKeep
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The fail-closed cold-open: create-vault (keystore persisted), reopen via the unlock path,
 * wrong-passphrase rejection, biometric enroll + unlock (approve/deny), and abort-on-first-Err.
 * Runs against a temp root + in-memory driver + [FakeSecureKeyStore] + [FakeBiometricAuthenticator];
 * the real Context/Documents/Keystore wiring is proven by the platform hosts.
 */
class VaultBootstrapTest {
    private val testDir = Path(SystemTemporaryDirectory, "vbt-${Random.nextULong()}")
    private val vaultBase = Path(testDir, "vault")

    // One keystore per test instance — the real platform key persists across app launches, so every
    // bootstrap() over the same root shares it (a fresh instance would model a wiped hardware key).
    private val sks = FakeSecureKeyStore()

    @AfterTest
    fun cleanup() = deleteRecursively(testDir)

    /** A bootstrap over the shared temp root, a fresh in-memory catalog, and the shared fake keystore. */
    private fun bootstrap(
        catalogProvider: CatalogProvider = CatalogProvider { CatalogStore.create(testSqlDriver()) },
        now: Long = NOW,
    ): VaultBootstrap =
        VaultBootstrap(
            rootResolver = DirectoryVaultRootResolver(vaultBase),
            engine = CryptographyKotlinEngine(),
            catalogProvider = catalogProvider,
            secureKeyStore = sks,
            nowMillis = { now },
        )

    private fun approve() = FakeBiometricAuthenticator(FakeBiometricAuthenticator.Mode.Approve)

    @Test
    fun createVault_persists_the_keystore_and_returns_a_recovery_key() {
        val created = bootstrap().createVault(passphrase())
        assertTrue(created is Outcome.Ok, "create failed: $created")
        assertTrue(created.value.recoveryKey.isNotBlank(), "recovery key must be shown")
        created.value.vault.session
            .close()
        assertTrue(SystemFileSystem.exists(Path(Path(vaultBase, "keys"), "mk.wrapped")), "keystore not persisted")
    }

    @Test
    fun create_then_unlock_via_passphrase() {
        bootstrap().createVault(passphrase()).let {
            assertTrue(it is Outcome.Ok, "create failed: $it")
            it.value.vault.session
                .close()
        }
        val reopened = bootstrap().unlock(passphrase())
        assertTrue(reopened is Outcome.Ok, "reopen failed: $reopened")
        reopened.value.session.close()
    }

    @Test
    fun unlock_rejects_a_wrong_passphrase() {
        bootstrap().createVault(passphrase()).let {
            assertTrue(it is Outcome.Ok)
            it.value.vault.session
                .close()
        }
        val wrong = bootstrap().unlock("not-the-passphrase".encodeToByteArray())
        assertTrue(wrong is Outcome.Err, "wrong passphrase should not unlock")
        assertTrue(wrong.error is VaultError.Crypto, "wrong passphrase should be a crypto error")
    }

    @Test
    fun a_wrong_passphrase_does_not_open_the_catalog() {
        // Seed a vault with a real catalog.
        bootstrap().createVault(passphrase()).let {
            assertTrue(it is Outcome.Ok)
            it.value.vault.session
                .close()
        }
        // The catalog is opened only after the secret verifies — a wrong passphrase must reject
        // before this provider is ever invoked (else the driver would leak, one per attempt).
        val exploding = CatalogProvider { error("catalog opened on a wrong-passphrase unlock — driver leak") }
        val wrong = bootstrap(catalogProvider = exploding).unlock("nope".encodeToByteArray())
        assertTrue(wrong is Outcome.Err, "wrong passphrase must not unlock")
        assertTrue(wrong.error is VaultError.Crypto, "must fail on crypto, before the catalog is touched")
    }

    @Test
    fun create_enroll_then_unlock_with_biometric_approve() =
        runTest {
            val created = bootstrap().createVault(passphrase())
            assertTrue(created is Outcome.Ok)
            val boot = bootstrap()
            // enroll on a fresh boot over the same root (reads the persisted keystore)
            val unlocked = boot.unlock(passphrase())
            assertTrue(unlocked is Outcome.Ok)
            assertTrue(boot.enrollBiometric(unlocked.value, approve()) is Outcome.Ok, "enroll failed")
            unlocked.value.session.close()

            val viaBio = bootstrap().unlockWithBiometric(approve())
            assertTrue(viaBio is Outcome.Ok, "biometric unlock failed: $viaBio")
            viaBio.value.session.close()
            created.value.vault.session
                .close()
        }

    @Test
    fun unlock_with_biometric_denied_is_an_auth_error() =
        runTest {
            val created = bootstrap().createVault(passphrase())
            assertTrue(created is Outcome.Ok)
            val boot = bootstrap()
            val unlocked = boot.unlock(passphrase())
            assertTrue(unlocked is Outcome.Ok)
            assertTrue(boot.enrollBiometric(unlocked.value, approve()) is Outcome.Ok)
            unlocked.value.session.close()

            val deny = FakeBiometricAuthenticator(FakeBiometricAuthenticator.Mode.Deny)
            val viaBio = bootstrap().unlockWithBiometric(deny)
            assertTrue(viaBio is Outcome.Err, "a denied prompt must not unlock")
            assertTrue(viaBio.error is VaultError.Auth, "a denied prompt is an Auth error")
            created.value.vault.session
                .close()
        }

    @Test
    fun unlock_with_biometric_without_enrollment_is_malformed() =
        runTest {
            bootstrap().createVault(passphrase()).let {
                assertTrue(it is Outcome.Ok)
                it.value.vault.session
                    .close()
            }
            // No hardware slot enrolled — the hardware path has nothing to open.
            val viaBio = bootstrap().unlockWithBiometric(approve())
            assertTrue(viaBio is Outcome.Err)
            assertTrue(viaBio.error is VaultError.Crypto.MalformedContainer)
        }

    @Test
    fun createVault_aborts_on_the_first_error_a_failing_catalog() {
        val failing = CatalogProvider { Outcome.Err(VaultError.Db(IllegalStateException("catalog down"))) }
        val outcome = bootstrap(catalogProvider = failing).createVault(passphrase())

        assertTrue(outcome is Outcome.Err, "a failing catalog must abort the open")
        assertTrue(outcome.error is VaultError.Db)
        // Aborted before any keystore was written — no half-open vault.
        assertTrue(
            !SystemFileSystem.exists(Path(Path(vaultBase, "keys"), "mk.wrapped")),
            "half-open vault left a keystore",
        )
    }

    /**
     * A cold open wipes `tmp/`. Lock-time purging alone is not enough: a process killed mid-import
     * leaves the import's spilled plaintext copy behind with no lock to clean it up, and
     * docs/THREAT_MODEL.md promises only ciphertext on a locked or powered-off device.
     */
    @Test
    fun a_cold_open_purges_leftover_plaintext_scratch() =
        runTest {
            bootstrap().createVault(passphrase()).let {
                assertTrue(it is Outcome.Ok)
                it.value.vault.session
                    .close()
            }
            // Stand in for a spill that outlived its import because the process was killed.
            val orphan = Path(Path(vaultBase, "tmp"), "scratch-orphan")
            SystemFileSystem.sink(orphan).buffered().use { it.writeString("plaintext that must not survive") }
            assertTrue(SystemFileSystem.exists(orphan))

            assertTrue(bootstrap().probe() is Outcome.Ok, "the lock-screen probe is the launch-time cold open")
            assertTrue(!SystemFileSystem.exists(orphan), "scratch must not survive a cold open")

            // And the same on the unlock path, which is a cold open too.
            SystemFileSystem.sink(orphan).buffered().use { it.writeString("still must not survive") }
            val reopened = bootstrap().unlock(passphrase())
            assertTrue(reopened is Outcome.Ok, "reopen failed: $reopened")
            reopened.value.session.close()
            assertTrue(!SystemFileSystem.exists(orphan), "scratch must not survive an unlock")
        }

    /** A vault, plus one shared copy whose deadline is [deadline]; answers the copy's path. */
    private fun vaultWithSharedCopy(deadline: Long): Path {
        bootstrap().createVault(passphrase()).let {
            assertTrue(it is Outcome.Ok)
            it.value.vault.session
                .close()
        }
        val copies = VaultStorage(vaultBase).sharedCopies
        val copy = (copies.beginShare().create("shared.jpg") as Outcome.Ok).value
        copy.sink().buffered().use { it.writeString("plaintext handed to another app") }
        copies.setDeadline(deadline)
        return copy.path
    }

    @Test
    fun a_cold_open_deletes_shared_copies_past_their_deadline() {
        val copy = vaultWithSharedCopy(deadline = NOW)

        assertTrue(bootstrap(now = NOW).probe() is Outcome.Ok)

        assertTrue(!SystemFileSystem.exists(copy), "a copy past its deadline must not survive the next start")
    }

    /**
     * A share locks the vault the moment an app is picked, and the receiving app may read after that — so neither
     * the lock screen's probe nor the unlock that usually follows may touch a copy still inside its deadline.
     */
    @Test
    fun a_cold_open_and_an_unlock_leave_copies_still_inside_their_deadline() {
        val copy = vaultWithSharedCopy(deadline = NOW + 60_000L)

        assertTrue(bootstrap(now = NOW).probe() is Outcome.Ok)
        assertTrue(SystemFileSystem.exists(copy), "the probe emptied a share in progress")
        val reopened = bootstrap(now = NOW).unlock(passphrase())
        assertTrue(reopened is Outcome.Ok, "reopen failed: $reopened")
        reopened.value.session.close()
        assertTrue(SystemFileSystem.exists(copy), "the unlock emptied a share in progress")
    }

    @Test
    fun an_unlock_deletes_shared_copies_past_their_deadline_too() {
        val copy = vaultWithSharedCopy(deadline = NOW)

        val reopened = bootstrap(now = NOW + 1L).unlock(passphrase())
        assertTrue(reopened is Outcome.Ok, "reopen failed: $reopened")
        reopened.value.session.close()

        assertTrue(!SystemFileSystem.exists(copy))
    }

    /**
     * The clock set back after a share: its deadline now looks further away than any share keeps its copies. "Any
     * share" is the dialog's own longest choice — one number, so the two cannot drift apart.
     */
    @Test
    fun a_deadline_further_away_than_the_longest_keep_is_not_believed() {
        val longest = ShareKeep.longest.inWholeMilliseconds
        val kept = vaultWithSharedCopy(deadline = NOW + longest)
        assertTrue(bootstrap(now = NOW).probe() is Outcome.Ok)
        assertTrue(SystemFileSystem.exists(kept), "the longest keep itself is genuine")

        val copy = vaultWithSharedCopyAgain(deadline = NOW + longest + 1L)
        assertTrue(bootstrap(now = NOW).probe() is Outcome.Ok)

        assertTrue(!SystemFileSystem.exists(copy), "a deadline past the longest keep must not be believed")
    }

    /** Another copy into the existing vault (no second create). */
    private fun vaultWithSharedCopyAgain(deadline: Long): Path {
        val copies = VaultStorage(vaultBase).sharedCopies
        val copy = (copies.beginShare().create("again.jpg") as Outcome.Ok).value
        copy.sink().buffered().use { it.writeString("more plaintext") }
        copies.setDeadline(deadline)
        return copy.path
    }

    @Test
    fun an_unusable_shared_area_does_not_block_the_open() {
        bootstrap().createVault(passphrase()).let {
            assertTrue(it is Outcome.Ok)
            it.value.vault.session
                .close()
        }
        val area = Path(vaultBase, "shared")
        SystemFileSystem.delete(area)
        SystemFileSystem.sink(area).buffered().use { it.writeString("not a folder") }

        assertTrue(bootstrap().probe() is Outcome.Ok, "best effort, like the tmp/ purge")
    }

    private fun passphrase(): ByteArray = "correct-horse-battery".encodeToByteArray()

    private fun deleteRecursively(path: Path) {
        val md = SystemFileSystem.metadataOrNull(path) ?: return
        if (md.isDirectory) for (child in SystemFileSystem.list(path)) deleteRecursively(child)
        SystemFileSystem.delete(path, mustExist = false)
    }

    private companion object {
        const val NOW = 1_796_750_000_000L
    }
}
