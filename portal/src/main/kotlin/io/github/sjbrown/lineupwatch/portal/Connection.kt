package io.github.sjbrown.lineupwatch.portal

import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink

/** Thrown once a check has used all its time. Not an IOException, so it is never retried. */
internal class TimeUp : Exception()

internal class Reply(val url: HttpUrl, val status: Int, val location: String?, val body: String)

/** Sends the requests of one check, keeps a record of them, and stops them all when time is up. */
internal class Connection(http: OkHttpClient, private val clock: Clock, limit: Duration, private val requestLimit: Duration) {
    val secrets = Secrets()
    private val cookies = LoginCookies()
    private val http = http.newBuilder().followRedirects(false).followSslRedirects(false).cookieJar(cookies).build()
    private val deadline = System.nanoTime() + limit.toNanos()
    private val calls = CopyOnWriteArrayList<Call>()
    private val exchanges = CopyOnWriteArrayList<Exchange>()
    @Volatile private var closed = false

    fun exchanges(): List<Exchange> = exchanges.map(secrets::removeFrom)

    fun forgetCookies() = cookies.clear()

    fun close() {
        closed = true
        calls.forEach { it.cancel() }
    }

    fun millisLeft(): Long = if (closed) 0 else TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()).coerceAtLeast(0)

    /** [hideReply] is for replies that are themselves a secret. */
    fun send(request: Request, loggedBody: String = "", hideReply: Boolean = false): Reply {
        val left = millisLeft()
        if (left == 0L) throw TimeUp()
        val call = http.newCall(request)
        call.timeout().timeout(minOf(left, requestLimit.toMillis()), TimeUnit.MILLISECONDS)
        calls += call
        if (closed) call.cancel()

        val started = System.nanoTime()
        val record = Exchange(
            sentAt = clock.instant(), millis = 0, method = request.method, url = request.url.toString(),
            requestHeaders = request.headers.toList(), requestBody = loggedBody,
            status = null, responseHeaders = emptyList(), responseBody = "", error = null,
        )
        fun millis() = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        var received = record
        try {
            call.execute().use { response ->
                received = record.copy(status = response.code, responseHeaders = response.headers.toList())
                val body = response.body.string()
                val hide = hideReply && response.code == 200
                exchanges += received.copy(millis = millis(), responseBody = if (hide) REMOVED else body)
                return Reply(request.url, response.code, response.header("Location"), body)
            }
        } catch (e: IOException) {
            exchanges += received.copy(millis = millis(), error = describe(e))
            throw e
        } finally {
            calls -= call
        }
    }
}

internal fun describe(e: IOException): String = when (e) {
    is java.net.UnknownHostException -> "couldn’t find the server"
    is java.io.InterruptedIOException -> "timed out"
    else -> listOfNotNull(e.javaClass.simpleName, e.message).joinToString(": ")
}

/** Text that OkHttp must not send a second time by itself, so a password is submitted only once. */
internal class SendOnce(private val text: String, type: String) : RequestBody() {
    private val mediaType = type.toMediaType()
    override fun contentType() = mediaType
    override fun contentLength() = text.encodeToByteArray().size.toLong()
    override fun isOneShot() = true
    override fun writeTo(sink: BufferedSink) {
        sink.writeUtf8(text)
    }
}

/** Cookies are needed only during a login, and are never saved. */
private class LoginCookies : CookieJar {
    private var cookies = emptyList<Cookie>()

    @Synchronized
    override fun loadForRequest(url: HttpUrl) = cookies.filter { it.matches(url) }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        fun Cookie.key() = Triple(name, domain, path)
        val replaced = cookies.map { it.key() }.toSet()
        this.cookies = this.cookies.filter { it.key() !in replaced } + cookies
    }

    @Synchronized
    fun clear() {
        cookies = emptyList()
    }
}
