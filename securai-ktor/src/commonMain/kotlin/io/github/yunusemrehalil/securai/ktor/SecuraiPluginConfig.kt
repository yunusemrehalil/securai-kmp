package io.github.yunusemrehalil.securai.ktor

import io.github.yunusemrehalil.securai.core.SecuraiLogger
import io.github.yunusemrehalil.securai.core.SecuraiPolicy
import io.github.yunusemrehalil.securai.core.TextClassifier
import io.github.yunusemrehalil.securai.core.XssClassifier

/**
 * Install-time configuration for the Securai Ktor client plugin.
 *
 * ```
 * val client = HttpClient(engine) {
 *     install(Securai) {
 *         threshold = 0.9f
 *         failClosed = true
 *     }
 * }
 * ```
 *
 * By default a request is inspected only when it opts in via the per-request `secured { }`
 * DSL; set [inspectAllRequests] to inspect every outgoing request instead.
 */
public class SecuraiPluginConfig {
    /**
     * Decision threshold in `[0, 1]` for the built-in classifier. Ignored when a custom
     * [classifier] is supplied (that classifier owns its own thresholding).
     */
    public var threshold: Float = XssClassifier.DEFAULT_THRESHOLD

    /** How to resolve an inspection error; `true` (default) blocks. See [SecuraiPolicy.failClosed]. */
    public var failClosed: Boolean = true

    /** Largest body inspected, in UTF-8 bytes. See [SecuraiPolicy.maxBodyBytes]. Default 1 MiB. */
    public var maxBodyBytes: Long = DEFAULT_MAX_BODY_BYTES

    /** Diagnostics sink; defaults to [SecuraiLogger.None]. */
    public var logger: SecuraiLogger = SecuraiLogger.None

    /**
     * When `true`, every outgoing request is inspected. When `false` (default), only
     * requests that opt in through the per-request `secured { }` DSL are inspected.
     */
    public var inspectAllRequests: Boolean = false

    /**
     * Classifier to use. When `null` (default), the plugin uses [XssClassifier] with
     * [threshold]. Supply an implementation to inject a fake in tests or swap the model.
     */
    public var classifier: TextClassifier? = null

    /**
     * What happens when a request is refused: [SecuraiMode.BLOCK] (default) returns the
     * [onDenied] response; [SecuraiMode.THROW] throws [SecuraiBlockedException] instead.
     */
    public var mode: SecuraiMode = SecuraiMode.BLOCK

    /**
     * Builds the response returned for a blocked request. Defaults to a `403` notice.
     * Not invoked in [SecuraiMode.THROW] mode.
     */
    public var onDenied: (DeniedContext) -> DeniedResponse = { DeniedResponse() }

    /** The classifier to use, resolving the [XssClassifier] default. Validates [threshold]. */
    internal fun resolveClassifier(): TextClassifier = classifier ?: XssClassifier(threshold)

    /** The inspection policy from the configured values. Validates [maxBodyBytes]. */
    internal fun buildPolicy(): SecuraiPolicy = SecuraiPolicy(failClosed, maxBodyBytes, logger)

    public companion object {
        /**
         * Default value of [maxBodyBytes]: 1 MiB.
         *
         * Non-const so the value is read from the library at runtime rather than inlined
         * into consumers' compiled code.
         */
        public val DEFAULT_MAX_BODY_BYTES: Long = 1L shl 20
    }
}
