@file:UseSerializers(InstantSerializer::class)

package io.github.sjbrown.lineupwatch.portal

import io.github.sjbrown.lineupwatch.core.InstantSerializer
import java.net.URLEncoder
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/** One request and its response or error, for the log. Secrets are already removed. */
@Serializable
data class Exchange(
    val sentAt: Instant,
    val millis: Long,
    val method: String,
    val url: String,
    val requestHeaders: List<Pair<String, String>>,
    val requestBody: String,
    /** Null if there was no response. */
    val status: Int?,
    val responseHeaders: List<Pair<String, String>>,
    val responseBody: String,
    val error: String?,
)

internal const val REMOVED = "[removed]"

/**
 * Finds and removes secrets, including when they are written as part of a URL, web page or JSON.
 * Some secrets only become known later in a login, so removal happens when the log is read.
 */
internal class Secrets {
    private val patterns = linkedSetOf<String>()

    @Synchronized
    fun add(secret: String?) {
        if (secret.isNullOrBlank()) return
        val html = secret.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        patterns += setOf(
            secret,
            URLEncoder.encode(secret, "UTF-8"),
            URLEncoder.encode(secret, "UTF-8").replace("+", "%20"),
            html,
            html.replace("'", "&#39;"),
            html.replace("'", "&#x27;"),
            secret.replace("\\", "\\\\").replace("\"", "\\\""),
        )
    }

    @Synchronized
    fun removeFrom(text: String): String =
        patterns.sortedByDescending { it.length }.fold(text) { result, secret ->
            result.replace(secret, REMOVED, ignoreCase = true)
        }

    fun removeFrom(exchange: Exchange) = exchange.copy(
        url = removeFrom(cleanUrl(exchange.url)),
        requestHeaders = cleanHeaders(exchange.requestHeaders),
        requestBody = removeFrom(exchange.requestBody),
        responseHeaders = cleanHeaders(exchange.responseHeaders),
        responseBody = removeFrom(exchange.responseBody),
        error = exchange.error?.let(::removeFrom),
    )

    private fun cleanHeaders(headers: List<Pair<String, String>>) = headers.map { (name, value) ->
        name to if (name.lowercase() in SECRET_HEADERS) REMOVED else removeFrom(cleanUrl(value))
    }

    private fun cleanUrl(url: String) = url.replace(SECRET_PARAMETERS, "$1$REMOVED")

    private companion object {
        val SECRET_HEADERS = setOf("authorization", "cookie", "set-cookie")
        val SECRET_PARAMETERS = Regex("""([?&](?:code|state|nonce|code_challenge)=)[^&\s"]+""")
    }
}
