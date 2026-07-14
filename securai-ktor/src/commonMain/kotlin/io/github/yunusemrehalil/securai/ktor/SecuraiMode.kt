package io.github.yunusemrehalil.securai.ktor

/** How the Securai plugin reacts to a request it refuses to send. */
public enum class SecuraiMode {
    /**
     * Return a synthetic denied response (default `403`) built by
     * [SecuraiPluginConfig.onDenied]. The caller sees a normal [io.ktor.client.statement.HttpResponse];
     * the network is never touched.
     */
    BLOCK,

    /**
     * Throw a [SecuraiBlockedException] from the call site instead. No response is
     * fabricated ([SecuraiPluginConfig.onDenied] is not invoked) and no Ktor-internal
     * call-fabrication API is used. Choose this to handle blocking as an exceptional path.
     */
    THROW,
}
