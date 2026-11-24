package dev.grnet.wrpregistration.presentation.registration

import com.fasterxml.jackson.annotation.JsonInclude
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationDetails
import dev.grnet.wrpregistration.application.registration.RegistrationApplicationPage
import dev.grnet.wrpregistration.domain.registration.ApplicationTransition
import dev.grnet.wrpregistration.domain.registration.ApplicationTransitionActor
import dev.grnet.wrpregistration.domain.registration.RegistrationApplication
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.time.Instant
import java.util.UUID

data class StateTransitionResponse(
    val from: String?,
    val to: String,
    val at: Instant,
    val by: String,
) {
    companion object {
        fun from(transition: ApplicationTransition): StateTransitionResponse =
            StateTransitionResponse(
                from = transition.from?.name?.lowercase(),
                to = transition.to.name.lowercase(),
                at = transition.at,
                by =
                    when (transition.actor) {
                        is ApplicationTransitionActor.Representative ->
                            "representative"

                        is ApplicationTransitionActor.Registrar ->
                            "registrar"
                    },
            )
    }
}

data class RegistrationApplicationResponse(
    val id: UUID,
    val intent: String,
    val state: String,
    val wrpId: String,
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val data: JsonNode? = null,
    val submittedBy: UUID,
    val submittedByName: String,
    val rejectionReason: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val history: List<StateTransitionResponse>? = null,
) {
    companion object {
        fun from(application: RegistrationApplication): RegistrationApplicationResponse =
            from(
                application = application,
                data = null,
                history = null,
            )

        fun from(
            details: RegistrationApplicationDetails,
            jsonMapper: JsonMapper,
        ): RegistrationApplicationResponse =
            from(
                application = details.application,
                data =
                    details.dataJson?.let { json ->
                        jsonMapper.readTree(json)
                    },
                history =
                    details.history.map(
                        StateTransitionResponse::from,
                    ),
            )

        private fun from(
            application: RegistrationApplication,
            data: JsonNode?,
            history: List<StateTransitionResponse>?,
        ): RegistrationApplicationResponse =
            RegistrationApplicationResponse(
                id = application.id,
                intent = application.intent.name.lowercase(),
                state = application.state.name.lowercase(),
                wrpId = application.wrpId,
                data = data,
                submittedBy = application.submittedByInternalId,
                submittedByName = application.submittedByName,
                rejectionReason = application.rejectionReason,
                createdAt = application.createdAt,
                updatedAt = application.updatedAt,
                history = history,
            )
    }
}

data class RegistrationApplicationPageResponse(
    val items: List<RegistrationApplicationResponse>,
    val total: Long,
    val limit: Int,
    val offset: Int,
) {
    companion object {
        fun from(page: RegistrationApplicationPage): RegistrationApplicationPageResponse =
            RegistrationApplicationPageResponse(
                items =
                    page.items.map {
                        RegistrationApplicationResponse.from(it)
                    },
                total = page.total,
                limit = page.limit,
                offset = page.offset,
            )
    }
}
