package dev.grnet.wrpregistration.application.organization

/**
 * Stores listed Organizations and their email domains. It does not know
 * where the list came from.
 */
fun interface OrganizationListWriter {
    fun write(rows: List<OrganizationImportRow>)
}
