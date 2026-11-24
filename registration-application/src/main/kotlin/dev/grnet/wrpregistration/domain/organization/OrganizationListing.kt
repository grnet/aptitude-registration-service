package dev.grnet.wrpregistration.domain.organization

import java.net.IDN
import java.util.Locale
import java.util.UUID

data class OrganizationListing(
    val id: UUID,
    val organizationId: String,
    val name: String,
    val listed: Boolean,
    val emailDomains: Set<String>,
) {
    init {
        require(organizationId.isNotBlank() && name.isNotBlank())
        require(emailDomains.all { it == normalizeEmailDomain(it) })
        require(!listed || emailDomains.isNotEmpty())
    }
}

fun normalizeEmailDomain(value: String): String {
    require(value == value.trim() && value.isNotBlank() && !value.endsWith("."))
    val domain = IDN.toASCII(value, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT)
    require(domain.length <= 253 && domain.split('.').all { it.isNotBlank() && it.length <= 63 })
    return domain
}
