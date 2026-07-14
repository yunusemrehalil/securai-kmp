package io.github.yunusemrehalil.securai.ktor

import io.github.yunusemrehalil.securai.core.Field
import io.ktor.client.request.HttpRequestBuilder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ResolveFieldsTest {
    @Test
    fun notSecuredAndNotInspectAllYieldsNull() {
        val request = HttpRequestBuilder()
        assertNull(resolveFields(request, inspectAllRequests = false))
    }

    @Test
    fun notSecuredButInspectAllYieldsAll() {
        val request = HttpRequestBuilder()
        assertEquals(setOf(Field.ALL), resolveFields(request, inspectAllRequests = true))
    }

    @Test
    fun securedUsesPerRequestFields() {
        val request = HttpRequestBuilder().apply { secured { fields = setOf(Field.BODY, Field.PARAM) } }
        assertEquals(setOf(Field.BODY, Field.PARAM), resolveFields(request, inspectAllRequests = false))
    }

    @Test
    fun perRequestConfigOverridesInspectAll() {
        val request = HttpRequestBuilder().apply { secured { fields = setOf(Field.HEADER) } }
        assertEquals(setOf(Field.HEADER), resolveFields(request, inspectAllRequests = true))
    }

    @Test
    fun securedEmptyFieldsIsRespected() {
        val request = HttpRequestBuilder().apply { secured { fields = emptySet() } }
        assertEquals(emptySet(), resolveFields(request, inspectAllRequests = true))
    }
}
