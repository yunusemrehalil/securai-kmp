package io.github.yunusemrehalil.securai.core.internal

import kotlin.math.exp

/**
 * Forward pass of the average-word-embedding classifier:
 *
 * ```
 * gather embedding rows for all seqLen ids → mean-pool → dense(relu) → dense → softmax
 * ```
 *
 * Mirrors the reference graph exactly (proven by the fixture parity tests and the export
 * notebook's Gate A):
 * - the mean runs over **all** `seqLen` positions — `<PAD>` rows are learned embeddings
 *   and participate; `GlobalAveragePooling1D` does not mask,
 * - dense kernels are `[out, in]` row-major (TFLite `FULLY_CONNECTED` layout), so
 *   `y[o] = bias[o] + Σ_i weight[o*in + i] * x[i]` with no transpose,
 * - arithmetic is float32 throughout, matching the reference runtime.
 *
 * Instances are stateless and thread-safe: they only read the immutable [weights].
 */
internal class EmbeddingModel(
    private val weights: ModelWeights,
) {
    /**
     * Returns post-softmax class scores (`[numClasses]`, summing to 1) for a token-id
     * tensor produced by [Preprocessor.toInputIds].
     */
    fun scores(tokenIds: IntArray): FloatArray {
        require(tokenIds.size == weights.seqLen) {
            "expected ${weights.seqLen} token ids, got ${tokenIds.size}"
        }

        val dim = weights.embedDim
        val pooled = FloatArray(dim)
        for (id in tokenIds) {
            require(id in 0 until weights.vocabSize) {
                "token id $id out of range [0, ${weights.vocabSize})"
            }
            val base = id * dim
            for (j in 0 until dim) {
                pooled[j] += weights.embedding[base + j]
            }
        }
        for (j in 0 until dim) {
            pooled[j] /= weights.seqLen
        }

        val hidden = FloatArray(dim)
        for (o in 0 until dim) {
            var acc = weights.dense1Bias[o]
            val row = o * dim
            for (i in 0 until dim) {
                acc += weights.dense1Weight[row + i] * pooled[i]
            }
            hidden[o] = if (acc > 0f) acc else 0f
        }

        val classes = weights.numClasses
        val logits = FloatArray(classes)
        for (o in 0 until classes) {
            var acc = weights.dense2Bias[o]
            val row = o * dim
            for (i in 0 until dim) {
                acc += weights.dense2Weight[row + i] * hidden[i]
            }
            logits[o] = acc
        }

        return softmax(logits)
    }

    private fun softmax(logits: FloatArray): FloatArray {
        var max = logits[0]
        for (value in logits) {
            if (value > max) max = value
        }
        val result = FloatArray(logits.size)
        var sum = 0f
        for (i in logits.indices) {
            val e = exp(logits[i] - max)
            result[i] = e
            sum += e
        }
        for (i in result.indices) {
            result[i] /= sum
        }
        return result
    }
}
