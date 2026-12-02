package dev.grnet.wrpregistration.presentation.profile

import com.fasterxml.jackson.annotation.JsonInclude
import dev.grnet.wrpregistration.application.profile.RepresentativeProfile
import dev.grnet.wrpregistration.application.profile.RepresentativeProfileService
import dev.grnet.wrpregistration.application.profile.TrustListEntry
import dev.grnet.wrpregistration.application.profile.TrustListKind
import dev.grnet.wrpregistration.presentation.organization.OrganizationResponse
import dev.grnet.wrpregistration.presentation.record.ControlledRegistrationRecordResponse
import dev.grnet.wrpregistration.presentation.registration.RegistrationApplicationResponse
import org.springframework.http.MediaType
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

/** The logged-in User. Name and email come from the authentication service. */
data class UserResponse(
    val id: UUID,
    val email: String,
    val firstName: String,
    val lastName: String,
    val organizationId: String?,
) {
    companion object {
        fun from(profile: RepresentativeProfile): UserResponse =
            UserResponse(
                id = profile.representative.internalID,
                email = profile.representative.email,
                firstName = profile.representative.firstName,
                lastName = profile.representative.lastName,
                organizationId = profile.organization?.organizationId,
            )
    }
}

data class TrustListEntryResponse(
    val name: String,
    val source: String,
)

data class RepresentativeProfileResponse(
    val user: UserResponse,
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
                user = UserResponse.from(profile),
                walletRelyingParties = entries(profile.trustListEntries, TrustListKind.WRP),
                walletProviders = entries(profile.trustListEntries, TrustListKind.WP),
                organization =
                    profile.organization?.let {
                        OrganizationResponse.from(it, profile.organizationEmailDomains)
                    },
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
}
