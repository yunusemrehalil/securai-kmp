package io.github.yunusemrehalil.securai.ktor

/**
 * Thrown at the call site when the Securai plugin refuses to send a request and
 * [SecuraiPluginConfig.mode] is [SecuraiMode.THROW].
 *
 * @property context what was blocked and why — request method/URL and the
 *   [io.github.yunusemrehalil.securai.core.InspectionResult] that triggered the block.
 */
public class SecuraiBlockedException(
    public val context: DeniedContext,
) : RuntimeException(buildMessage(context))

private fun buildMessage(context: DeniedContext): String {
    val reason =
        if (context.result.error) {
            "inspection error resolved as blocked (fail-closed)"
        } else {
            "threat detected in ${context.result.offendingField}"
        }
    return "Securai blocked ${context.method.value} ${context.url}: $reason"
}
