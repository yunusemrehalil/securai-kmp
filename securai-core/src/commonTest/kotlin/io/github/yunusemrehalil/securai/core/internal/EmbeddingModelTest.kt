package io.github.yunusemrehalil.securai.core.internal

import io.github.yunusemrehalil.securai.core.FixtureReader
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class EmbeddingModelTest {
    /**
     * V=3, D=2, S=2, C=2 with identity dense layers, hand-computable:
     * ids [1, 2] → rows (1,2)+(3,4) → pooled (2,3) → hidden relu(2,3)=(2,3)
     * → logits (2,3) → softmax = (1/(1+e), e/(1+e)) with e = e^1.
     */
    private fun identityModel() =
        EmbeddingModel(
            ModelWeights(
                vocabSize = 3,
                embedDim = 2,
                seqLen = 2,
                numClasses = 2,
                embedding = floatArrayOf(0f, 0f, 1f, 2f, 3f, 4f),
                dense1Weight = floatArrayOf(1f, 0f, 0f, 1f),
                dense1Bias = floatArrayOf(0f, 0f),
                dense2Weight = floatArrayOf(1f, 0f, 0f, 1f),
                dense2Bias = floatArrayOf(0f, 0f),
            ),
        )

    @Test
    fun handComputedForwardPass() {
        val scores = identityModel().scores(intArrayOf(1, 2))

        val e = kotlin.math.exp(1.0).toFloat()
        assertTrue(abs(scores[0] - 1f / (1f + e)) < 1e-6f, "scores[0]=${scores[0]}")
        assertTrue(abs(scores[1] - e / (1f + e)) < 1e-6f, "scores[1]=${scores[1]}")
    }

    @Test
    fun scoresSumToOne() {
        val scores = identityModel().scores(intArrayOf(2, 0))
        assertTrue(abs(scores[0] + scores[1] - 1f) < 1e-6f)
    }

    @Test
    fun padRowsParticipateInMean() {
        // ids [1, 0]: PAD row is (0,0) here, so pooled = (0.5, 1.0) — NOT (1, 2).
        // If the mean masked padding, scores would equal those for pooled (1,2).
        val model = identityModel()
        val withPad = model.scores(intArrayOf(1, 0))
        val unmasked = model.scores(intArrayOf(1, 1))
        assertTrue(abs(withPad[1] - unmasked[1]) > 1e-3f, "PAD rows must participate in the mean")
    }

    @Test
    fun reluClampsNegativeHiddenUnits() {
        val model =
            EmbeddingModel(
                ModelWeights(
                    vocabSize = 2,
                    embedDim = 2,
                    seqLen = 1,
                    numClasses = 2,
                    embedding = floatArrayOf(0f, 0f, 1f, 1f),
                    // hidden = (x0 + x1, -(x0 + x1)) → second unit negative for positive input
                    dense1Weight = floatArrayOf(1f, 1f, -1f, -1f),
                    dense1Bias = floatArrayOf(0f, 0f),
                    // logits = (h0, h1): without ReLU logits would be (2, -2); with it (2, 0)
                    dense2Weight = floatArrayOf(1f, 0f, 0f, 1f),
                    dense2Bias = floatArrayOf(0f, 0f),
                ),
            )
        val scores = model.scores(intArrayOf(1))
        // logits (2, 0) → softmax[1] = 1/(1+e^2) ≈ 0.1192; without ReLU it would be ≈ 0.0180
        assertTrue(abs(scores[1] - 1f / (1f + kotlin.math.exp(2.0).toFloat())) < 1e-6f)
    }

    @Test
    fun rejectsWrongLengthInput() {
        assertFailsWith<IllegalArgumentException> { identityModel().scores(intArrayOf(1)) }
    }

    @Test
    fun rejectsOutOfRangeTokenId() {
        assertFailsWith<IllegalArgumentException> { identityModel().scores(intArrayOf(1, 3)) }
        assertFailsWith<IllegalArgumentException> { identityModel().scores(intArrayOf(-1, 1)) }
    }

    /**
     * Graph parity (the Kotlin analog of the export notebook's Gate A/C): feeding each
     * fixture's proven token ids through the embedded weights must reproduce the
     * MediaPipe oracle's scores. Combined with PreprocessorTest's token-id parity, this
     * closes the full text → scores chain on JVM, Android, and iOS.
     */
    @Test
    fun reproducesEveryFixtureScore() {
        val model = EmbeddingModel(ModelWeights.parse(ModelData.modelBytes()))
        val fixtures = FixtureReader.load()
        assertTrue(fixtures.isNotEmpty(), "no fixtures embedded — run model-pipeline/export_model.ipynb")

        var maxDiff = 0f
        for (fixture in fixtures) {
            val scores = model.scores(fixture.tokenIds)
            assertEquals(fixture.scores.size, scores.size, "class count for ${fixture.text.take(40)}")
            for (i in scores.indices) {
                val diff = abs(scores[i] - fixture.scores[i])
                if (diff > maxDiff) maxDiff = diff
            }
        }
        assertTrue(maxDiff < 1e-4f, "score parity failed: max |kotlin - oracle| = $maxDiff")
    }
}
