package dev.ehsanfahad.darkchamber.core.vault

import dev.ehsanfahad.darkchamber.core.crypto.CryptoEngine
import dev.ehsanfahad.darkchamber.core.crypto.CryptographyKotlinEngine
import dev.ehsanfahad.darkchamber.core.crypto.DchmCodec
import dev.ehsanfahad.darkchamber.core.crypto.DefaultKeyDerivation
import dev.ehsanfahad.darkchamber.core.crypto.PassphraseKdfProfile
import dev.ehsanfahad.darkchamber.core.crypto.VaultSession
import dev.ehsanfahad.darkchamber.core.db.CatalogStore
import dev.ehsanfahad.darkchamber.core.model.Outcome
import dev.ehsanfahad.darkchamber.core.model.VaultError
import dev.ehsanfahad.darkchamber.core.storage.VaultStorage
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import kotlin.random.Random
import kotlin.random.nextULong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * A whole-file read ([VaultObjects.openObject]) stops when the vault locks — within the chunk it is reading, with
 * nothing past it reaching the sink — against the real codec, storage and catalog. The codec's engine records every
 * key it decrypts with: each one is a raw DEK, which must be zeroed once the read is over, however it ended.
 */
class VaultOpenObjectStopTest {
    private val testDir = Path(SystemTemporaryDirectory, "oost-${Random.nextULong()}")
    private val engine = CryptographyKotlinEngine()
    private val cheapKdf = PassphraseKdfProfile.Argon2id(memoryKib = 256, iterations = 1, parallelism = 1)

    @AfterTest
    fun cleanup() = deleteRecursively(testDir)

    /** The codec's engine, recording each key it opens a chunk or header with — the raw DEKs, as arrays. */
    private class KeyRecordingEngine(
        private val real: CryptoEngine,
    ) : CryptoEngine by real {
        val keys = mutableListOf<ByteArray>()

        override fun aeadOpen(
            key: ByteArray,
            nonce: ByteArray,
            aad: ByteArray,
            ciphertext: ByteArray,
        ): Outcome<ByteArray> {
            keys += key
            return real.aeadOpen(key, nonce, aad, ciphertext)
        }
    }

    /** A sink keeping what it is given, and calling [onWrite] after each write. */
    private class WatchingSink(
        private val onWrite: () -> Unit = {},
    ) : RawSink {
        val received = Buffer()

        override fun write(
            source: Buffer,
            byteCount: Long,
        ) {
            received.write(source, byteCount)
            onWrite()
        }

        override fun flush() = Unit

        override fun close() = Unit
    }

    private val codecEngine = KeyRecordingEngine(engine)
    private val session: VaultSession =
        VaultSession
            .createVault(engine, DefaultKeyDerivation(engine), "correct horse battery".encodeToByteArray(), cheapKdf)
            .session

    private val objects: VaultObjects =
        run {
            SystemFileSystem.createDirectories(testDir)
            VaultObjects(
                session,
                VaultStorage(testDir),
                (CatalogStore.create(testSqlDriver()) as Outcome.Ok).value,
                DchmCodec(codecEngine),
                clock = { 42L },
                random = Random(11).let { rng -> { n -> rng.nextBytes(n) } },
            )
        }

    // Each chunk is two of the codec's 8 KiB buffer refills, so a check made per refill lands inside a chunk.
    private val chunk = 16 * 1024

    // Three chunks; every byte says where it sits.
    private val data = ByteArray(3 * chunk) { (it * 7 + 3).toByte() }

    private val id: ByteArray by lazy {
        val stored =
            objects.importObject(
                kind = 0,
                name = "n",
                mime = "application/octet-stream",
                chunkSize = chunk,
                openSource = { Buffer().apply { write(data.copyOf()) } },
            )
        assertIs<Outcome.Ok<ByteArray>>(stored).value
    }

    @Test
    fun a_read_nothing_stops_delivers_the_whole_file() {
        val sink = WatchingSink()
        assertEquals(Outcome.Ok(Unit), objects.openObject(id, sink))
        assertContentEquals(data, sink.received.readByteArray())
    }

    @Test
    fun a_lock_during_the_read_stops_it_after_the_chunk_it_was_reading() {
        val id = id
        val sink = WatchingSink(onWrite = { session.close() })

        val result = objects.openObject(id, sink)

        assertEquals(Outcome.Err(VaultError.Stopped), result)
        // The first chunk reached the sink — that write is what locked — and nothing after it did.
        assertContentEquals(data.copyOfRange(0, chunk), sink.received.readByteArray())
    }

    @Test
    fun the_key_is_zeroed_after_a_stopped_read() {
        val id = id
        codecEngine.keys.clear()
        objects.openObject(id, WatchingSink(onWrite = { session.close() }))

        assertTrue(codecEngine.keys.isNotEmpty())
        assertTrue(codecEngine.keys.all { key -> key.all { it == 0.toByte() } })
    }

    @Test
    fun a_caller_that_stops_wanting_the_read_stops_it_after_the_chunk_and_the_vault_stays_open() {
        val id = id
        var wanted = true
        val sink = WatchingSink(onWrite = { wanted = false })

        val result = objects.openObject(id, sink, stillWanted = { wanted })

        assertEquals(Outcome.Err(VaultError.Stopped), result)
        assertContentEquals(data.copyOfRange(0, chunk), sink.received.readByteArray())
        assertTrue(session.isOpen)
    }

    @Test
    fun a_read_no_longer_wanted_before_it_starts_delivers_nothing() {
        val id = id
        val sink = WatchingSink()

        val result = objects.openObject(id, sink, stillWanted = { false })

        assertEquals(Outcome.Err(VaultError.Stopped), result)
        assertEquals(0L, sink.received.size)
    }

    @Test
    fun a_sink_that_fails_is_an_I_O_failure_and_not_a_stop() {
        val id = id
        val failing = IOException("disk gone")
        val sink = WatchingSink(onWrite = { throw failing })

        val result = objects.openObject(id, sink)

        assertEquals(Outcome.Err(VaultError.Io(failing)), result)
    }

    @Test
    fun a_read_after_the_vault_locks_is_an_Err_not_a_throw() {
        val id = id
        session.close()
        val sink = WatchingSink()

        val result = runCatching { objects.openObject(id, sink) }.getOrNull()

        assertEquals(Outcome.Err(VaultError.Stopped), result)
        assertEquals(0L, sink.received.size)
    }
}
