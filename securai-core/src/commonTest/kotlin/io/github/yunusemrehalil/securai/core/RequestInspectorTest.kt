package io.github.yunusemrehalil.securai.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RequestInspectorTest {
    /** Deterministic classifier: flags exact strings in [threats], throws on [errorsOn]. */
    private class FakeClassifier(
        private val threats: Set<String> = emptySet(),
        private val errorsOn: Set<String> = emptySet(),
    ) : TextClassifier {
        override fun classify(text: String): Classification {
            if (text in errorsOn) throw IllegalStateException("classifier boom")
            val isThreat = text in threats
            return Classification(if (isThreat) 0.99f else 0.01f, isThreat)
        }
    }

    private fun inspector(
        classifier: TextClassifier,
        failClosed: Boolean = true,
        maxBodyBytes: Long = 1L shl 20,
        logger: SecuraiLogger = SecuraiLogger.None,
    ) = RequestInspector(classifier, SecuraiPolicy(failClosed, maxBodyBytes, logger))

    // --- field selection & ALL expansion -------------------------------------------

    @Test
    fun allExpandsToEveryField() {
        val request = SecuraiRequest(queryParams = mapOf("q" to listOf("evil")))
        val result = inspector(FakeClassifier(threats = setOf("evil"))).inspect(request, setOf(Field.ALL))
        assertTrue(result.threat)
        assertEquals(Field.PARAM, result.offendingField)
    }

    @Test
    fun onlySelectedFieldsAreInspected() {
        val request = SecuraiRequest(body = "evil", headers = mapOf("h" to listOf("safe")))
        // BODY holds the threat, but only HEADER is selected -> clean
        val result = inspector(FakeClassifier(threats = setOf("evil"))).inspect(request, setOf(Field.HEADER))
        assertFalse(result.threat)
        assertFalse(result.error)
        assertNull(result.offendingField)
    }

    @Test
    fun emptyFieldSetInspectsNothing() {
        val request = SecuraiRequest(body = "evil")
        val result = inspector(FakeClassifier(threats = setOf("evil"))).inspect(request, emptySet())
        assertFalse(result.threat)
    }

    // --- ordering & short-circuit --------------------------------------------------

    @Test
    fun bodyIsCheckedBeforeHeadersAndParams() {
        val request =
            SecuraiRequest(
                body = "evil",
                headers = mapOf("h" to listOf("evil")),
                queryParams = mapOf("q" to listOf("evil")),
            )
        val result = inspector(FakeClassifier(threats = setOf("evil"))).inspect(request, setOf(Field.ALL))
        assertEquals(Field.BODY, result.offendingField, "body must win the ordering")
        assertEquals("evil", result.offendingValue)
    }

    @Test
    fun headersCheckedBeforeParams() {
        val request =
            SecuraiRequest(
                headers = mapOf("h" to listOf("evil")),
                queryParams = mapOf("q" to listOf("evil")),
            )
        val result = inspector(FakeClassifier(threats = setOf("evil"))).inspect(request, setOf(Field.ALL))
        assertEquals(Field.HEADER, result.offendingField)
    }

    @Test
    fun detectsThreatInLaterHeaderValue() {
        val request = SecuraiRequest(headers = mapOf("h" to listOf("safe", "evil")))
        val result = inspector(FakeClassifier(threats = setOf("evil"))).inspect(request, setOf(Field.HEADER))
        assertTrue(result.threat)
        assertEquals("evil", result.offendingValue)
    }

    // --- clean ---------------------------------------------------------------------

    @Test
    fun cleanRequestReturnsClean() {
        val request = SecuraiRequest(body = "hello", headers = mapOf("h" to listOf("world")))
        val result = inspector(FakeClassifier()).inspect(request, setOf(Field.ALL))
        assertFalse(result.threat)
        assertFalse(result.error)
        assertNull(result.offendingField)
        assertNull(result.offendingValue)
    }

    @Test
    fun emptyOrNullBodyIsSkipped() {
        // "" is in threats, but an empty body must be skipped, so the result is clean.
        val emptyBody =
            inspector(
                FakeClassifier(threats = setOf("")),
            ).inspect(SecuraiRequest(body = ""), setOf(Field.BODY))
        assertFalse(emptyBody.threat)
        val nullBody = inspector(FakeClassifier()).inspect(SecuraiRequest(body = null), setOf(Field.BODY))
        assertFalse(nullBody.threat)
    }

    // --- fail-open / fail-closed on error ------------------------------------------

    @Test
    fun classifierErrorBlocksWhenFailClosed() {
        val request = SecuraiRequest(body = "boom")
        val result =
            inspector(
                FakeClassifier(errorsOn = setOf("boom")),
                failClosed = true,
            ).inspect(request, setOf(Field.BODY))
        assertTrue(result.threat)
        assertTrue(result.error)
        assertEquals(Field.BODY, result.offendingField)
    }

    @Test
    fun classifierErrorAllowsWhenFailOpen() {
        val request = SecuraiRequest(body = "boom")
        val result =
            inspector(
                FakeClassifier(errorsOn = setOf("boom")),
                failClosed = false,
            ).inspect(request, setOf(Field.BODY))
        assertFalse(result.threat)
        assertTrue(result.error)
    }

    @Test
    fun errorShortCircuitsBeforeLaterThreat() {
        // Body errors; a header threat follows. Fail-open. The error short-circuits, so
        // the later header threat is never reached.
        val request = SecuraiRequest(body = "boom", headers = mapOf("h" to listOf("evil")))
        val result =
            inspector(
                FakeClassifier(threats = setOf("evil"), errorsOn = setOf("boom")),
                failClosed = false,
            ).inspect(request, setOf(Field.ALL))
        assertTrue(result.error)
        assertFalse(result.threat)
        assertEquals(Field.BODY, result.offendingField)
    }

    // --- maxBodyBytes guard --------------------------------------------------------

    @Test
    fun oversizeBodyResolvesPerFailClosed() {
        val request = SecuraiRequest(body = "x".repeat(100))
        val blocked =
            inspector(
                FakeClassifier(),
                failClosed = true,
                maxBodyBytes = 10,
            ).inspect(request, setOf(Field.BODY))
        assertTrue(blocked.threat)
        assertTrue(blocked.error)
        assertEquals(Field.BODY, blocked.offendingField)
        assertNull(blocked.offendingValue, "oversize body has no single offending value")

        val allowed =
            inspector(
                FakeClassifier(),
                failClosed = false,
                maxBodyBytes = 10,
            ).inspect(request, setOf(Field.BODY))
        assertFalse(allowed.threat)
        assertTrue(allowed.error)
    }

    @Test
    fun bodyWithinLimitIsInspected() {
        val request = SecuraiRequest(body = "evil")
        val result =
            inspector(
                FakeClassifier(threats = setOf("evil")),
                maxBodyBytes = 100,
            ).inspect(request, setOf(Field.BODY))
        assertTrue(result.threat)
    }

    // --- logging -------------------------------------------------------------------

    @Test
    fun loggerReceivesThreatDiagnostics() {
        val messages = mutableListOf<String>()
        val request = SecuraiRequest(body = "evil")
        inspector(
            FakeClassifier(threats = setOf("evil")),
            logger = { messages += it },
        ).inspect(request, setOf(Field.BODY))
        assertTrue(messages.any { "threat detected" in it }, "expected a threat log, got $messages")
    }

    // --- exceedsUtf8Bytes helper ---------------------------------------------------

    @Test
    fun exceedsUtf8BytesCountsEncodedLength() {
        assertFalse(exceedsUtf8Bytes("hello", 5)) // 5 ASCII bytes, not over 5
        assertTrue(exceedsUtf8Bytes("hello!", 5)) // 6 bytes > 5
        assertTrue(exceedsUtf8Bytes("é", 1)) // U+00E9 -> 2 bytes > 1
        assertFalse(exceedsUtf8Bytes("é", 2)) // exactly 2 bytes
        assertTrue(exceedsUtf8Bytes("😀", 3)) // U+1F600 -> 4 bytes > 3
        assertFalse(exceedsUtf8Bytes("😀", 4)) // exactly 4 bytes
    }
}
