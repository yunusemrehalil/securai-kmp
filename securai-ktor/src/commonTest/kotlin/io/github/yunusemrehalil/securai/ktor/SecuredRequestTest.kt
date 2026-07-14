package io.github.yunusemrehalil.securai.ktor

import io.github.yunusemrehalil.securai.core.Field
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.url
import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SecuredRequestTest {
    @Test
    fun bareOptInDefaultsToAllFields() {
        val builder = HttpRequestBuilder()
        builder.secured()
        val config = builder.attributes[SecuredRequestConfigKey]
        assertEquals(setOf(Field.ALL), config.fields)
    }

    @Test
    fun customFieldSelectionIsStored() {
        val builder = HttpRequestBuilder()
        builder.secured { fields = setOf(Field.BODY, Field.PARAM) }
        assertEquals(setOf(Field.BODY, Field.PARAM), builder.attributes[SecuredRequestConfigKey].fields)
    }

    @Test
    fun withoutOptInNoAttributeIsPresent() {
        val builder = HttpRequestBuilder()
        assertNull(builder.attributes.getOrNull(SecuredRequestConfigKey))
    }

    @Test
    fun repeatedCallReplacesPreviousConfig() {
        val builder = HttpRequestBuilder()
        builder.secured { fields = setOf(Field.BODY) }
        builder.secured { fields = setOf(Field.HEADER) }
        assertEquals(setOf(Field.HEADER), builder.attributes[SecuredRequestConfigKey].fields)
    }

    @Test
    fun emptyFieldSetIsAllowedAsPerRequestOptOut() {
        val builder = HttpRequestBuilder()
        builder.secured { fields = emptySet() }
        assertTrue(builder.attributes[SecuredRequestConfigKey].fields.isEmpty())
    }

    /** The claim the Send hook relies on: attributes survive HttpRequestBuilder.build(). */
    @Test
    fun attributesPropagateThroughBuild() {
        val builder = HttpRequestBuilder()
        builder.url("https://api.example.com/comment")
        builder.method = HttpMethod.Post
        builder.secured { fields = setOf(Field.BODY) }

        val data = builder.build()

        assertSame(
            builder.attributes[SecuredRequestConfigKey],
            data.attributes[SecuredRequestConfigKey],
            "per-request config must propagate into HttpRequestData",
        )
    }
}
