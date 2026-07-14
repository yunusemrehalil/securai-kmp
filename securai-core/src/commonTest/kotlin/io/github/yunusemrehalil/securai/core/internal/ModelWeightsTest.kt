package io.github.yunusemrehalil.securai.core.internal

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ModelWeightsTest {
    /** Little-endian writer mirroring the SCRA1 layout, for synthetic test blobs. */
    private class BlobWriter {
        private val bytes = ArrayList<Byte>()

        fun ascii(text: String) = apply { text.forEach { bytes.add(it.code.toByte()) } }

        fun i32(value: Int) =
            apply {
                bytes.add((value and 0xFF).toByte())
                bytes.add((value ushr 8 and 0xFF).toByte())
                bytes.add((value ushr 16 and 0xFF).toByte())
                bytes.add((value ushr 24 and 0xFF).toByte())
            }

        fun f32(vararg values: Float) = apply { values.forEach { i32(it.toRawBits()) } }

        fun build(): ByteArray = bytes.toByteArray()
    }

    private val embedding = floatArrayOf(0.1f, -0.2f, 0.3f, -0.4f, 0.5f, -0.6f) // [3, 2]
    private val dense1Weight = floatArrayOf(1.0f, 2.0f, 3.0f, 4.0f) // [2, 2]
    private val dense1Bias = floatArrayOf(-1.5f, 2.5f) // [2]
    private val dense2Weight = floatArrayOf(0.25f, -0.75f, 1.25f, -1.75f) // [2, 2]
    private val dense2Bias = floatArrayOf(7.0f, -7.0f) // [2]

    /** V=3, D=2, S=4, C=2 — 21-byte header + 18 floats = 93 bytes. */
    private fun syntheticBlob(): ByteArray =
        BlobWriter()
            .ascii("SCRA1")
            .i32(3)
            .i32(2)
            .i32(4)
            .i32(2)
            .f32(*embedding)
            .f32(*dense1Weight)
            .f32(*dense1Bias)
            .f32(*dense2Weight)
            .f32(*dense2Bias)
            .build()

    @Test
    fun syntheticBlobRoundTrips() {
        val weights = ModelWeights.parse(syntheticBlob())

        assertEquals(3, weights.vocabSize)
        assertEquals(2, weights.embedDim)
        assertEquals(4, weights.seqLen)
        assertEquals(2, weights.numClasses)
        assertContentEquals(embedding, weights.embedding)
        assertContentEquals(dense1Weight, weights.dense1Weight)
        assertContentEquals(dense1Bias, weights.dense1Bias)
        assertContentEquals(dense2Weight, weights.dense2Weight)
        assertContentEquals(dense2Bias, weights.dense2Bias)
    }

    @Test
    fun rejectsBadMagic() {
        val blob = syntheticBlob()
        blob[0] = 'X'.code.toByte()
        val failure = assertFailsWith<IllegalStateException> { ModelWeights.parse(blob) }
        assertTrue("magic" in failure.message!!, failure.message)
    }

    @Test
    fun rejectsTruncatedBlob() {
        val blob = syntheticBlob()
        val failure =
            assertFailsWith<IllegalStateException> {
                ModelWeights.parse(blob.copyOf(blob.size - 4))
            }
        assertTrue("size mismatch" in failure.message!!, failure.message)
    }

    @Test
    fun rejectsTrailingBytes() {
        val failure =
            assertFailsWith<IllegalStateException> {
                ModelWeights.parse(syntheticBlob() + byteArrayOf(0, 0, 0, 0))
            }
        assertTrue("size mismatch" in failure.message!!, failure.message)
    }

    @Test
    fun rejectsInvalidDimensions() {
        val blob =
            BlobWriter()
                .ascii("SCRA1")
                .i32(-3)
                .i32(2)
                .i32(4)
                .i32(2)
                .f32(*embedding)
                .f32(*dense1Weight)
                .f32(*dense1Bias)
                .f32(*dense2Weight)
                .f32(*dense2Bias)
                .build()
        val failure = assertFailsWith<IllegalStateException> { ModelWeights.parse(blob) }
        assertTrue("invalid model dimensions" in failure.message!!, failure.message)
    }

    @Test
    fun rejectsDataShorterThanHeader() {
        val failure =
            assertFailsWith<IllegalStateException> {
                ModelWeights.parse(byteArrayOf(0x53, 0x43, 0x52))
            }
        assertTrue("too short" in failure.message!!, failure.message)
    }

    /**
     * Structural validation of the real embedded model. Deliberately retrain-proof: it
     * asserts internal consistency and finiteness, not the current model's exact
     * dimensions — those live in model/manifest.json.
     */
    @Test
    fun embeddedModelParses() {
        val weights = ModelWeights.parse(ModelData.modelBytes())

        assertTrue(weights.vocabSize > 3, "vocab must be larger than the special tokens")
        assertTrue(weights.seqLen > 1, "seqLen must fit <START> plus at least one token")
        assertTrue(weights.numClasses >= 2, "classifier needs at least two classes")
        assertEquals(weights.vocabSize * weights.embedDim, weights.embedding.size)

        for (array in listOf(
            weights.embedding,
            weights.dense1Weight,
            weights.dense1Bias,
            weights.dense2Weight,
            weights.dense2Bias,
        )) {
            for (value in array) {
                assertTrue(value.isFinite(), "non-finite weight in embedded model")
            }
        }
    }
}
