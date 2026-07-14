package io.github.yunusemrehalil.securai.core

/**
 * Sink for Securai's diagnostic messages.
 *
 * Implementations must be safe to call from any thread. The default is [None], which
 * discards everything; supply your own implementation to route messages to your
 * logging framework.
 */
public fun interface SecuraiLogger {
    /** Receives a single diagnostic message. */
    public fun log(message: String)

    public companion object {
        /** A logger that discards all messages. */
        public val None: SecuraiLogger = SecuraiLogger { }
    }
}
