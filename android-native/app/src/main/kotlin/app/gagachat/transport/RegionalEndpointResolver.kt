package app.gagachat.transport

import java.net.URI

enum class EndpointPurpose { API, REALTIME, MEDIA }

data class RegionalEndpoints(
    val regionCode: String,
    val api: String,
    val realtime: String,
    val media: String,
    val allowedHosts: Set<String>,
    val dataResidencyCode: String,
)

/**
 * Catalog entries must be shipped with the app or authenticated by a
 * cryptographic signature before they are persisted. Never populate this
 * catalog from unsigned remote configuration or a user-entered URL.
 */
interface EndpointCatalog {
    fun entries(): List<RegionalEndpoints>
    fun preferredRegion(): String?
}

/**
 * Resolves only the explicitly selected region. It deliberately fails closed
 * rather than silently falling back to another region and causing an
 * unapproved cross-border transfer.
 */
class RegionalEndpointResolver(
    private val catalog: EndpointCatalog,
) {
    fun resolve(purpose: EndpointPurpose): String {
        val region = catalog.preferredRegion()?.trim()?.takeIf { it.isNotEmpty() }
            ?: error("No verified region has been selected")
        val selected = catalog.entries().singleOrNull {
            it.regionCode.equals(region, ignoreCase = true)
        } ?: error("No verified endpoint catalog entry exists for region $region")

        val endpoint = when (purpose) {
            EndpointPurpose.API -> selected.api
            EndpointPurpose.REALTIME -> selected.realtime
            EndpointPurpose.MEDIA -> selected.media
        }
        validate(endpoint, selected.allowedHosts)
        return endpoint.trimEnd('/')
    }

    private fun validate(raw: String, allowedHosts: Set<String>) {
        val uri = runCatching { URI(raw) }.getOrElse { error("Invalid endpoint URI") }
        require(uri.scheme.equals("https", ignoreCase = true)) {
            "Only HTTPS endpoints are permitted"
        }
        require(uri.userInfo == null && uri.port in listOf(-1, 443)) {
            "Unexpected endpoint authority"
        }
        val host = uri.host?.lowercase() ?: error("Endpoint host missing")
        require(allowedHosts.any { it.equals(host, ignoreCase = true) }) {
            "Endpoint host is not allowlisted"
        }
        require(uri.query == null && uri.fragment == null) {
            "Endpoint query strings and fragments are not permitted"
        }
    }
}
