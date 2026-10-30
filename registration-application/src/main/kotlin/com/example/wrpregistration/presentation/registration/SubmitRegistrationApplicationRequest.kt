package com.example.wrpregistration.presentation.registration

import com.fasterxml.jackson.annotation.JsonSubTypes
import com.fasterxml.jackson.annotation.JsonTypeInfo
import tools.jackson.databind.JsonNode

@JsonTypeInfo(
    use = JsonTypeInfo.Id.NAME,
    include = JsonTypeInfo.As.PROPERTY,
    property = "intent",
)
@JsonSubTypes(
    JsonSubTypes.Type(
        value = CreateRegistrationApplicationRequest::class,
        name = "create",
    ),
    JsonSubTypes.Type(
        value = EditRegistrationApplicationRequest::class,
        name = "edit",
    ),
    JsonSubTypes.Type(
        value = RevokeRegistrationApplicationRequest::class,
        name = "revoke",
    ),
)
sealed interface SubmitRegistrationApplicationRequest {
    val wrpId: String
}

data class CreateRegistrationApplicationRequest(
    override val wrpId: String,
    val data: JsonNode,
) : SubmitRegistrationApplicationRequest

data class EditRegistrationApplicationRequest(
    override val wrpId: String,
    val data: JsonNode,
) : SubmitRegistrationApplicationRequest

data class RevokeRegistrationApplicationRequest(
    override val wrpId: String,
    val data: JsonNode? = null,
) : SubmitRegistrationApplicationRequest