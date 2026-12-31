package dev.grnet.wrpregistration.infrastructure.trustlists

import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListOrganization
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListOrganizationResolver
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListRecord
import dev.grnet.wrpregistration.domain.organization.PostalAddress
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.util.Locale

class AptitudeOrganizationResolver(
    private val mapper: JsonMapper,
) : PublishedTrustListOrganizationResolver {
    override fun resolve(record: PublishedTrustListRecord): PublishedTrustListOrganization {
        val origins = record.sources.map { webUri(it).let { uri -> "${uri.scheme}://${uri.rawAuthority}" } }.toSet()
        require(origins.size == 1) { "Expected one source origin for an Organization record" }
        val information = mapper.readTree(record.canonicalJson).path("TrustedEntityInformation")
        require(information.isObject) { "Missing TrustedEntityInformation" }
        val names = information.path("TEName")
        require(names.isArray) { "Missing Organization names" }
        val candidates =
            names
                .values()
                .map { item ->
                    val value = item.path("value")
                    require(value.isString && !value.stringValue().isNullOrBlank()) { "Invalid Organization name" }
                    val language = item.path("lang")
                    val tag = if (language.isString) language.stringValue().orEmpty().lowercase(Locale.ROOT) else ""
                    tag to value.stringValue()!!
                }.distinct()
        require(candidates.isNotEmpty()) { "Missing Organization name" }
        val english = candidates.filter { it.first == "en" }
        require(english.map { it.second }.distinct().size <= 1) { "Conflicting English Organization names" }
        val name =
            english.firstOrNull()?.second
                ?: candidates.sortedWith(compareBy({ it.first }, { it.second })).first().second
        val addresses = information.path("TEAddress").path("TEElectronicAddress")
        require(addresses.isArray) { "Missing Organization website addresses" }
        val websites =
            addresses
                .values()
                .mapNotNull { address ->
                    val value = address.path("uriValue")
                    require(value.isString) { "Invalid Organization electronic address" }
                    val uri = URI(value.stringValue())
                    if (uri.scheme?.lowercase(Locale.ROOT) in setOf("http", "https")) webUri(uri) else null
                }.toSet()
        require(websites.size == 1) { "Expected exactly one distinct Organization website URI" }
        val website = websites.single()
        return PublishedTrustListOrganization(
            sourceKey = "${origins.single()}|${website.toASCIIString()}",
            name = name,
            website = website,
            legalName = name,
            postalAddress = postalAddress(information),
        )
    }

    private fun postalAddress(information: tools.jackson.databind.JsonNode): PostalAddress? {
        val addresses = information.path("TEAddress").path("TEPostalAddress")
        if (addresses.isMissingNode || addresses.isNull) return null
        require(addresses.isArray) { "Invalid Organization postal addresses" }
        val candidates =
            addresses
                .values()
                .map { address ->
                    require(address.isObject) { "Invalid Organization postal address" }
                    val country = text(address, "Country")?.uppercase(Locale.ROOT)
                    require(country == null || country.matches(Regex("^[A-Z]{2}$"))) {
                        "Invalid Organization postal country"
                    }
                    PostalAddress(
                        street = text(address, "StreetAddress"),
                        city = text(address, "Locality"),
                        postalCode = text(address, "PostalCode"),
                        country = country,
                    )
                }.filterNot { it == PostalAddress() }
                .distinct()
        require(candidates.size <= 1) { "Expected one distinct Organization postal address" }
        return candidates.singleOrNull()
    }

    private fun text(
        address: tools.jackson.databind.JsonNode,
        field: String,
    ): String? {
        val value = address.path(field)
        require(value.isMissingNode || value.isNull || value.isString) {
            "Invalid Organization postal address field: $field"
        }
        if (value.isMissingNode || value.isNull) return null
        return value.stringValue()?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun webUri(uri: URI): URI {
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        require(scheme in setOf("http", "https") && uri.host != null && uri.userInfo == null && uri.fragment == null) {
            "Expected absolute web URI without credentials or fragment"
        }
        val host = uri.host.lowercase(Locale.ROOT)
        val port = if ((scheme == "https" && uri.port == 443) || (scheme == "http" && uri.port == 80)) -1 else uri.port
        require(port == -1 || port in 1..65535) { "Invalid website port" }
        val authority = host + if (port == -1) "" else ":$port"
        val path = uri.rawPath.ifEmpty { "/" }
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return URI("$scheme://$authority$path$query").normalize()
    }
}
