@file:UseSerializers(InstantSerializer::class)

package io.github.sjbrown.lineupwatch.portal

import io.github.sjbrown.lineupwatch.core.InstantSerializer
import io.github.sjbrown.lineupwatch.core.State
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/** One check, for the log. */
@Serializable
data class LogEntry(
    val id: Long,
    val startedAt: Instant,
    val finishedAt: Instant,
    /** What the app decided, such as "no change". */
    val result: String,
    /** The network, signal and sleep state when the check started. */
    val conditions: String,
    /** Empty once the details are no longer needed. */
    val exchanges: List<Exchange>,
)

/** The file the user sends to the developer. */
@Serializable
data class LogFile(val app: String, val phone: String, val timeZone: String, val state: State, val checks: List<LogEntry>)
