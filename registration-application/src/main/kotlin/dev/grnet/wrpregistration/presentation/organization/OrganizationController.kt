package dev.grnet.wrpregistration.presentation.organization

import dev.grnet.wrpregistration.application.invitation.OrganizationInvitationService
import dev.grnet.wrpregistration.application.organization.OrganizationService
import jakarta.validation.Valid
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.node.ObjectNode
import java.net.URI
import java.util.UUID

@RestController
@RequestMapping("/api/v1")
class OrganizationController(
    private val organizationService: OrganizationService,
    private val organizationInvitationService: OrganizationInvitationService,
) {
    /** Creates an Organization and assigns the authenticated Representative to it. */
    @PostMapping(
        path = ["/organizations"],
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun createOrganization(
        @AuthenticationPrincipal jwt: Jwt,
        @Valid @RequestBody request: CreateOrganizationRequest,
    ): ResponseEntity<OrganizationResponse> {
        val organization =
            organizationService.create(
                request.toCommand(
                    representativeKeycloakId = representativeKeycloakId(jwt),
                ),
            )

        return ResponseEntity
            .created(URI.create("/api/v1/organization"))
            .body(OrganizationResponse.from(organization))
    }

    private fun representativeKeycloakId(jwt: Jwt): UUID = UUID.fromString(jwt.subject)

    /** Returns the authenticated Representative's Organization and members. */
    @GetMapping(
        path = ["/organization"],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun getOrganization(
        @AuthenticationPrincipal jwt: Jwt,
    ): OrganizationDetailsResponse {
        val details = organizationService.getOrgDetailsForRepresentative(representativeKeycloakId(jwt))

        return OrganizationDetailsResponse.from(details = details)
    }

    /** Applies a JSON merge patch to the authenticated Representative's Organization. */
    @PatchMapping(
        path = ["/organization"],
        consumes = ["application/merge-patch+json"],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun updateOrganization(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestBody patch: ObjectNode,
    ): OrganizationDetailsResponse {
        val command =
            patch.toUpdateOrganizationCommand(
                representativeKeycloakId = representativeKeycloakId(jwt),
            )

        val details = organizationService.update(command)

        return OrganizationDetailsResponse.from(details)
    }

    /** Invites another Representative to the authenticated Organization. */
    @PostMapping(
        path = ["/organization/invitations"],
        consumes = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun inviteRepresentative(
        @AuthenticationPrincipal jwt: Jwt,
        @Valid @RequestBody request: InviteRepresentativeRequest,
    ): ResponseEntity<Void> {
        organizationInvitationService.invite(
            request.toCommand(representativeKeycloakId(jwt)),
        )

        return ResponseEntity.accepted().build()
    }
}
