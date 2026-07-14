package io.github.yunusemrehalil.securai.core.internal

import io.github.yunusemrehalil.securai.core.FixtureReader
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PreprocessorTest {
    private fun vocab(vararg lines: String): Vocabulary = Vocabulary.parse(lines.joinToString("\n").encodeToByteArray())

    private val sampleVocab =
        vocab(
            "<PAD> 0",
            "<START> 1",
            "<UNKNOWN> 2",
            "hello 3",
            "world 4",
            "it's 5",
            "a_b 6",
            "a1 7",
            "Hello 8",
        )

    @Test
    fun tokenizeSplitsOnNonWordCharacters() {
        val pre = Preprocessor(sampleVocab, seqLen = 16)
        assertEquals(listOf("hello", "world"), pre.tokenize("hello, world!"))
    }

    @Test
    fun apostropheDigitUnderscoreAreWordCharacters() {
        val pre = Preprocessor(sampleVocab, seqLen = 16)
        assertEquals(listOf("it's"), pre.tokenize("it's"))
        assertEquals(listOf("a_b"), pre.tokenize("a_b"))
        assertEquals(listOf("a1"), pre.tokenize("a1"))
    }

    @Test
    fun nonAsciiCharactersAreDelimiters() {
        val pre = Preprocessor(sampleVocab, seqLen = 16)
        // Accented letters, emoji (a UTF-16 surrogate pair), and CJK are all delimiters,
        // never part of a token. "café" -> "caf" then é ends the string.
        assertEquals(listOf("caf"), pre.tokenize("café"))
        assertEquals(listOf("caf", "bar"), pre.tokenize("café bar"))
        assertEquals(listOf("hello", "world"), pre.tokenize("hello😀world"))
        assertEquals(emptyList(), pre.tokenize("こんにちは"))
    }

    @Test
    fun toInputIdsPrependsStartMapsAndPads() {
        val pre = Preprocessor(sampleVocab, seqLen = 6)
        val ids = pre.toInputIds("hello world")
        // <START>=1, hello=3, world=4, then <PAD>=0
        assertContentEquals(intArrayOf(1, 3, 4, 0, 0, 0), ids)
    }

    @Test
    fun unknownTokensMapToUnknownId() {
        val pre = Preprocessor(sampleVocab, seqLen = 5)
        // "hello xyz" -> <START>, hello=3, xyz-><UNKNOWN>=2, pad, pad
        assertContentEquals(intArrayOf(1, 3, 2, 0, 0), pre.toInputIds("hello xyz"))
    }

    @Test
    fun caseSensitiveEncoding() {
        val pre = Preprocessor(sampleVocab, seqLen = 4)
        assertContentEquals(intArrayOf(1, 3, 0, 0), pre.toInputIds("hello")) // hello=3
        assertContentEquals(intArrayOf(1, 8, 0, 0), pre.toInputIds("Hello")) // Hello=8
    }

    @Test
    fun emptyAndWhitespaceYieldStartThenPadding() {
        val pre = Preprocessor(sampleVocab, seqLen = 4)
        val expected = intArrayOf(1, 0, 0, 0)
        assertContentEquals(expected, pre.toInputIds(""))
        assertContentEquals(expected, pre.toInputIds("   \t\n"))
    }

    @Test
    fun truncatesToSeqLen() {
        val pre = Preprocessor(sampleVocab, seqLen = 3)
        // seqLen 3: <START> + 2 tokens, remaining tokens dropped
        assertContentEquals(intArrayOf(1, 3, 4), pre.toInputIds("hello world hello world"))
    }

    @Test
    fun worksWithoutStartToken() {
        val noStart = vocab("<PAD> 0", "<UNKNOWN> 2", "hello 3", "world 4")
        val pre = Preprocessor(noStart, seqLen = 4)
        // no <START>: tokens start at index 0
        assertContentEquals(intArrayOf(3, 4, 0, 0), pre.toInputIds("hello world"))
    }

    /**
     * The parity proof: the Kotlin preprocessor must reproduce, byte-for-byte, the token
     * ids the MediaPipe runtime produced for every fixture (Turkish, emoji, CJK,
     * apostrophes, empty, and over-length inputs are all in the corpus). Runs on JVM,
     * Android host, and the iOS simulator.
     */
    @Test
    fun reproducesEveryFixtureTokenId() {
        val weights = ModelWeights.parse(ModelData.modelBytes())
        val preprocessor = Preprocessor(Vocabulary.parse(ModelData.vocabBytes()), weights.seqLen)

        val fixtures = FixtureReader.load()
        assertTrue(fixtures.isNotEmpty(), "no fixtures embedded — run model-pipeline/export_model.ipynb")

        for (fixture in fixtures) {
            assertContentEquals(
                fixture.tokenIds,
                preprocessor.toInputIds(fixture.text),
                "token-id mismatch for ${fixture.text.take(60)}",
            )
        }
    }
}
