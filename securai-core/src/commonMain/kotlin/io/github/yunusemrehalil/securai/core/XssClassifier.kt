package io.github.yunusemrehalil.securai.core

import io.github.yunusemrehalil.securai.core.internal.EmbeddingModel
import io.github.yunusemrehalil.securai.core.internal.ModelData
import io.github.yunusemrehalil.securai.core.internal.ModelWeights
import io.github.yunusemrehalil.securai.core.internal.Preprocessor
import io.github.yunusemrehalil.securai.core.internal.Vocabulary

/**
 * On-device XSS classifier backed by the embedded average-word-embedding model —
 * pure Kotlin, no native dependencies, identical behavior on every target (proven
 * against the MediaPipe runtime by the fixture parity tests).
 *
 * The embedded model (~640 KB) is decoded and parsed lazily on first use and shared
 * process-wide across all instances; constructing an [XssClassifier] is cheap.
 * Instances are immutable and safe for concurrent use.
 *
 * @param threshold decision threshold in `[0, 1]`: input is flagged as a threat when
 *   its threat score is `>= threshold`. Defaults to [DEFAULT_THRESHOLD]. Lower values
 *   catch more threats at the cost of more false positives.
 */
public class XssClassifier(
    public val threshold: Float = DEFAULT_THRESHOLD,
) : TextClassifier {
    init {
        require(threshold in 0f..1f) { "threshold must be within [0, 1], was $threshold" }
    }

    override fun classify(text: String): Classification {
        val scores = Engine.model.scores(Engine.preprocessor.toInputIds(text))
        check(scores.size > THREAT_INDEX) {
            "embedded model produced ${scores.size} classes, need at least ${THREAT_INDEX + 1}"
        }
        val threatScore = scores[THREAT_INDEX]
        return Classification(threatScore = threatScore, isThreat = threatScore >= threshold)
    }

    /** Decode-once holder for the embedded model, shared by all classifier instances. */
    private object Engine {
        private val weights: ModelWeights by lazy { ModelWeights.parse(ModelData.modelBytes()) }

        val model: EmbeddingModel by lazy { EmbeddingModel(weights) }

        val preprocessor: Preprocessor by lazy {
            Preprocessor(Vocabulary.parse(ModelData.vocabBytes()), weights.seqLen)
        }
    }

    public companion object {
        /**
         * Default decision threshold.
         *
         * Deliberately non-const: the value is read from the library at runtime rather
         * than inlined into consumers' compiled code, so a threshold change in a library
         * update reaches callers without recompilation.
         */
        public val DEFAULT_THRESHOLD: Float = 0.8f

        /** Class index of the threat label (`"1"`) in the embedded model's output. */
        private const val THREAT_INDEX = 1
    }
}
