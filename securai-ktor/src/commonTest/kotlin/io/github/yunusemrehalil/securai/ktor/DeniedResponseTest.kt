package io.github.yunusemrehalil.securai.ktor

import io.github.yunusemrehalil.securai.core.Field
import io.github.yunusemrehalil.securai.core.InspectionResult
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DeniedResponseTest {
    @Test
    fun defaultDeniedResponseIs403PlainText() {
        val response = DeniedResponse()
        assertEquals(HttpStatusCode.Forbidden, response.status)
        assertTrue(response.headers[HttpHeaders.ContentType]!!.startsWith("text/plain"))
        assertTrue(response.body.isNotEmpty())
    }

    @Test
    fun deniedResponseHonorsOverrides() {
        val response =
            DeniedResponse(
                status = HttpStatusCode(451, "Unavailable For Legal Reasons"),
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                body = """{"blocked":true}""".encodeToByteArray(),
            )
        assertEquals(451, response.status.value)
        assertEquals("application/json", response.headers[HttpHeaders.ContentType])
        assertEquals("""{"blocked":true}""", response.body.decodeToString())
    }

    @Test
    fun bodyReadsAreIndependentCopiesAndDefaultIsNotShared() {
        val response = DeniedResponse()
        val original = response.body.decodeToString()
        response.body[0] = 0 // mutating a returned array must not affect the response…
        assertEquals(original, response.body.decodeToString(), "each read must return a fresh copy")
        assertEquals(original, DeniedResponse().body.decodeToString(), "…nor the shared default body")
    }

    @Test
    fun bodyDoesNotAliasTheConstructorArgument() {
        val arg = "abc".encodeToByteArray()
        val response = DeniedResponse(body = arg)
        arg[0] = 'z'.code.toByte() // mutating the caller's array after construction must not leak in
        assertEquals("abc", response.body.decodeToString(), "the constructor must copy its argument")
    }

    @Test
    fun defaultOnDeniedReturnsDefaultResponse() {
        val config = SecuraiPluginConfig()
        val context =
            DeniedContext(
                method = HttpMethod.Post,
                url = Url("https://api.example.com/comment"),
                result =
                    InspectionResult(
                        threat = true,
                        error = false,
                        offendingField = Field.BODY,
                        offendingValue = "<script>",
                    ),
            )
        val response = config.onDenied(context)
        assertEquals(HttpStatusCode.Forbidden, response.status)
    }

    @Test
    fun onDeniedCanUseContext() {
        val config =
            SecuraiPluginConfig().apply {
                onDenied = { ctx ->
                    DeniedResponse(
                        body = "blocked ${ctx.method.value} ${ctx.result.offendingField}".encodeToByteArray(),
                    )
                }
            }
        val context =
            DeniedContext(
                method = HttpMethod.Put,
                url = Url("https://api.example.com/x"),
                result =
                    InspectionResult(
                        threat = true,
                        error = false,
                        offendingField = Field.PARAM,
                        offendingValue = "evil",
                    ),
            )
        assertEquals("blocked PUT PARAM", config.onDenied(context).body.decodeToString())
    }

    @Test
    fun deniedContextExposesRequestMetadata() {
        val result = InspectionResult(threat = true, error = true, offendingField = null, offendingValue = null)
        val context = DeniedContext(HttpMethod.Get, Url("https://host/path?q=1"), result)
        assertEquals(HttpMethod.Get, context.method)
        assertEquals("host", context.url.host)
        assertSame(result, context.result)
    }
}
