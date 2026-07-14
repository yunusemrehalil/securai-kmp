package io.github.yunusemrehalil.securai.core.internal

/**
 * Token → id lookup, parsed from the `vocab.txt` associated file embedded in the model
 * (byte-exact copy of the model's own vocabulary; format in `model/README.md`).
 *
 * Parsing mirrors the MediaPipe runtime (`vocab_utils.cc`): each non-empty line is
 * `"<token> <id>"`, split on the first space, trailing `\r` ignored. Special-token ids
 * are resolved by name exactly as `RegexTokenizer`/`RegexPreprocessorCalculator` do:
 * `<PAD>` and `<UNKNOWN>` default to 0 when absent; `<START>` is [startId] `= null`
 * when absent (the runtime then simply skips the start marker).
 *
 * Parsing failures throw [IllegalStateException]: the vocabulary is embedded at build
 * time, so a malformed entry is a build defect, not a runtime condition.
 */
internal class Vocabulary private constructor(
    private val tokenToId: Map<String, Int>,
    val padId: Int,
    val startId: Int?,
    val unknownId: Int,
) {
    val size: Int get() = tokenToId.size

    /** Returns the id of [token], or [unknownId] if it is not in the vocabulary. */
    fun idOf(token: String): Int = tokenToId[token] ?: unknownId

    companion object {
        private const val REGENERATE_HINT =
            "the embedded vocabulary is corrupt (build defect) — regenerate model/ via model-pipeline/export_model.ipynb"

        fun parse(bytes: ByteArray): Vocabulary {
            val tokenToId = HashMap<String, Int>()
            for (rawLine in bytes.decodeToString().split('\n')) {
                val line = rawLine.trimEnd('\r')
                if (line.isEmpty()) continue

                val space = line.indexOf(' ')
                check(space > 0) { "malformed vocab line: \"$line\"; $REGENERATE_HINT" }

                val token = line.substring(0, space)
                val id =
                    line.substring(space + 1).trim().toIntOrNull()
                        ?: error("malformed vocab id in line: \"$line\"; $REGENERATE_HINT")

                tokenToId[token] = id
            }
            check(tokenToId.isNotEmpty()) { "vocabulary is empty; $REGENERATE_HINT" }

            return Vocabulary(
                tokenToId = tokenToId,
                padId = tokenToId["<PAD>"] ?: 0,
                startId = tokenToId["<START>"],
                unknownId = tokenToId["<UNKNOWN>"] ?: 0,
            )
        }
    }
}
