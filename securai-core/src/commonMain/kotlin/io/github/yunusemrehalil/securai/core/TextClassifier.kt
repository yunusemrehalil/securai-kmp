package io.github.yunusemrehalil.securai.core

/**
 * Classifies a single string as threat or benign.
 *
 * The production implementation is [XssClassifier]. The interface is the seam between
 * the detection engine and HTTP integrations (e.g. the Ktor plugin): tests inject fakes
 * through it, and alternative threat models can implement it without touching the
 * integrations.
 *
 * Implementations must be safe for concurrent use from multiple threads.
 */
public interface TextClassifier {
    /** Classifies [text] and returns the verdict with its confidence score. */
    public fun classify(text: String): Classification
}

/**
 * Result of a [TextClassifier.classify] call.
 *
 * @property threatScore the model's post-softmax probability that the input is a
 *   threat, in `[0, 1]`.
 * @property isThreat whether [threatScore] reached the classifier's decision threshold.
 */
public class Classification(
    public val threatScore: Float,
    public val isThreat: Boolean,
) {
    override fun toString(): String = "Classification(threatScore=$threatScore, isThreat=$isThreat)"
}
