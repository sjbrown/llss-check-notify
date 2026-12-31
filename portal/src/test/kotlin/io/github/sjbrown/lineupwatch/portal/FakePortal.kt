package io.github.sjbrown.lineupwatch.portal

import java.security.MessageDigest
import java.util.Base64
import java.util.Collections
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Stands in for Auth0 and the calendar API. All data is invented. */
class FakePortal : AutoCloseable {
    private val server = MockWebServer()

    /** Paths requested, in order. */
    val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())

    /** Replaces the answer to a path. Return null to answer normally. */
    @Volatile var override: (path: String, count: Int) -> MockResponse? = { _, _ -> null }
    @Volatile var loginInputs = ""
    @Volatile var tokenWorks: (String) -> Boolean = { it == TOKEN }
    @Volatile var calendar = CALENDAR

    private var challenge = ""
    private var portalState = ""

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = path(request)
                requests += path
                return override(path, count(path)) ?: answer(path, request)
            }
        }
        server.start()
    }

    val config = PortalConfig(authUrl = server.url("").toString().trimEnd('/'), apiUrl = server.url("/api").toString())

    fun count(path: String) = requests.count { it == path }

    override fun close() = server.close()

    private fun path(request: RecordedRequest): String {
        val path = request.url.encodedPath
        return when {
            path != "/api" -> "${request.method} $path"
            "EmployeesFromUser" in request.text() -> "employee"
            else -> "calendar"
        }
    }

    private fun answer(path: String, request: RecordedRequest): MockResponse {
        val url = request.url
        return when (path) {
            "GET /authorize" -> {
                challenge = url.queryParameter("code_challenge")!!
                portalState = url.queryParameter("state")!!
                redirect("/u/login?state=$LOGIN_STATE").newBuilder()
                    .addHeader("Set-Cookie", "auth0=$COOKIE; Path=/; HttpOnly").build()
            }
            "GET /u/login" -> page(200, "")
            "POST /u/login" -> {
                val form = form(request.text())
                check(form.queryParameter("state") == LOGIN_STATE)
                check(request.headers["Cookie"] == "auth0=$COOKIE")
                if (form.queryParameter("username") == USERNAME && form.queryParameter("password") == PASSWORD) {
                    redirect("/authorize/resume?state=$RESUME_STATE")
                } else {
                    page(400, """<span data-error-code="wrong-email-credentials">Wrong</span> ${form.queryParameter("username")}""")
                }
            }
            "GET /authorize/resume" -> redirect("https://staffportal.mtnhub.io/?code=$CODE&state=$portalState")
            "POST /oauth/token" -> {
                val form = form(request.text())
                val digest = MessageDigest.getInstance("SHA-256").digest(form.queryParameter("code_verifier")!!.encodeToByteArray())
                check(Base64.getUrlEncoder().withoutPadding().encodeToString(digest) == challenge)
                check(form.queryParameter("code") == CODE)
                json("""{"access_token":"$TOKEN","id_token":"$ID_TOKEN","expires_in":432000,"token_type":"Bearer"}""")
            }
            "employee", "calendar" -> {
                val token = request.headers["Authorization"]!!.removePrefix("Bearer ")
                when {
                    !tokenWorks(token) -> json(REJECTED, 500)
                    path == "employee" -> json("""{"data":{"employeesFromUser":[{"id":"55"}]}}""")
                    else -> json(calendar)
                }
            }
            else -> MockResponse(code = 404)
        }
    }

    private fun page(status: Int, extra: String) = html(
        """<form method="POST"><input type="hidden" name="state" value="$LOGIN_STATE"/>
        <input name="username" type="text" value=""><input name="password" type="password">$loginInputs</form>$extra""",
        status,
    )

    companion object {
        const val USERNAME = "test.user+ski@example.com"
        const val PASSWORD = "p&ss \"wörd\"<1>"
        const val TOKEN = "token-abc.def"
        const val ID_TOKEN = "id-token-abc.def"
        const val CODE = "code-12345"
        const val COOKIE = "cookie-12345"
        const val LOGIN_STATE = "login-state-12345"
        const val RESUME_STATE = "resume-state-12345"
        const val REJECTED = """{"errors":[{"message":"Access denied","extensions":{"code":"UNAUTHENTICATED"}}]}"""
        const val CALENDAR = """{"data":{"availabilitiesOfEmployee":[],"shiftsOfEmployee":[{"id":"1001",
            "start":"2026-12-27T15:30:00.000Z","end":"2026-12-27T16:30:00.000Z","label":"Stand-by Pay",
            "activitysession":null,"worklocation":{"id":"7"}}]}}"""

        fun redirect(to: String) = MockResponse.Builder().code(302).addHeader("Location", to).build()
        fun html(text: String, status: Int = 200) =
            MockResponse.Builder().code(status).addHeader("Content-Type", "text/html").body(text).build()
        fun json(text: String, status: Int = 200) =
            MockResponse.Builder().code(status).addHeader("Content-Type", "application/json").body(text).build()
        fun dropped() = MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
        fun silent() = MockResponse.Builder().onResponseStart(SocketEffect.Stall).build()

        private fun RecordedRequest.text() = body?.utf8().orEmpty()
        private fun form(text: String): HttpUrl = "http://form/?$text".toHttpUrl()
    }
}
