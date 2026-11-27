package dev.grnet.wrpregistration.presentation.record

import dev.grnet.wrpregistration.application.record.ControlledRegistrationRecordService
import dev.grnet.wrpregistration.application.record.ListControlledRegistrationRecordsQuery
import org.springframework.http.MediaType
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

@RestController
@RequestMapping("/api/v1/organization/records")
class ControlledRegistrationRecordController(
    private val controlledRegistrationRecordService: ControlledRegistrationRecordService,
    private val jsonMapper: JsonMapper,
) {
    /** Lists published records belonging to the authenticated Organization. */
    @GetMapping(
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun list(
        @AuthenticationPrincipal jwt: Jwt,
        @RequestParam(defaultValue = "50")
        limit: Int,
        @RequestParam(defaultValue = "0")
        offset: Int,
    ): ControlledRegistrationRecordPageResponse {
        validatePagination(
            limit = limit,
            offset = offset,
        )

        val page =
            controlledRegistrationRecordService.list(
                ListControlledRegistrationRecordsQuery(
                    representativeKeycloakId =
                        UUID.fromString(jwt.subject),
                    limit = limit,
                    offset = offset,
                ),
            )

        return ControlledRegistrationRecordPageResponse.from(
            page = page,
            jsonMapper = jsonMapper,
        )
    }

    private fun validatePagination(
        limit: Int,
        offset: Int,
    ) {
        if (limit !in 1..200) {
            throw InvalidControlledRegistrationRecordQuery(
                "Limit must be between 1 and 200",
            )
        }

        if (offset < 0) {
            throw InvalidControlledRegistrationRecordQuery(
                "Offset must not be negative",
            )
        }
    }
}

class InvalidControlledRegistrationRecordQuery(
    val reason: String,
) : RuntimeException(reason)
