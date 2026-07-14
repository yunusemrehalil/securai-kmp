package io.github.yunusemrehalil.securai.core.internal

/**
 * Weights of the embedded average-word-embedding classifier, parsed from the `SCRA1`
 * binary produced by `model-pipeline/export_model.ipynb` (format spec: `model/README.md`).
 *
 * Dense kernels are stored `[out, in]` row-major — the native TFLite `FULLY_CONNECTED`
 * layout — so the forward pass is `y[o] = bias[o] + Σ_i weight[o * in + i] * x[i]` with
 * no transpose.
 *
 * All parsing failures throw [IllegalStateException]: the bytes are generated and
 * embedded at build time, so corrupt data is a build defect, not a runtime condition.
 */
internal class ModelWeights(
    val vocabSize: Int,
    val embedDim: Int,
    val seqLen: Int,
    val numClasses: Int,
    /** `[vocabSize, embedDim]` row-major; row `v` is the embedding of token id `v`. */
    val embedding: FloatArray,
    /** `[embedDim, embedDim]` row-major `[out, in]`; hidden layer, ReLU. */
    val dense1Weight: FloatArray,
    /** `[embedDim]`. */
    val dense1Bias: FloatArray,
    /** `[numClasses, embedDim]` row-major `[out, in]`; output layer. */
    val dense2Weight: FloatArray,
    /** `[numClasses]`. */
    val dense2Bias: FloatArray,
) {
    init {
        check(embedding.size == vocabSize * embedDim) {
            "embedding size ${embedding.size} != vocabSize * embedDim (${vocabSize * embedDim})"
        }
        check(dense1Weight.size == embedDim * embedDim) {
            "dense1Weight size ${dense1Weight.size} != embedDim * embedDim (${embedDim * embedDim})"
        }
        check(dense1Bias.size == embedDim) {
            "dense1Bias size ${dense1Bias.size} != embedDim ($embedDim)"
        }
        check(dense2Weight.size == numClasses * embedDim) {
            "dense2Weight size ${dense2Weight.size} != numClasses * embedDim (${numClasses * embedDim})"
        }
        check(dense2Bias.size == numClasses) {
            "dense2Bias size ${dense2Bias.size} != numClasses ($numClasses)"
        }
    }

    companion object {
        private const val MAGIC = "SCRA1"
        private const val HEADER_SIZE = MAGIC.length + 4 * 4

        private const val REGENERATE_HINT =
            "the embedded model data is corrupt (build defect) — regenerate model/ via model-pipeline/export_model.ipynb"

        /** Parses an `SCRA1` blob. Throws [IllegalStateException] on any format violation. */
        fun parse(bytes: ByteArray): ModelWeights {
            check(bytes.size >= HEADER_SIZE) {
                "model data too short: ${bytes.size} bytes, header alone is $HEADER_SIZE; $REGENERATE_HINT"
            }

            val reader = BinaryReader(bytes)
            val magic = reader.readUtf8(MAGIC.length)
            check(magic == MAGIC) {
                "bad model magic: expected \"$MAGIC\", got \"$magic\"; $REGENERATE_HINT"
            }

            val vocabSize = reader.readI32()
            val embedDim = reader.readI32()
            val seqLen = reader.readI32()
            val numClasses = reader.readI32()
            check(vocabSize > 0 && embedDim > 0 && seqLen > 0 && numClasses > 0) {
                "invalid model dimensions: vocabSize=$vocabSize embedDim=$embedDim " +
                    "seqLen=$seqLen numClasses=$numClasses; $REGENERATE_HINT"
            }

            val expectedSize =
                HEADER_SIZE + 4L * (
                    vocabSize.toLong() * embedDim + // embedding
                        embedDim.toLong() * embedDim + // dense1 weight
                        embedDim + // dense1 bias
                        numClasses.toLong() * embedDim + // dense2 weight
                        numClasses // dense2 bias
                )
            check(bytes.size.toLong() == expectedSize) {
                "model size mismatch: ${bytes.size} bytes, but header (vocabSize=$vocabSize " +
                    "embedDim=$embedDim seqLen=$seqLen numClasses=$numClasses) implies " +
                    "$expectedSize; $REGENERATE_HINT"
            }

            return ModelWeights(
                vocabSize = vocabSize,
                embedDim = embedDim,
                seqLen = seqLen,
                numClasses = numClasses,
                embedding = reader.readF32Array(vocabSize * embedDim),
                dense1Weight = reader.readF32Array(embedDim * embedDim),
                dense1Bias = reader.readF32Array(embedDim),
                dense2Weight = reader.readF32Array(numClasses * embedDim),
                dense2Bias = reader.readF32Array(numClasses),
            )
        }
    }
}
