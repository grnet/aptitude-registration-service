package dev.grnet.wrpregistration.application.organization

import dev.grnet.wrpregistration.domain.organization.normalizeEmailDomain

/**
 * Takes the list from an [OrganizationListSource], checks it and hands it
 * to an [OrganizationListWriter].
 *
 * The checks apply to every source: each Organization has an ID and a name,
 * IDs are unique, and each provided domain belongs to
 * exactly one Organization. Domains are normalized (e.g. lower case).
 */
class OrganizationListLoader(
    private val source: OrganizationListSource,
    private val writer: OrganizationListWriter,
) {
    /** Returns the number of Organizations written. */
    fun load(): Int {
        val rows =
            source.load().map { row ->
                require(row.id.isNotBlank() && row.name.isNotBlank()) {
                    "Every Organization needs an ID and a name"
                }
                row.copy(emailDomains = row.emailDomains.map(::normalizeEmailDomain))
            }
        require(rows.isNotEmpty()) { "The Organization list is empty" }
        require(rows.map { it.id }.distinct().size == rows.size) {
            "Duplicate Organization ID"
        }
        val domains = rows.flatMap { it.emailDomains }
        require(domains.distinct().size == domains.size) {
            "A domain must belong to exactly one Organization"
        }

        writer.write(rows)
        return rows.size
    }
}
