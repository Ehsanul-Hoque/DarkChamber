package dev.ehsanfahad.darkchamber.core.logging

import dev.ehsanfahad.darkchamber.core.model.VaultError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Hard rule #4: logs carry identifiers/sizes/error-codes only — never a cause message,
 * a path, an id, or any content derived from a vault item. [redactCause] is the boundary
 * that enforces this for every [VaultError] before it reaches a log sink.
 */
class LoggingTest {
    @Test
    fun crypto_cases_redact_to_their_stable_code() {
        assertEquals("Crypto.IntegrityFailure", redactCause(VaultError.Crypto.IntegrityFailure))
        assertEquals("Crypto.UnsupportedFormatVersion", redactCause(VaultError.Crypto.UnsupportedFormatVersion))
        assertEquals("Crypto.MalformedContainer", redactCause(VaultError.Crypto.MalformedContainer))
    }

    /**
     * Distinct codes, and not `Io`: a log that read `Io` for a full disk would hide exactly the
     * cause the error exists to name.
     */
    @Test
    fun storage_cases_redact_to_their_own_stable_code() {
        assertEquals("Storage.Full", redactCause(VaultError.Storage.Full))
        assertEquals("Storage.DestinationMissing", redactCause(VaultError.Storage.DestinationMissing))
    }

    /** Its own code, and not `Io`: a log reading `Io` for a lock would report a disk failure that never happened. */
    @Test
    fun a_stopped_read_redacts_to_its_own_code() {
        assertEquals("Stopped", redactCause(VaultError.Stopped))
    }

    @Test
    fun io_redacts_to_a_content_free_code_never_the_cause_message() {
        val secretPath = "/vault/secret.jpg"
        val redacted = redactCause(VaultError.Io(cause = Exception(secretPath)))

        assertEquals("Io", redacted)
        assertFalse(redacted.contains(secretPath), "redacted Io leaked the cause message")
        assertFalse(redacted.contains("secret"), "redacted Io leaked content")
    }

    @Test
    fun db_redacts_to_a_content_free_code_never_the_cause_message() {
        val secretSql = "SELECT enc_name FROM albums WHERE id = x'deadbeef'"
        val redacted = redactCause(VaultError.Db(cause = IllegalStateException(secretSql)))

        assertEquals("Db", redacted)
        assertFalse(redacted.contains("enc_name"), "redacted Db leaked SQL text")
        assertFalse(redacted.contains("deadbeef"), "redacted Db leaked an id/blob")
    }

    @Test
    fun unexpected_redacts_to_a_content_free_code_never_the_cause_message() {
        val secret = "/vault/note-title.txt while decrypting"
        val redacted = redactCause(VaultError.Unexpected(cause = RuntimeException(secret)))

        assertEquals("Unexpected", redacted)
        assertFalse(redacted.contains("vault"), "redacted Unexpected leaked the cause message")
    }

    @Test
    fun no_redacted_code_contains_a_digit_or_slash_that_could_be_content() {
        // A code is a fixed type token — never an id, size, path, or blob.
        val codes =
            listOf(
                redactCause(VaultError.Crypto.IntegrityFailure),
                redactCause(VaultError.Io(cause = RuntimeException("42 /tmp/x"))),
                redactCause(VaultError.Db(cause = RuntimeException("row 7"))),
            )
        codes.forEach { code ->
            assertTrue(code.none { it.isDigit() || it == '/' }, "code '$code' may carry content")
        }
    }

    @Test
    fun a_measurement_line_is_the_event_then_each_named_number() {
        assertEquals(
            "player released: chunks=12 bytes=4096",
            measurementLine("player released", "chunks" to 12L, "bytes" to 4_096L),
        )
        assertEquals("tick: ", measurementLine("tick"))
    }
}
