package io.github.yunusemrehalil.securai.ktor

import io.github.yunusemrehalil.securai.core.InspectionResult
import io.ktor.http.HttpMethod
import io.ktor.http.Url

/**
 * Information about a blocked request, passed to [SecuraiPluginConfig.onDenied] so callers
 * can tailor the [DeniedResponse].
 *
 * @property method the request method.
 * @property url the request URL.
 * @property result the inspection outcome — which [io.github.yunusemrehalil.securai.core.Field]
 *   and value triggered the block, and whether it was a detected threat or an inspection error.
 */
public class DeniedContext(
    public val method: HttpMethod,
    public val url: Url,
    public val result: InspectionResult,
)
