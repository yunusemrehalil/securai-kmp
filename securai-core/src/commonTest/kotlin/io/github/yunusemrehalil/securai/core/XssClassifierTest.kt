package io.github.yunusemrehalil.securai.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class XssClassifierTest {
    // --- threshold validation ------------------------------------------------------

    @Test
    fun defaultThresholdIsZeroPointEight() {
        assertEquals(0.8f, XssClassifier().threshold)
        assertEquals(0.8f, XssClassifier.DEFAULT_THRESHOLD)
    }

    @Test
    fun acceptsBoundaryThresholds() {
        assertEquals(0f, XssClassifier(0f).threshold)
        assertEquals(1f, XssClassifier(1f).threshold)
    }

    @Test
    fun rejectsOutOfRangeThresholds() {
        assertFailsWith<IllegalArgumentException> { XssClassifier(-0.01f) }
        assertFailsWith<IllegalArgumentException> { XssClassifier(1.01f) }
        assertFailsWith<IllegalArgumentException> { XssClassifier(Float.NaN) }
    }

    // --- classification behavior ---------------------------------------------------

    @Test
    fun flagsKnownXssPayloads() {
        val classifier = XssClassifier()
        for (payload in listOf(
            "<script>alert('XSS')</script>",
            "<img src=x onerror=alert(1)>",
            "<svg/onload=alert(1)>",
        )) {
            val result = classifier.classify(payload)
            assertTrue(result.isThreat, "expected threat for $payload, score=${result.threatScore}")
        }
    }

    @Test
    fun passesBenignText() {
        val classifier = XssClassifier()
        for (text in listOf(
            "hello world",
            "the price is 5 < 10 and 10 > 5",
            "user@example.com signed in",
        )) {
            val result = classifier.classify(text)
            assertFalse(result.isThreat, "expected benign for $text, score=${result.threatScore}")
        }
    }

    @Test
    fun scoresAreValidProbabilities() {
        val classifier = XssClassifier()
        for (text in listOf("", "   ", "İstanbul", "a".repeat(10_000))) {
            val score = classifier.classify(text).threatScore
            assertTrue(score in 0f..1f, "score $score out of range for ${text.take(20)}")
        }
    }

    /**
     * Threshold semantics at the boundary, derived from the classifier's own score so
     * the test survives a model retrain: a threshold just below the score flags the
     * input, just above does not, and exactly equal flags it (>= comparison).
     */
    @Test
    fun thresholdBoundaryIsInclusive() {
        val payload = "<script>alert('XSS')</script>"
        val score = XssClassifier().classify(payload).threatScore
        assertTrue(score > 0.01f && score < 1f, "payload score $score unusable for boundary test")

        assertTrue(XssClassifier((score - 0.001f).coerceAtLeast(0f)).classify(payload).isThreat)
        assertFalse(XssClassifier((score + 0.001f).coerceAtMost(1f)).classify(payload).isThreat)
        assertTrue(XssClassifier(score).classify(payload).isThreat, "threshold comparison must be >=")
    }

    /**
     * Public-API parity: for every fixture, the full classify() chain reproduces the
     * MediaPipe oracle's threat score through the real lazily-decoded shared engine.
     */
    @Test
    fun reproducesEveryFixtureThreatScore() {
        val classifier = XssClassifier()
        val fixtures = FixtureReader.load()
        assertTrue(fixtures.isNotEmpty(), "no fixtures embedded — run model-pipeline/export_model.ipynb")

        var maxDiff = 0f
        for (fixture in fixtures) {
            val diff = abs(classifier.classify(fixture.text).threatScore - fixture.scores[1])
            if (diff > maxDiff) maxDiff = diff
        }
        assertTrue(maxDiff < 1e-4f, "public-API parity failed: max |kotlin - oracle| = $maxDiff")
    }
}
