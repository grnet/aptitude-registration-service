package dev.grnet.wrpregistration.presentation.profile

import com.fasterxml.jackson.annotation.JsonInclude
import dev.grnet.wrpregistration.application.profile.RepresentativeProfile
import dev.grnet.wrpregistration.application.profile.RepresentativeProfileService
import dev.grnet.wrpregistration.application.profile.TrustListEntry
import dev.grnet.wrpregistration.application.profile.TrustListKind
import dev.grnet.wrpregistration.application.representative.RepresentativeUpdateService
import dev.grnet.wrpregistration.presentation.organization.OrganizationResponse
import dev.grnet.wrpregistration.presentation.record.ControlledRegistrationRecordResponse
import dev.grnet.wrpregistration.presentation.registration.RegistrationApplicationResponse
import org.springframework.http.MediaType
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import java.util.UUID

data class RepresentativeResponse(
    val id: UUID,
    val email: String,
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val pendingEmail: String?,
    val firstName: String,
    val lastName: String,
) {
    companion object {
        fun from(profile: RepresentativeProfile): RepresentativeResponse =
            RepresentativeResponse(
                id = profile.representative.internalID,
                email = profile.representative.email,
                pendingEmail = profile.pendingEmail,
                firstName = profile.representative.firstName,
                lastName = profile.representative.lastName,
            )
    }
}

data class TrustListEntryResponse(
    val name: String,
    val source: String,
)

data class RepresentativeProfileResponse(
    val representative: RepresentativeResponse,
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val organization: OrganizationResponse?,
    val applications: List<RegistrationApplicationResponse>,
    val controlledRecords: List<ControlledRegistrationRecordResponse>,
    val walletRelyingParties: List<TrustListEntryResponse> = emptyList(),
    val walletProviders: List<TrustListEntryResponse> = emptyList(),
) {
    companion object {
        fun from(
            profile: RepresentativeProfile,
            jsonMapper: JsonMapper,
        ): RepresentativeProfileResponse =
            RepresentativeProfileResponse(
                representative = RepresentativeResponse.from(profile),
                walletRelyingParties = entries(profile.trustListEntries, TrustListKind.WRP),
                walletProviders = entries(profile.trustListEntries, TrustListKind.WP),
                organization =
                    profile.organization?.let(
                        OrganizationResponse::from,
                    ),
                applications =
                    profile.applications.map(
                        RegistrationApplicationResponse::from,
                    ),
                controlledRecords =
                    profile.controlledRecords.map { record ->
                        ControlledRegistrationRecordResponse.from(
                            record = record,
                            jsonMapper = jsonMapper,
                        )
                    },
            )

        private fun entries(
            entries: List<TrustListEntry>,
            kind: TrustListKind,
        ): List<TrustListEntryResponse> = entries.filter { it.kind == kind }.map { TrustListEntryResponse(it.name, it.source) }
    }
}

@RestController
@RequestMapping("/api/v1/me")
class RepresentativeProfileController(
    private val profileService: RepresentativeProfileService,
    private val updateService: RepresentativeUpdateService,
    private val jsonMapper: JsonMapper,
) {
    /** Returns the authenticated Representative's Organization dashboard. */
    @GetMapping(produces = [MediaType.APPLICATION_JSON_VALUE])
    fun getProfile(
        @AuthenticationPrincipal jwt: Jwt,
    ): RepresentativeProfileResponse =
        RepresentativeProfileResponse.from(
            profile =
                profileService.getProfile(
                    UUID.fromString(jwt.subject),
                ),
            jsonMapper = jsonMapper,
        )

    /** Applies a merge patch to the authenticated Representative's profile. */
    @PatchMapping(
        consumes = ["application/merge-patch+json"],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun updateProfile(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestBody patch: ObjectNode,
    ): RepresentativeResponse {
        val representativeKeycloakId = UUID.fromString(jwt.subject)
        updateService.update(
            patch.toUpdateRepresentativeCommand(
                representativeKeycloakId,
            ),
        )
        return RepresentativeResponse.from(
            profileService.getProfile(representativeKeycloakId),
        )
    }
}
