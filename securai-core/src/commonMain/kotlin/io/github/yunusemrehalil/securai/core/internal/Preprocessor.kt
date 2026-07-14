package io.github.yunusemrehalil.securai.core.internal

/**
 * Turns input text into the fixed-length token-id tensor the classifier consumes,
 * reproducing the MediaPipe average-word-embedding preprocessing exactly (proven against
 * the reference runtime by the export pipeline's gates (`model-pipeline/`) and the
 * fixture parity tests).
 *
 * Tokenization (`regex_tokenizer.cc`): the text is split into maximal runs of *word
 * characters*, where the word set is the model's delimiter pattern `[^\w']+` negated,
 * with **RE2 semantics** — `\w` is ASCII-only (`[0-9A-Za-z_]`). Concretely a character
 * is part of a token iff it is `0-9`, `A-Z`, `a-z`, `_`, or `'`; **every other
 * character, including all non-ASCII, is a delimiter**. There is no case folding. This
 * is implemented as a direct character scan rather than a regex so behavior is identical
 * across all Kotlin targets (JVM, Native, JS) and free of regex-engine differences.
 *
 * Assembly (`regex_preprocessor_calculator.cc`): a `[seqLen]` buffer is filled with
 * `<PAD>`; `<START>` occupies slot 0 when present in the vocabulary; tokens follow in
 * order, each mapped to its id (or `<UNKNOWN>`), stopping once the buffer is full
 * (truncation).
 */
internal class Preprocessor(
    private val vocabulary: Vocabulary,
    private val seqLen: Int,
) {
    init {
        require(seqLen > 0) { "seqLen must be positive, was $seqLen" }
    }

    /** Splits [text] into tokens (maximal ASCII word-character runs). */
    fun tokenize(text: String): List<String> {
        val tokens = ArrayList<String>()
        forEachToken(text) { token ->
            tokens.add(token)
            true
        }
        return tokens
    }

    /**
     * Encodes [text] into a `[seqLen]` array of token ids: optional leading `<START>`,
     * then token ids (with `<UNKNOWN>` fallback), padded with `<PAD>` and truncated to
     * [seqLen]. Streams the token scan and stops as soon as the buffer is full, which is
     * equivalent to tokenizing fully and then truncating.
     */
    fun toInputIds(text: String): IntArray {
        val ids = IntArray(seqLen) { vocabulary.padId }
        var index = 0
        vocabulary.startId?.let {
            ids[0] = it
            index = 1
        }
        forEachToken(text) { token ->
            if (index >= seqLen) return@forEachToken false
            ids[index++] = vocabulary.idOf(token)
            index < seqLen
        }
        return ids
    }

    /**
     * Scans [text] for maximal ASCII word-character runs, invoking [onToken] with each
     * token in order and stopping early as soon as it returns `false`. This single scan
     * backs both [tokenize] and [toInputIds]; the latter uses the early stop to truncate
     * at [seqLen] without tokenizing the whole input.
     */
    private inline fun forEachToken(
        text: String,
        onToken: (String) -> Boolean,
    ) {
        var i = 0
        val n = text.length
        while (i < n) {
            while (i < n && !isWordChar(text[i])) i++
            if (i >= n) break
            val start = i
            while (i < n && isWordChar(text[i])) i++
            if (!onToken(text.substring(start, i))) break
        }
    }

    private fun isWordChar(c: Char): Boolean = c in '0'..'9' || c in 'A'..'Z' || c in 'a'..'z' || c == '_' || c == '\''
}
