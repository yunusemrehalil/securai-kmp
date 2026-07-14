package io.github.yunusemrehalil.securai.core

/**
 * Inspection policy shared by [RequestInspector] and the HTTP integrations.
 *
 * @property failClosed how to resolve an inspection error (a classifier exception, or a
 *   body over [maxBodyBytes]): `true` (default) blocks the request, `false` allows it.
 *   Fail-closed is the safe default — an un-inspectable request is treated as a threat.
 * @property maxBodyBytes the largest body, in UTF-8 bytes, that will be inspected. A
 *   larger body is treated as un-inspectable and resolved per [failClosed]. HTTP
 *   integrations enforce this at the byte boundary before decoding; the inspector
 *   re-checks it as defense-in-depth for direct use. Defaults to 1 MiB.
 * @property logger sink for diagnostics; defaults to [SecuraiLogger.None].
 */
public class SecuraiPolicy(
    public val failClosed: Boolean = true,
    public val maxBodyBytes: Long = 1L shl 20,
    public val logger: SecuraiLogger = SecuraiLogger.None,
) {
    init {
        require(maxBodyBytes > 0) { "maxBodyBytes must be positive, was $maxBodyBytes" }
    }
}
