package dev.ehsanfahad.darkchamber.app.ui

import dev.ehsanfahad.darkchamber.app.resources.Res
import dev.ehsanfahad.darkchamber.app.resources.albums
import dev.ehsanfahad.darkchamber.app.resources.biometric_offer
import dev.ehsanfahad.darkchamber.app.resources.biometric_prompt_cancel
import dev.ehsanfahad.darkchamber.app.resources.biometric_prompt_reason
import dev.ehsanfahad.darkchamber.app.resources.biometric_prompt_title
import dev.ehsanfahad.darkchamber.app.resources.copy_key
import dev.ehsanfahad.darkchamber.app.resources.create_explanation
import dev.ehsanfahad.darkchamber.app.resources.create_vault
import dev.ehsanfahad.darkchamber.app.resources.crumb_separator
import dev.ehsanfahad.darkchamber.app.resources.dismiss
import dev.ehsanfahad.darkchamber.app.resources.enable_biometrics
import dev.ehsanfahad.darkchamber.app.resources.error_biometric_canceled
import dev.ehsanfahad.darkchamber.app.resources.error_biometric_failed
import dev.ehsanfahad.darkchamber.app.resources.error_biometric_unavailable
import dev.ehsanfahad.darkchamber.app.resources.error_create_failed
import dev.ehsanfahad.darkchamber.app.resources.error_hardware_invalidated
import dev.ehsanfahad.darkchamber.app.resources.error_probe_failed
import dev.ehsanfahad.darkchamber.app.resources.error_wrong_passphrase
import dev.ehsanfahad.darkchamber.app.resources.key_copied
import dev.ehsanfahad.darkchamber.app.resources.key_saved
import dev.ehsanfahad.darkchamber.app.resources.lock
import dev.ehsanfahad.darkchamber.app.resources.not_now
import dev.ehsanfahad.darkchamber.app.resources.or_use_passphrase
import dev.ehsanfahad.darkchamber.app.resources.passphrase
import dev.ehsanfahad.darkchamber.app.resources.recovery_explanation
import dev.ehsanfahad.darkchamber.app.resources.title_create
import dev.ehsanfahad.darkchamber.app.resources.title_enable_biometric
import dev.ehsanfahad.darkchamber.app.resources.title_recovery
import dev.ehsanfahad.darkchamber.app.resources.title_unlock
import dev.ehsanfahad.darkchamber.app.resources.unfiled
import dev.ehsanfahad.darkchamber.app.resources.unlock
import dev.ehsanfahad.darkchamber.app.resources.unlock_with_biometrics
import dev.ehsanfahad.darkchamber.app.resources.vault
import dev.ehsanfahad.darkchamber.app.resources.vault_unlocked
import dev.ehsanfahad.darkchamber.app.root.LockError
import dev.ehsanfahad.darkchamber.app.root.LockStep
import dev.ehsanfahad.darkchamber.core.designsystem.Copy

/**
 * The app's own lines — the lock screens, the bar above the vault, the notices over it, the system
 * biometric prompt — in one place a test can read. Each returns the [Copy] a state calls for; the
 * words are in this module's `strings.xml`, and the screens resolve them. Honest, plain copy
 * (docs/DESIGN.md §11; hard rule 6): nothing here promises more than the code does.
 *
 * detekt's function count is suppressed: one function per line is the point of the object — every
 * line in one place a test reads — and splitting it to meet a count would scatter one screen's words.
 */
@Suppress("TooManyFunctions")
internal object AppFormat {
    /** The gate's title for each step. */
    fun title(step: LockStep): Copy =
        when (step) {
            is LockStep.Create -> Copy.Text(Res.string.title_create)
            is LockStep.Recovery -> Copy.Text(Res.string.title_recovery)
            is LockStep.EnableBiometric -> Copy.Text(Res.string.title_enable_biometric)
            is LockStep.Unlock -> Copy.Text(Res.string.title_unlock)
        }

    fun createExplanation(): Copy = Copy.Text(Res.string.create_explanation)

    fun passphraseLabel(): Copy = Copy.Text(Res.string.passphrase)

    fun createVault(): Copy = Copy.Text(Res.string.create_vault)

    /**
     * "Write it down" leads, and stays: copying is an addition, not a replacement. A clipboard is not
     * somewhere safe, and this key is the only way back into the vault.
     */
    fun recoveryExplanation(): Copy = Copy.Text(Res.string.recovery_explanation)

    /**
     * Secondary, and kept apart from [keySaved]: copying the key is not the same act as having saved
     * it, and the two must not be confusable.
     */
    fun copyKey(): Copy = Copy.Text(Res.string.copy_key)

    /**
     * Exactly what happens, and nothing more (hard rule 6). Not "copied securely" — the clipboard is
     * readable by other apps, and on Android the clear needs this app to still be running. "About a
     * minute" is a description, not a promise.
     */
    fun keyCopied(): Copy = Copy.Text(Res.string.key_copied)

    fun keySaved(): Copy = Copy.Text(Res.string.key_saved)

    fun biometricOffer(): Copy = Copy.Text(Res.string.biometric_offer)

    fun enableBiometrics(): Copy = Copy.Text(Res.string.enable_biometrics)

    fun notNow(): Copy = Copy.Text(Res.string.not_now)

    fun unlockWithBiometrics(): Copy = Copy.Text(Res.string.unlock_with_biometrics)

    fun orUsePassphrase(): Copy = Copy.Text(Res.string.or_use_passphrase)

    fun unlock(): Copy = Copy.Text(Res.string.unlock)

    /** Honest, plain error copy (docs/DESIGN.md §11; hard rule 6). */
    fun error(error: LockError): Copy =
        when (error) {
            LockError.WrongPassphrase -> Copy.Text(Res.string.error_wrong_passphrase)
            LockError.BiometricCanceled -> Copy.Text(Res.string.error_biometric_canceled)
            LockError.BiometricUnavailable -> Copy.Text(Res.string.error_biometric_unavailable)
            LockError.BiometricFailed -> Copy.Text(Res.string.error_biometric_failed)
            LockError.HardwareInvalidated -> Copy.Text(Res.string.error_hardware_invalidated)
            LockError.CreateFailed -> Copy.Text(Res.string.error_create_failed)
            LockError.ProbeFailed -> Copy.Text(Res.string.error_probe_failed)
        }

    /** The open aperture beside the vault's name, read aloud. */
    fun vaultUnlockedDescription(): Copy = Copy.Text(Res.string.vault_unlocked)

    fun vaultName(): Copy = Copy.Text(Res.string.vault)

    /** The same word the entry point that leads here uses, and the one the feature's own copy uses. */
    fun albums(): Copy = Copy.Text(Res.string.albums)

    /** As the delete and filing copy names it — the items in no album, not a place of their own. */
    fun unfiled(): Copy = Copy.Text(Res.string.unfiled)

    fun lock(): Copy = Copy.Text(Res.string.lock)

    /**
     * Between the vault's name and the listing below it. A path separator, because that is what the
     * row is: where you are, read left to right.
     */
    fun crumbSeparator(): Copy = Copy.Text(Res.string.crumb_separator)

    fun dismiss(): Copy = Copy.Text(Res.string.dismiss)

    /**
     * The system biometric prompt's lines, which the platform authenticators show. The way out is
     * the passphrase, and the button says so.
     */
    fun biometricPrompt(): BiometricPromptCopy =
        BiometricPromptCopy(
            title = Copy.Text(Res.string.biometric_prompt_title),
            reason = Copy.Text(Res.string.biometric_prompt_reason),
            cancel = Copy.Text(Res.string.biometric_prompt_cancel),
        )
}

/**
 * The system biometric prompt's three lines: its [title], the [reason] it asks (Android's subtitle,
 * iOS's localized reason), and the [cancel] button that goes back to the passphrase.
 */
internal data class BiometricPromptCopy(
    val title: Copy,
    val reason: Copy,
    val cancel: Copy,
)
