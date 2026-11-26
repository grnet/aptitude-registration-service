package dev.grnet.wrpregistration.infrastructure.organizationlist

import dev.grnet.wrpregistration.application.organization.OrganizationImportRow
import dev.grnet.wrpregistration.application.organization.OrganizationListSource

/**
 * The Organization list written in the configuration
 * (`wrp.organizations.demo`). Used for demos and tests until the SIROS
 * list is available; a SIROS source will sit next to this one.
 */
class DemoOrganizationListSource(
    private val organizations: List<OrganizationImportRow>,
) : OrganizationListSource {
    override fun load(): List<OrganizationImportRow> = organizations
}
