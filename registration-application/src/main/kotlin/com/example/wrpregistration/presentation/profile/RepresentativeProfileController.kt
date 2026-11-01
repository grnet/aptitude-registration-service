package com.example.wrpregistration.presentation.profile

import com.example.wrpregistration.application.profile.RepresentativeProfile
import com.example.wrpregistration.application.profile.RepresentativeProfileService
import com.example.wrpregistration.application.representative.RepresentativeUpdateService
import com.example.wrpregistration.presentation.organization.OrganizationResponse
import com.example.wrpregistration.presentation.record.ControlledRegistrationRecordResponse
import com.example.wrpregistration.presentation.registration.RegistrationApplicationResponse
import com.fasterxml.jackson.annotation.JsonInclude
import java.util.UUID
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

data class RepresentativeProfileResponse(
    val representative: RepresentativeResponse,
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val organization: OrganizationResponse?,
    val applications: List<RegistrationApplicationResponse>,
    val controlledRecords:
        List<ControlledRegistrationRecordResponse>,
) {
    companion object {
        fun from(
            profile: RepresentativeProfile,
            jsonMapper: JsonMapper,
        ): RepresentativeProfileResponse =
            RepresentativeProfileResponse(
                representative = RepresentativeResponse.from(profile),
                organization = profile.organization?.let(
                    OrganizationResponse::from,
                ),
                applications = profile.applications.map(
                    RegistrationApplicationResponse::from,
                ),
                controlledRecords = profile.controlledRecords.map { record ->
                    ControlledRegistrationRecordResponse.from(
                        record = record,
                        jsonMapper = jsonMapper,
                    )
                },
            )
    }
}

@RestController
@RequestMapping("/api/v1/me")
class RepresentativeProfileController(
    private val profileService: RepresentativeProfileService,
    private val updateService: RepresentativeUpdateService,
    private val jsonMapper: JsonMapper,
) {

    @GetMapping(produces = [MediaType.APPLICATION_JSON_VALUE])
    fun getProfile(
        @AuthenticationPrincipal jwt: Jwt,
    ): RepresentativeProfileResponse =
        RepresentativeProfileResponse.from(
            profile = profileService.getProfile(
                UUID.fromString(jwt.subject),
            ),
            jsonMapper = jsonMapper,
        )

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
