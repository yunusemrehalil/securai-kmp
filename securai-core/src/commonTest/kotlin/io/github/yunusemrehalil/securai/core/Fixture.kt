package io.github.yunusemrehalil.securai.core

import io.github.yunusemrehalil.securai.core.internal.BinaryReader

/**
 * One parity case: an input [text], the token ids the Kotlin tokenizer must produce, and
 * the reference (post-softmax) [scores] the engine must reproduce. Produced by the
 * export notebook and proven against the MediaPipe oracle (see `model/README.md`,
 * format `SCFX1`).
 */
internal class Fixture(
    val text: String,
    val tokenIds: IntArray,
    val scores: FloatArray,
)

/** Decodes the fixtures embedded by `:securai-core:generateFixtures`. */
internal object FixtureReader {
    /** Returns an empty list when the build embedded no fixtures (`model/fixtures.json` absent). */
    fun load(): List<Fixture> {
        val bytes = FixturesData.bytes()
        if (bytes.isEmpty()) return emptyList()

        val reader = BinaryReader(bytes)
        reader.expectMagic("SCFX1")
        val count = reader.readU32()
        return List(count) {
            val text = reader.readUtf8(reader.readU32())
            val tokenIds = IntArray(reader.readU32()) { reader.readI32() }
            val scores = FloatArray(reader.readU32()) { reader.readF32() }
            Fixture(text, tokenIds, scores)
        }
    }
}
