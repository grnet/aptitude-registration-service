package dev.grnet.wrpregistration.presentation.organization

import dev.grnet.wrpregistration.application.organization.OrganizationService
import org.springframework.http.MediaType
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.node.ObjectNode
import java.util.UUID

@RestController
@RequestMapping("/api/v1")
class OrganizationController(
    private val organizationService: OrganizationService,
) {
    /** Returns the authenticated Representative's Organization and members. */
    @GetMapping(
        path = ["/organization"],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun getOrganization(
        @AuthenticationPrincipal jwt: Jwt,
    ): OrganizationDetailsResponse {
        val details = organizationService.getOrgDetailsForRepresentative(UUID.fromString(jwt.subject))

        return OrganizationDetailsResponse.from(details = details)
    }

    /** Applies a JSON merge patch to the details of the Representative's own Organization. */
    @PatchMapping(
        path = ["/organization"],
        consumes = [MERGE_PATCH_JSON],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun updateOrganization(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestBody patch: ObjectNode,
    ): OrganizationDetailsResponse {
        val command = patch.toUpdateOrganizationCommand(representativeKeycloakId = UUID.fromString(jwt.subject))

        return OrganizationDetailsResponse.from(details = organizationService.update(command))
    }

    private companion object {
        const val MERGE_PATCH_JSON = "application/merge-patch+json"
    }
}
