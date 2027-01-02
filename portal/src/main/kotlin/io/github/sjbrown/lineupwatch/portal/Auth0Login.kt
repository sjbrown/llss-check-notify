package io.github.sjbrown.lineupwatch.portal

import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okio.Buffer

internal sealed interface LoginResult {
    data class LoggedIn(val token: Token) : LoginResult

    /** The user has to act, so the app must not try again by itself. */
    data class Stopped(val reason: String, val wrongPassword: Boolean = false) : LoginResult

    /** Worth trying again later. */
    data class Failed(val reason: String) : LoginResult
}

/** Logs in the way the portal's web page does, through Auth0's hosted login page. */
internal class Auth0Login(private val config: PortalConfig, private val connection: Connection, private val clock: Clock) {
    private val auth = config.authUrl.toHttpUrl()
    private val portal = config.portalUrl.toHttpUrl()

    /** After this, trying again would submit the password again. */
    var passwordSent = false
        private set

    fun logIn(username: String, password: String): LoginResult = try {
        connection.forgetCookies()
        LoginResult.LoggedIn(getToken(username, password))
    } catch (e: End) {
        e.result
    } finally {
        connection.forgetCookies()
    }

    private class End(val result: LoginResult) : Exception()

    private fun stop(reason: String): Nothing = throw End(LoginResult.Stopped(reason))
    private fun fail(reason: String): Nothing = throw End(LoginResult.Failed(reason))

    private fun getToken(username: String, password: String): Token {
        val state = randomText()
        val verifier = randomText()
        listOf(state, verifier).forEach(connection.secrets::add)

        val authorize = auth.newBuilder().addPathSegment("authorize")
            .addQueryParameter("client_id", config.clientId)
            .addQueryParameter("scope", "openid read:current_user")
            .addQueryParameter("redirect_uri", config.portalUrl)
            .addQueryParameter("audience", config.audience)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("response_mode", "query")
            .addQueryParameter("state", state)
            .addQueryParameter("nonce", randomText())
            .addQueryParameter("code_challenge", challenge(verifier))
            .addQueryParameter("code_challenge_method", "S256")
            .build()
        val page = follow(get(authorize)) as? Landing.Page ?: stop("the login page was skipped")
        val answer = submitPassword(page.reply, username, password)
        val callback = when (val landing = follow(answer)) {
            is Landing.Page -> stop("the login needs another step")
            is Landing.Portal -> landing.url
        }
        callback.queryParameter("error")?.let { stop("the login was refused ($it)") }
        val code = callback.queryParameter("code") ?: stop("the login returned no code")
        connection.secrets.add(code)
        if (callback.queryParameter("state") != state) stop("the login answered a different request")
        return exchange(code, verifier)
    }

    private fun submitPassword(page: Reply, username: String, password: String): Reply {
        if (page.status == 429 || page.status >= 500) fail("login page: HTTP ${page.status}")
        val form = readForm(page.body)
        if (page.status != 200 || form == null) stop("the login page has changed, or asks for something new")
        connection.secrets.add(form.state)

        val body = formText("state" to form.state, "username" to username, "password" to password)
        val request = Request.Builder().url(page.url)
            .header("Origin", config.authUrl)
            .header("Referer", page.url.toString())
            .post(SendOnce(body, FORM)).build()
        passwordSent = true
        val answer = connection.send(request, loggedBody = REMOVED)
        when {
            answer.status in 300..399 -> return answer
            answer.status >= 500 -> fail("login: HTTP ${answer.status}")
            WRONG_PASSWORD.containsMatchIn(answer.body) ->
                throw End(LoginResult.Stopped("wrong username or password", wrongPassword = true))
            else -> stop("the login was refused (${errorCode(answer.body) ?: "HTTP ${answer.status}"})")
        }
    }

    private fun exchange(code: String, verifier: String): Token {
        val body = formText(
            "client_id" to config.clientId,
            "code_verifier" to verifier,
            "grant_type" to "authorization_code",
            "code" to code,
            "redirect_uri" to config.portalUrl,
        )
        val url = auth.newBuilder().addPathSegments("oauth/token").build()
        val request = Request.Builder().url(url).header("Origin", config.portalUrl).post(SendOnce(body, FORM)).build()
        val reply = connection.send(request, loggedBody = REMOVED, hideReply = true)
        if (reply.status == 429 || reply.status >= 500) fail("login token: HTTP ${reply.status}")
        if (reply.status != 200) stop("the login token was refused (HTTP ${reply.status})")
        return readToken(reply.body) ?: stop("the login returned no token")
    }

    private fun readToken(body: String): Token? = try {
        val json = Json.parseToJsonElement(body) as? JsonObject
        val value = json?.get("access_token")?.jsonPrimitive?.contentOrNull
        val seconds = json?.get("expires_in")?.jsonPrimitive?.longOrNull
        connection.secrets.add(value)
        if (value.isNullOrBlank() || seconds == null || seconds <= 0) null
        else Token(value, clock.instant().plusSeconds(seconds))
    } catch (_: IllegalArgumentException) {
        null
    }

    private sealed interface Landing {
        class Page(val reply: Reply) : Landing
        class Portal(val url: HttpUrl) : Landing
    }

    /** Follows redirects, but only within the login server. The portal's own page is never fetched. */
    private fun follow(first: Reply): Landing {
        var reply = first
        repeat(MAX_REDIRECTS) {
            if (reply.status !in 300..399) {
                if (reply.status >= 500) fail("login: HTTP ${reply.status}")
                return Landing.Page(reply)
            }
            val next = reply.location?.let(reply.url::resolve) ?: stop("the login redirected nowhere")
            next.queryParameter("state")?.let(connection.secrets::add)
            if (next.sameServer(portal)) return Landing.Portal(next)
            if (!next.sameServer(auth)) stop("the login moved to another website")
            reply = get(next)
        }
        stop("the login redirected too many times")
    }

    private fun get(url: HttpUrl) = connection.send(Request.Builder().url(url).build())

    private companion object {
        const val FORM = "application/x-www-form-urlencoded"
        const val MAX_REDIRECTS = 8
        val WRONG_PASSWORD = Regex("""data-error-code="wrong-[a-z-]*credentials"""")
        val ERROR_CODE = Regex("""data-error-code="([a-z0-9-]+)"""")
        val random = SecureRandom()

        fun errorCode(page: String) = ERROR_CODE.find(page)?.groupValues?.get(1)

        fun randomText() = base64(ByteArray(32).also(random::nextBytes))
        fun challenge(verifier: String) =
            base64(MessageDigest.getInstance("SHA-256").digest(verifier.encodeToByteArray()))

        fun base64(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        fun HttpUrl.sameServer(other: HttpUrl) = scheme == other.scheme && host == other.host && port == other.port

        fun formText(vararg fields: Pair<String, String>): String {
            val form = FormBody.Builder().apply { fields.forEach { (name, value) -> add(name, value) } }.build()
            return Buffer().also(form::writeTo).readUtf8()
        }
    }
}

internal class LoginForm(val state: String)

private val INPUT = Regex("""<input\b[^>]*>""", RegexOption.IGNORE_CASE)

/** Null unless the page asks for exactly a username and a password. */
internal fun readForm(page: String): LoginForm? {
    val inputs = INPUT.findAll(page).map { it.value }.toList()
    val named = inputs.mapNotNull { input -> attribute(input, "name")?.let { it to input } }.toMap()
    val state = named["state"]?.let { attribute(it, "value") }
    val unexpected = named.filterKeys { it !in setOf("state", "username", "password") }
        .any { (name, input) -> attribute(input, "type") != "hidden" || "captcha" in name.lowercase() }
    return if (state.isNullOrBlank() || "username" !in named || "password" !in named || unexpected) null
    else LoginForm(state)
}

private fun attribute(tag: String, name: String): String? =
    Regex("""\s$name="([^"]*)"""", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)
        ?.replace("&quot;", "\"")?.replace("&#39;", "'")?.replace("&amp;", "&")
