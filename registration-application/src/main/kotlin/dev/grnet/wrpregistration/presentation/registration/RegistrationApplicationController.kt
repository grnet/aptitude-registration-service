package dev.grnet.wrpregistration.presentation.registration

import dev.grnet.wrpregistration.application.registration.GetRegistrationApplicationQuery
import dev.grnet.wrpregistration.application.registration.ListRegistrationApplicationsQuery
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationService
import dev.grnet.wrpregistration.application.registration.WithdrawRegistrationApplicationCommand
import dev.grnet.wrpregistration.domain.registration.ApplicationIntent
import dev.grnet.wrpregistration.domain.registration.ApplicationState
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.json.JsonMapper
import java.net.URI
import java.util.UUID

@RestController
@RequestMapping("/api/v1/organization/applications")
class RegistrationApplicationController(
    private val registrationApplicationService: RegistrationApplicationService,
    private val jsonCanonicalizer: RegistrationApplicationJsonCanonicalizer,
    private val jsonMapper: JsonMapper,
) {
    /** Submits a create, edit, or revoke application for the user's Organization. */
    @PostMapping(
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun submit(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestBody request: SubmitRegistrationApplicationRequest,
    ): ResponseEntity<RegistrationApplicationResponse> {
        val command =
            request.toCommand(
                representativeKeycloakId =
                    representativeKeycloakId(jwt),
                canonicalizer = jsonCanonicalizer,
            )

        val details = registrationApplicationService.submit(command)

        val location =
            URI.create(
                "/api/v1/organization/applications/${details.application.id}",
            )

        return ResponseEntity
            .created(location)
            .body(
                RegistrationApplicationResponse.from(details, jsonMapper),
            )
    }

    /** Withdraws a pending application owned by the authenticated Organization. */
    @PostMapping(
        path = ["/{applicationId}/withdraw"],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun withdraw(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable applicationId: UUID,
    ): RegistrationApplicationResponse {
        val application =
            registrationApplicationService.withdraw(
                WithdrawRegistrationApplicationCommand(
                    representativeKeycloakId = representativeKeycloakId(jwt),
                    applicationId = applicationId,
                ),
            )

        return RegistrationApplicationResponse.from(application)
    }

    /** Lists the Organization's applications with optional state and intent filters. */
    @GetMapping(
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun list(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestParam(required = false)
        state: String?,
        @RequestParam(required = false)
        intent: String?,
        @RequestParam(defaultValue = "50")
        limit: Int,
        @RequestParam(defaultValue = "0")
        offset: Int,
    ): RegistrationApplicationPageResponse {
        validatePagination(
            limit = limit,
            offset = offset,
        )

        val page =
            registrationApplicationService.list(
                ListRegistrationApplicationsQuery(
                    representativeKeycloakId =
                        representativeKeycloakId(jwt),
                    state = parseState(state),
                    intent = parseIntent(intent),
                    limit = limit,
                    offset = offset,
                ),
            )

        return RegistrationApplicationPageResponse.from(page)
    }

    /** Returns one Organization application with data and transition history. */
    @GetMapping(
        path = ["/{applicationId}"],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun get(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable applicationId: UUID,
    ): RegistrationApplicationResponse {
        val details =
            registrationApplicationService.get(
                GetRegistrationApplicationQuery(
                    representativeKeycloakId =
                        representativeKeycloakId(jwt),
                    applicationId = applicationId,
                ),
            )

        return RegistrationApplicationResponse.from(
            details = details,
            jsonMapper = jsonMapper,
        )
    }

    private fun representativeKeycloakId(jwt: Jwt): UUID = UUID.fromString(jwt.subject)

    private fun parseState(value: String?): ApplicationState? =
        when (value) {
            null -> null
            "pending" -> ApplicationState.PENDING
            "accepted" -> ApplicationState.ACCEPTED
            "rejected" -> ApplicationState.REJECTED
            "withdrawn" -> ApplicationState.WITHDRAWN
            else -> throw InvalidRegistrationApplicationQuery(
                "Unsupported application state '$value'",
            )
        }

    private fun parseIntent(value: String?): ApplicationIntent? =
        when (value) {
            null -> null
            "create" -> ApplicationIntent.CREATE
            "edit" -> ApplicationIntent.EDIT
            "revoke" -> ApplicationIntent.REVOKE
            else -> throw InvalidRegistrationApplicationQuery(
                "Unsupported application intent '$value'",
            )
        }

    private fun validatePagination(
        limit: Int,
        offset: Int,
    ) {
        if (limit !in 1..200) {
            throw InvalidRegistrationApplicationQuery(
                "Limit must be between 1 and 200",
            )
        }

        if (offset < 0) {
            throw InvalidRegistrationApplicationQuery(
                "Offset must not be negative",
            )
        }
    }
}

class InvalidRegistrationApplicationQuery(
    val reason: String,
) : RuntimeException(reason)
