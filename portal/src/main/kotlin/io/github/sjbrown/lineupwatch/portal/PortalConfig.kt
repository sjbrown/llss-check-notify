package io.github.sjbrown.lineupwatch.portal

/** Where the staff portal lives. These values are public: its web page sends them to every browser. */
data class PortalConfig(
    val authUrl: String = "https://mtnhub.us.auth0.com",
    val apiUrl: String = "https://api.mtnhub.io/",
    val portalUrl: String = "https://staffportal.mtnhub.io",
    val audience: String = "https://api.mtnhub.io",
    val clientId: String = "I2T6HxMAYc7CcH2TICtf9ZhylluNeCsV",
)
