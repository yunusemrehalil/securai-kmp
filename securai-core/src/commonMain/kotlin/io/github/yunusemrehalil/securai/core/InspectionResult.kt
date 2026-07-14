package io.github.yunusemrehalil.securai.core

/**
 * Outcome of [RequestInspector.inspect].
 *
 * @property threat whether the request should be treated as a threat and blocked. This
 *   already incorporates the fail-open/closed policy: a classification error resolves to
 *   `failClosed`.
 * @property error whether inspection hit an error (a classifier exception, or a body
 *   exceeding the size limit) rather than a clean classification.
 * @property offendingField the field that triggered the result, or `null` when clean.
 * @property offendingValue the specific value that triggered a detected threat, or
 *   `null` when clean or when there is no single offending value (e.g. an oversize body).
 */
public class InspectionResult(
    public val threat: Boolean,
    public val error: Boolean,
    public val offendingField: Field?,
    public val offendingValue: String?,
) {
    override fun toString(): String = "InspectionResult(threat=$threat, error=$error, offendingField=$offendingField)"

    internal companion object {
        val CLEAN = InspectionResult(threat = false, error = false, offendingField = null, offendingValue = null)
    }
}
