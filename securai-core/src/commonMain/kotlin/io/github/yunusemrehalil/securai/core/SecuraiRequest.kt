package io.github.yunusemrehalil.securai.core

/**
 * An HTTP request to inspect, decoupled from any specific HTTP client so the same core
 * can back any integration or be used directly.
 *
 * @property body the request body as text, or `null` when there is none.
 * @property headers header values keyed by name; a header may have multiple values.
 * @property queryParams query-parameter values keyed by name; a parameter may repeat.
 */
public class SecuraiRequest(
    public val body: String? = null,
    public val headers: Map<String, List<String>> = emptyMap(),
    public val queryParams: Map<String, List<String>> = emptyMap(),
)
