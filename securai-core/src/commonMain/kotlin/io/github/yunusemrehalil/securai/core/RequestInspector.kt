package io.github.yunusemrehalil.securai.core

/**
 * Inspects a [SecuraiRequest] with a [TextClassifier]:
 *
 * - selected fields are checked in the order **body → headers → params**;
 * - the first detected threat short-circuits and is returned immediately;
 * - a classifier exception, or a body exceeding [SecuraiPolicy.maxBodyBytes], is an
 *   inspection error that also short-circuits and resolves to [SecuraiPolicy.failClosed]
 *   (fail-closed → blocked);
 * - an empty or `null` body is skipped; every header and query-parameter value is checked.
 *
 * The threshold decision lives in the [classifier] (see [XssClassifier]); this inspector
 * only orchestrates field selection, ordering, and the fail-open/closed policy. It is
 * synchronous and stateless — safe to reuse and to call from any thread the classifier
 * supports.
 */
public class RequestInspector(
    private val classifier: TextClassifier,
    private val policy: SecuraiPolicy = SecuraiPolicy(),
) {
    /**
     * Inspects [request], checking only the requested [fields] ([Field.ALL] expands to
     * all three). An empty set inspects nothing and returns a clean result.
     */
    public fun inspect(
        request: SecuraiRequest,
        fields: Set<Field>,
    ): InspectionResult {
        val selected = if (Field.ALL in fields) ALL_FIELDS else fields

        if (Field.BODY in selected) {
            val body = request.body
            if (!body.isNullOrEmpty()) {
                if (exceedsUtf8Bytes(body, policy.maxBodyBytes)) {
                    policy.logger.log(
                        "Securai: body exceeds maxBodyBytes (${policy.maxBodyBytes}), treated as un-inspectable",
                    )
                    return InspectionResult(
                        threat = policy.failClosed,
                        error = true,
                        offendingField = Field.BODY,
                        offendingValue = null,
                    )
                }
                classify(body, Field.BODY)?.let { return it }
            }
        }

        if (Field.HEADER in selected) {
            for ((_, values) in request.headers) {
                for (value in values) {
                    classify(value, Field.HEADER)?.let { return it }
                }
            }
        }

        if (Field.PARAM in selected) {
            for ((_, values) in request.queryParams) {
                for (value in values) {
                    classify(value, Field.PARAM)?.let { return it }
                }
            }
        }

        policy.logger.log("Securai: no threat detected")
        return InspectionResult.CLEAN
    }

    /** Classifies one value: threat/error → a short-circuit result, clean → `null`. */
    private fun classify(
        value: String,
        field: Field,
    ): InspectionResult? {
        val classification =
            try {
                classifier.classify(value)
            } catch (e: Exception) {
                policy.logger.log("Securai: classification error in $field: ${e.message}")
                return InspectionResult(
                    threat = policy.failClosed,
                    error = true,
                    offendingField = field,
                    offendingValue = value,
                )
            }

        if (classification.isThreat) {
            policy.logger.log(
                "Securai: threat detected in $field (score=${classification.threatScore}): ${value.take(80)}",
            )
            return InspectionResult(
                threat = true,
                error = false,
                offendingField = field,
                offendingValue = value,
            )
        }
        return null
    }

    private companion object {
        val ALL_FIELDS = setOf(Field.BODY, Field.HEADER, Field.PARAM)
    }
}

/**
 * Returns true as soon as the UTF-8 encoding of [text] exceeds [limit] bytes, scanning
 * only far enough to decide (so a pathological input is not fully measured). Counts
 * surrogate pairs as one 4-byte code point.
 */
internal fun exceedsUtf8Bytes(
    text: String,
    limit: Long,
): Boolean {
    var bytes = 0L
    var i = 0
    val n = text.length
    while (i < n) {
        val code = text[i].code
        bytes +=
            when {
                code < 0x80 -> 1
                code < 0x800 -> 2
                code in 0xD800..0xDBFF && i + 1 < n && text[i + 1].code in 0xDC00..0xDFFF -> {
                    i++ // consume the low surrogate
                    4
                }
                else -> 3
            }
        if (bytes > limit) return true
        i++
    }
    return false
}
