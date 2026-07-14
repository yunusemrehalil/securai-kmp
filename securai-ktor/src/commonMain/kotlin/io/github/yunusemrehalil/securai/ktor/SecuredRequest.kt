package io.github.yunusemrehalil.securai.ktor

import io.github.yunusemrehalil.securai.core.Field
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.util.AttributeKey

/**
 * Per-request inspection settings, written by [secured] and read by the Securai plugin
 * in its Send hook.
 */
public class SecuredRequestConfig {
    /**
     * Request parts to inspect; defaults to [Field.ALL]. An empty set inspects nothing —
     * with [SecuraiPluginConfig.inspectAllRequests] enabled this acts as a per-request
     * opt-out.
     */
    public var fields: Set<Field> = setOf(Field.ALL)
}

/**
 * Opts this request into Securai inspection (or, when
 * [SecuraiPluginConfig.inspectAllRequests] is enabled, narrows what is inspected).
 * The per-request analogue of Ktor's `retry { }` / `timeout { }`:
 *
 * ```
 * client.post("https://api.example.com/comment") {
 *     secured { fields = setOf(Field.BODY, Field.PARAM) }
 *     setBody(comment)
 * }
 * ```
 *
 * Calling `secured` again on the same request replaces the previous configuration.
 */
public fun HttpRequestBuilder.secured(block: SecuredRequestConfig.() -> Unit = {}) {
    attributes.put(SecuredRequestConfigKey, SecuredRequestConfig().apply(block))
}

/**
 * Attribute carrying the per-request configuration. Set on the [HttpRequestBuilder] at
 * the call site; propagates through `HttpRequestBuilder.build()` into
 * [io.ktor.client.request.HttpRequestData], where the plugin's Send hook reads it.
 */
internal val SecuredRequestConfigKey: AttributeKey<SecuredRequestConfig> =
    AttributeKey("io.github.yunusemrehalil.securai.ktor.SecuredRequestConfig")
