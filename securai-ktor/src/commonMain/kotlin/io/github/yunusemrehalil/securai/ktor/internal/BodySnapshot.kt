package io.github.yunusemrehalil.securai.ktor.internal

import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.io.readByteArray

/** Result of snapshotting an outgoing request body for inspection. */
internal sealed interface BodySnapshot {
    /** The body's bytes, captured within the size limit. */
    class Captured(
        val bytes: ByteArray,
    ) : BodySnapshot

    /** The body is larger than the limit; it was not (fully) buffered. */
    object Oversize : BodySnapshot

    /** There is no inspectable body (no content or a protocol upgrade). */
    object None : BodySnapshot
}

/**
 * Reads an outgoing request body into memory for inspection, enforcing [limit] (bytes) so
 * a pathological body can never exhaust memory:
 *
 * - when [OutgoingContent.contentLength] is known and exceeds [limit], returns
 *   [BodySnapshot.Oversize] **without reading anything**;
 * - otherwise reads via the [OutgoingContent] `when`-ladder, but channel-based bodies are
 *   read with a hard cap of `limit + 1` bytes — if that much is available the body is
 *   [BodySnapshot.Oversize] and the (unbounded) source is abandoned/cancelled.
 *
 * A capture at exactly [limit] bytes is kept (the limit is inclusive). Channel bodies are
 * one-shot; after a successful capture the caller replaces the request body with the
 * captured bytes so the request can still be sent.
 *
 * @param scope coroutine scope used to drain [OutgoingContent.WriteChannelContent].
 */
internal suspend fun OutgoingContent.snapshot(
    limit: Long,
    scope: CoroutineScope,
): BodySnapshot {
    contentLength?.let { if (it > limit) return BodySnapshot.Oversize }

    return when (this) {
        is OutgoingContent.ByteArrayContent -> capture(bytes(), limit)
        is OutgoingContent.ContentWrapper -> delegate().snapshot(limit, scope)
        is OutgoingContent.ReadChannelContent -> readCapped(readFrom(), limit)
        is OutgoingContent.WriteChannelContent -> {
            val channel = ByteChannel()
            val pump =
                scope.launch {
                    try {
                        writeTo(channel)
                    } finally {
                        channel.flushAndClose()
                    }
                }
            val result = readCapped(channel, limit)
            if (result is BodySnapshot.Oversize) pump.cancel() // stop the unbounded writer
            result
        }
        else -> BodySnapshot.None
    }
}

private fun capture(
    bytes: ByteArray,
    limit: Long,
): BodySnapshot = if (bytes.size > limit) BodySnapshot.Oversize else BodySnapshot.Captured(bytes)

/** Reads at most `limit + 1` bytes; more than [limit] means oversize. */
private suspend fun readCapped(
    channel: ByteReadChannel,
    limit: Long,
): BodySnapshot {
    val bytes = channel.readRemaining(limit + 1).readByteArray()
    return if (bytes.size > limit) BodySnapshot.Oversize else BodySnapshot.Captured(bytes)
}
