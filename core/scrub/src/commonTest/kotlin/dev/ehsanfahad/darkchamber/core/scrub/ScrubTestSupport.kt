package dev.ehsanfahad.darkchamber.core.scrub

import dev.ehsanfahad.darkchamber.core.model.Outcome
import kotlinx.io.Buffer
import kotlinx.io.readByteArray
import kotlin.test.assertIs
import kotlin.test.fail

/** A JPEG fixture from `fixtures/jpeg/` (tool-made; fixtures/README.md says how). */
internal fun jpeg(name: String): ByteArray = Fixtures.bytes("jpeg/$name")

/** Every JPEG fixture's name under `fixtures/`, the single-tag ones included. */
internal val jpegFixtures: List<String> get() = Fixtures.names.filter { it.startsWith("jpeg/") }

/** A PNG fixture from `fixtures/png/` (tool-made; fixtures/README.md says how). */
internal fun png(name: String): ByteArray = Fixtures.bytes("png/$name")

/** A HEIF fixture from `fixtures/heic/` (tool-made; fixtures/README.md says how). */
internal fun heic(name: String): ByteArray = Fixtures.bytes("heic/$name")

/** Every HEIF fixture's name under `fixtures/` that can be cleaned — all but `heic/refused/`. */
internal val heicFixtures: List<String>
    get() = Fixtures.names.filter { it.startsWith("heic/") && !it.startsWith("heic/refused/") }

/** A movie fixture from `fixtures/movie/` (tool-made; fixtures/README.md says how). */
internal fun movie(name: String): ByteArray = Fixtures.bytes("movie/$name")

/**
 * Every movie fixture that can be cleaned: `fixtures/movie/` but `movie/refused/`, and the recognition clips at the
 * top of `fixtures/`.
 */
internal val movieFixtures: List<String>
    get() =
        Fixtures.names.filter { it.startsWith("movie/") && !it.startsWith("movie/refused/") } +
            listOf("clip.mp4", "clip-iso5.mp4", "clip-avc1.mp4", "clip.mov", "clip.3gp", "old-qt.mov", "audio.m4a")

/** A box: a 32-bit size covering its 8-byte header and [body], then [type]. */
internal fun isoBox(
    type: String,
    body: ByteArray = ByteArray(0),
): ByteArray {
    val n = body.size + 8
    return byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()) +
        type.encodeToByteArray() + body
}

/** This array with the four letters at [at] set to [type] — a box renamed in place, nothing moved. */
internal fun ByteArray.renamed(
    at: Int,
    type: String,
): ByteArray = copyOf().also { type.encodeToByteArray().copyInto(it, at + 4) }

/** Where [text]'s bytes first appear in this array. */
internal fun ByteArray.indexOfText(text: String): Int {
    val wanted = text.encodeToByteArray()
    return (0..size - wanted.size).first { at -> wanted.indices.all { this[at + it] == wanted[it] } }
}

/** Where the box of [type] starts: the first place its four letters appear, less the size field before them. */
internal fun ByteArray.boxAt(type: String): Int = indexOfText(type) - 4

/** Every PNG fixture's name under `fixtures/`. */
internal val pngFixtures: List<String> get() = Fixtures.names.filter { it.startsWith("png/") }

/**
 * A PNG chunk: big-endian data length, [type], [data], and a CRC of 0 — the scrubber never checks a CRC (the
 * decoder does), so a constructed chunk needs no real one.
 */
internal fun pngChunk(
    type: String,
    data: ByteArray = ByteArray(0),
): ByteArray {
    val n = data.size
    return byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()) +
        type.encodeToByteArray() + data + ByteArray(4)
}

/** What [Scrubber.plan] answers for [bytes]. */
internal fun planOf(
    bytes: ByteArray,
    limits: ScrubLimits = ScrubLimits(),
    scanBuffer: Int = Scrubber.SCAN_BUFFER,
): Outcome<ScrubAnswer> = Scrubber.plan(ArraySource(bytes), limits, scanBuffer)

/** [bytes]' plan, failing the test unless the file is cleanable. */
internal fun cleanablePlan(
    bytes: ByteArray,
    scanBuffer: Int = Scrubber.SCAN_BUFFER,
    limits: ScrubLimits = ScrubLimits(),
): ScrubPlan {
    val answer = planOf(bytes, limits, scanBuffer)
    val ok = assertIs<Outcome.Ok<ScrubAnswer>>(answer)
    return assertIs<ScrubAnswer.Cleanable>(ok.value, "expected cleanable, was ${ok.value}").plan
}

/** [bytes] planned and applied: the cleaned file. */
internal fun cleaned(bytes: ByteArray): ByteArray {
    val plan = cleanablePlan(bytes)
    val out = Buffer()
    when (val applied = Scrubber.apply(plan, ArraySource(bytes), out)) {
        is Outcome.Err -> fail("apply failed: ${applied.error}")
        is Outcome.Ok -> Unit
    }
    return out.readByteArray()
}

/** [bytes] with each of [ranges] (from, until) cut out; the ranges come from an outside reading of the file. */
internal fun without(
    bytes: ByteArray,
    vararg ranges: Pair<Int, Int>,
): ByteArray {
    var out = ByteArray(0)
    var at = 0
    for ((from, until) in ranges.sortedBy { it.first }) {
        out += bytes.copyOfRange(at, from)
        at = until
    }
    return out + bytes.copyOfRange(at, bytes.size)
}

/** A plan as plain values, so two plans can be compared: each edit's range and replacement, and the categories. */
internal fun ScrubPlan.described(): Pair<List<Triple<Long, Long, List<Byte>>>, Set<ScrubCategory>> =
    edits.map { Triple(it.start, it.end, it.replacement.toList()) } to categories

/** A segment: marker 0xFF, [code], and a big-endian length covering itself and [payload]. */
internal fun segment(
    code: Int,
    payload: ByteArray = ByteArray(0),
): ByteArray {
    val length = payload.size + 2
    return byteArrayOf(0xFF.toByte(), code.toByte(), (length shr 8).toByte(), length.toByte()) + payload
}

/** [bytes] with [insert] placed at [at]. */
internal fun inserted(
    bytes: ByteArray,
    at: Int,
    insert: ByteArray,
): ByteArray = bytes.copyOfRange(0, at) + insert + bytes.copyOfRange(at, bytes.size)
