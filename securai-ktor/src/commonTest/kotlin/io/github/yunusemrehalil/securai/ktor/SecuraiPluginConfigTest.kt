package io.github.yunusemrehalil.securai.ktor

import io.github.yunusemrehalil.securai.core.Classification
import io.github.yunusemrehalil.securai.core.SecuraiLogger
import io.github.yunusemrehalil.securai.core.TextClassifier
import io.github.yunusemrehalil.securai.core.XssClassifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SecuraiPluginConfigTest {
    @Test
    fun defaults() {
        val config = SecuraiPluginConfig()
        assertEquals(XssClassifier.DEFAULT_THRESHOLD, config.threshold)
        assertTrue(config.failClosed)
        assertEquals(1L shl 20, config.maxBodyBytes)
        assertEquals(SecuraiPluginConfig.DEFAULT_MAX_BODY_BYTES, config.maxBodyBytes)
        assertSame(SecuraiLogger.None, config.logger)
        assertFalse(config.inspectAllRequests)
        assertNull(config.classifier)
        assertEquals(SecuraiMode.BLOCK, config.mode)
    }

    @Test
    fun resolveClassifierUsesXssClassifierWithThresholdByDefault() {
        val config = SecuraiPluginConfig().apply { threshold = 0.6f }
        val resolved = config.resolveClassifier()
        assertTrue(resolved is XssClassifier)
        assertEquals(0.6f, resolved.threshold)
    }

    @Test
    fun resolveClassifierPrefersCustomClassifier() {
        val custom =
            object : TextClassifier {
                override fun classify(text: String) = Classification(0f, false)
            }
        val config = SecuraiPluginConfig().apply { classifier = custom }
        assertSame(custom, config.resolveClassifier())
    }

    @Test
    fun buildPolicyCarriesConfiguredValues() {
        val sink = SecuraiLogger { }
        val config =
            SecuraiPluginConfig().apply {
                failClosed = false
                maxBodyBytes = 4096
                logger = sink
            }
        val policy = config.buildPolicy()
        assertFalse(policy.failClosed)
        assertEquals(4096, policy.maxBodyBytes)
        assertSame(sink, policy.logger)
    }

    @Test
    fun invalidThresholdFailsWhenResolvingDefaultClassifier() {
        val config = SecuraiPluginConfig().apply { threshold = 1.5f }
        assertFailsWith<IllegalArgumentException> { config.resolveClassifier() }
    }

    @Test
    fun customThresholdIsIgnoredWhenCustomClassifierSupplied() {
        // An out-of-range threshold does not matter if a custom classifier is used.
        val config =
            SecuraiPluginConfig().apply {
                threshold = 1.5f
                classifier =
                    object : TextClassifier {
                        override fun classify(text: String) = Classification(0f, false)
                    }
            }
        assertSame(config.classifier, config.resolveClassifier()) // no throw
    }

    @Test
    fun invalidMaxBodyBytesFailsWhenBuildingPolicy() {
        val config = SecuraiPluginConfig().apply { maxBodyBytes = 0 }
        assertFailsWith<IllegalArgumentException> { config.buildPolicy() }
    }
}
