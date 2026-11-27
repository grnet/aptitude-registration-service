package dev.grnet.wrpregistration.application.organization

/**
 * Where the list of participating Organizations comes from: the demo
 * configuration for now, a SIROS trust list later.
 *
 * Every source returns the same shape ([OrganizationImportRow]), so the
 * rest of the loading does not change when the source does.
 */
fun interface OrganizationListSource {
    /** Reads the complete participating-Organization list from this source. */
    fun load(): List<OrganizationImportRow>
}
