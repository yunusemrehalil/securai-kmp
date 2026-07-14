package io.github.yunusemrehalil.securai.core.internal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VocabularyTest {
    private fun vocabOf(vararg lines: String): Vocabulary =
        Vocabulary.parse(lines.joinToString("\n").encodeToByteArray())

    @Test
    fun parsesTokensAndSpecials() {
        val vocab = vocabOf("<PAD> 0", "<START> 1", "<UNKNOWN> 2", "alert 5", "href 6")

        assertEquals(5, vocab.size)
        assertEquals(0, vocab.padId)
        assertEquals(1, vocab.startId)
        assertEquals(2, vocab.unknownId)
        assertEquals(5, vocab.idOf("alert"))
        assertEquals(6, vocab.idOf("href"))
    }

    @Test
    fun unknownTokenFallsBackToUnknownId() {
        val vocab = vocabOf("<PAD> 0", "<UNKNOWN> 2", "alert 5")
        assertEquals(2, vocab.idOf("not-present"))
    }

    @Test
    fun missingStartTokenYieldsNullStartId() {
        val vocab = vocabOf("<PAD> 0", "<UNKNOWN> 2", "alert 5")
        assertNull(vocab.startId)
    }

    @Test
    fun toleratesTrailingCarriageReturnAndBlankLines() {
        val vocab = Vocabulary.parse("<PAD> 0\r\n<UNKNOWN> 2\r\n\r\nalert 5\r\n".encodeToByteArray())
        assertEquals(3, vocab.size)
        assertEquals(5, vocab.idOf("alert"))
    }

    @Test
    fun caseSensitiveLookup() {
        val vocab = vocabOf("<PAD> 0", "<UNKNOWN> 2", "alert 5", "Alert 6")
        assertEquals(5, vocab.idOf("alert"))
        assertEquals(6, vocab.idOf("Alert"))
    }

    @Test
    fun rejectsMalformedIdColumn() {
        val failure =
            assertFailsWith<IllegalStateException> {
                vocabOf("<PAD> 0", "alert notanumber")
            }
        assertTrue("malformed vocab id" in failure.message!!, failure.message)
    }

    @Test
    fun rejectsLineWithoutSpace() {
        val failure = assertFailsWith<IllegalStateException> { vocabOf("<PAD> 0", "alert") }
        assertTrue("malformed vocab line" in failure.message!!, failure.message)
    }

    @Test
    fun embeddedVocabularyParses() {
        val vocab = Vocabulary.parse(ModelData.vocabBytes())
        assertTrue(vocab.size > 3, "vocab must be larger than the special tokens")
        assertEquals(vocab.size, ModelWeights.parse(ModelData.modelBytes()).vocabSize)
    }
}
