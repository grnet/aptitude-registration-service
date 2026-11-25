package dev.grnet.wrpregistration.application.profile

enum class TrustListKind {
    WRP,
    WP,
}

data class TrustListEntry(
    val name: String,
    val kind: TrustListKind,
    val source: String,
)

fun interface TrustListCatalog {
    fun findByOrganizationId(organizationId: String): List<TrustListEntry>
}
