package dev.ehsanfahad.darkchamber.app.ui

import dev.ehsanfahad.darkchamber.app.root.LockError
import dev.ehsanfahad.darkchamber.app.root.LockStep
import dev.ehsanfahad.darkchamber.core.designsystem.resolve
import dev.ehsanfahad.darkchamber.core.testing.ResourceTest
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The lock screens', the vault bar's and the biometric prompt's words, as a user reads them. Each
 * expectation is the English the screen shows; a change to the strings that changes it fails here.
 */
class AppFormatTest : ResourceTest() {
    @Test
    fun each_step_of_the_gate_has_its_title() =
        runTest {
            assertEquals("Create your vault", AppFormat.title(LockStep.Create).resolve())
            assertEquals("Save your recovery key", AppFormat.title(LockStep.Recovery("key")).resolve())
            assertEquals("Unlock with biometrics?", AppFormat.title(LockStep.EnableBiometric).resolve())
            assertEquals("Unlock", AppFormat.title(LockStep.Unlock).resolve())
        }

    @Test
    fun creating_a_vault_says_the_passphrase_cannot_be_reset() =
        runTest {
            assertEquals(
                "Choose a passphrase. It is the only way in besides your recovery key — we can't reset it.",
                AppFormat.createExplanation().resolve(),
            )
            assertEquals("Passphrase", AppFormat.passphraseLabel().resolve())
            assertEquals("Create vault", AppFormat.createVault().resolve())
        }

    /** "Write it down" leads: copying is an addition, and a clipboard is not somewhere safe. */
    @Test
    fun the_recovery_key_step_says_what_losing_it_costs() =
        runTest {
            assertEquals(
                "This is the only way to reach your vault if you forget your passphrase or replace this device. " +
                    "Write it down and store it somewhere safe — if you lose it, your data is gone. " +
                    "We never see it and can't recover it.",
                AppFormat.recoveryExplanation().resolve(),
            )
            assertEquals("Copy", AppFormat.copyKey().resolve())
            assertEquals("I've saved it", AppFormat.keySaved().resolve())
        }

    /** Exactly what copying does: the clipboard is readable by other apps, so nothing about safety. */
    @Test
    fun a_copied_key_is_described_and_never_called_secure() =
        runTest {
            val copied = AppFormat.keyCopied().resolve()
            assertEquals(
                "Copied. It clears from the clipboard in about a minute — paste it somewhere safe now.",
                copied,
            )
            assertFalse("secure" in copied.lowercase(), copied)
        }

    @Test
    fun the_biometric_offer_says_the_passphrase_still_works() =
        runTest {
            assertEquals(
                "Use Face or fingerprint to unlock next time. Your passphrase still works, and you can turn this off later.",
                AppFormat.biometricOffer().resolve(),
            )
            assertEquals("Enable biometrics", AppFormat.enableBiometrics().resolve())
            assertEquals("Not now", AppFormat.notNow().resolve())
        }

    @Test
    fun the_unlock_step_offers_biometrics_then_the_passphrase() =
        runTest {
            assertEquals("Unlock with biometrics", AppFormat.unlockWithBiometrics().resolve())
            assertEquals("or use your passphrase", AppFormat.orUsePassphrase().resolve())
            assertEquals("Unlock", AppFormat.unlock().resolve())
        }

    @Test
    fun each_error_reads_as_written() =
        runTest {
            val expected =
                mapOf(
                    LockError.WrongPassphrase to "That passphrase didn't work. Try again.",
                    LockError.BiometricCanceled to "Biometric unlock was canceled. Use your passphrase or try again.",
                    LockError.BiometricUnavailable to "Biometrics aren't available. Use your passphrase.",
                    LockError.BiometricFailed to
                        "Biometric unlock didn't work this time. Try again or use your passphrase.",
                    LockError.HardwareInvalidated to
                        "Your biometrics changed, so biometric unlock is disabled. Unlock with your passphrase, then re-enable it.",
                    LockError.CreateFailed to "Couldn't create the vault. Please try again.",
                    LockError.ProbeFailed to "Couldn't open the vault storage. Unlock with your passphrase.",
                )
            assertEquals(LockError.entries.toSet(), expected.keys, "every error has its line")
            for ((error, line) in expected) assertEquals(line, AppFormat.error(error).resolve(), "$error")
        }

    /** No error claims more than the code knows (hard rule 6): no tampering, no data loss. */
    @Test
    fun no_error_names_a_cause_it_cannot_know() =
        runTest {
            for (error in LockError.entries) {
                val line = AppFormat.error(error).resolve().lowercase()
                for (claim in listOf("tamper", "corrupt", "attack", "lost", "deleted")) {
                    assertFalse(claim in line, "'$claim' in: $line")
                }
            }
        }

    @Test
    fun the_vault_bar_names_the_vault_and_its_actions() =
        runTest {
            assertEquals("Vault unlocked", AppFormat.vaultUnlockedDescription().resolve())
            assertEquals("Vault", AppFormat.vaultName().resolve())
            assertEquals("Albums", AppFormat.albums().resolve())
            assertEquals("Unfiled", AppFormat.unfiled().resolve())
            assertEquals("Lock", AppFormat.lock().resolve())
            assertEquals("/", AppFormat.crumbSeparator().resolve())
            assertEquals("Dismiss", AppFormat.dismiss().resolve())
        }

    /** The system prompt: what it unlocks, why, and the way out — which is the passphrase. */
    @Test
    fun the_biometric_prompt_names_the_app_and_the_way_out() =
        runTest {
            val prompt = AppFormat.biometricPrompt()
            assertEquals("Unlock DarkChamber", prompt.title.resolve())
            assertEquals("Confirm it's you to open your vault", prompt.reason.resolve())
            assertEquals("Use passphrase", prompt.cancel.resolve())
            assertTrue(prompt.cancel.resolve().contains("passphrase"), "the way out is the passphrase")
        }
}
