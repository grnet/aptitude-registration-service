package dev.grnet.wrpregistration.presentation.record

import dev.grnet.wrpregistration.application.record.PublicRegisterSearch
import tools.jackson.core.JacksonException
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import java.util.Base64

/** A query of the public register that cannot be answered: 400. */
class InvalidPublicRegisterQuery(
    val reason: String,
) : RuntimeException(reason)

/** Turns the query parameters of the public register into filters. */
internal object PublicRegisterRequests {
    private val COUNTRY = Regex("^([A-Z]{2}|EU)$")

    /** A blank parameter is the same as a missing one. */
    fun filter(value: String?): String? = value?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * The serialization of `claimpath` and `credentialmeta` is left to a
     * profile that is not defined yet: refuse them rather than guess.
     */
    fun refuseUndefinedFilters(
        claimPath: String?,
        credentialMeta: String?,
    ) {
        if (filter(claimPath) != null) {
            throw InvalidPublicRegisterQuery("The claimpath filter is not supported yet")
        }
        if (filter(credentialMeta) != null) {
            throw InvalidPublicRegisterQuery("The credentialmeta filter is not supported yet")
        }
    }

    fun booleanFilter(
        name: String,
        value: String?,
    ): Boolean? =
        when (filter(value)) {
            null -> null
            "true" -> true
            "false" -> false
            else -> throw InvalidPublicRegisterQuery("$name must be true or false")
        }

    fun country(value: String?): String? =
        filter(value)?.also {
            if (!COUNTRY.matches(it)) {
                throw InvalidPublicRegisterQuery("country must be two capital letters or EU")
            }
        }

    /** A larger limit is lowered to the maximum: the client gets fewer items, as the limit allows. */
    fun limit(value: String?): Int {
        val text = filter(value) ?: return PublicRegisterSearch.DEFAULT_LIMIT
        val limit =
            text.toIntOrNull()?.takeIf { it >= 1 }
                ?: throw InvalidPublicRegisterQuery("limit must be a positive integer")
        return minOf(limit, PublicRegisterSearch.MAXIMUM_LIMIT)
    }

    /** `providesattestation` is a JSON `Credential` object. */
    fun providesAttestation(
        value: String?,
        jsonMapper: JsonMapper,
    ): String? {
        val text = filter(value) ?: return null
        val credential =
            try {
                jsonMapper.readTree(text)
            } catch (_: JacksonException) {
                null
            }
        if (credential !is ObjectNode) {
            throw InvalidPublicRegisterQuery("providesattestation must be a JSON Credential object")
        }
        return credential.toString()
    }

    /** The cursor is opaque to clients: the WRP ID of the last record of the page, in base64url JSON. */
    fun encodeCursor(
        afterWrpId: String,
        jsonMapper: JsonMapper,
    ): String =
        Base64
            .getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                jsonMapper.writeValueAsBytes(mapOf(CURSOR_AFTER to afterWrpId)),
            )

    fun decodeCursor(
        cursor: String?,
        jsonMapper: JsonMapper,
    ): String? {
        val text = filter(cursor) ?: return null
        val afterWrpId =
            try {
                jsonMapper
                    .readTree(Base64.getUrlDecoder().decode(text))
                    .get(CURSOR_AFTER)
                    ?.takeIf { it.isString }
                    ?.stringValue()
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: JacksonException) {
                null
            }
        return afterWrpId?.takeIf { it.isNotEmpty() }
            ?: throw InvalidPublicRegisterQuery("Invalid cursor")
    }

    private const val CURSOR_AFTER = "after"
}
