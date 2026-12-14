package dev.grnet.wrpregistration.presentation.record

import dev.grnet.wrpregistration.application.record.PublicRecordNotFound
import dev.grnet.wrpregistration.application.record.PublicRegisterSearch
import dev.grnet.wrpregistration.application.record.PublicRegisterService
import dev.grnet.wrpregistration.presentation.record.PublicRegisterRequests.filter
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.json.JsonMapper
import java.time.Clock

/**
 * The "Public Register" functionality of the APTITUDE Wallet-Relying Party
 * Register API, for anyone (no login).
 *
 * TODO: answer with `application/jwt` (a JWS signed by the Registrar, with
 * its certificate chain in `x5c`) once the Registrar has a signing
 * certificate. That then becomes the default answer, as in the APTITUDE
 * API; `application/json` stays for clients that ask for it.
 */
@RestController
@RequestMapping("/api/v1/wrp")
class PublicRegisterController(
    private val publicRegisterService: PublicRegisterService,
    private val jsonMapper: JsonMapper,
    private val clock: Clock,
    @Value("\${wrp.registry-uri:http://localhost:8080/api/v1}")
    private val issuer: String,
) {
    /**
     * Returns the published WRP records that match all the given filters,
     * one page at a time. `q`, `organizationid` and `country` are
     * extensions to the APTITUDE API.
     */
    @GetMapping(produces = [MediaType.APPLICATION_JSON_VALUE])
    fun search(
        @RequestParam(required = false) identifier: String?,
        @RequestParam(required = false) legalname: String?,
        @RequestParam(required = false) tradename: String?,
        @RequestParam(required = false) policy: String?,
        @RequestParam(required = false) entitlement: String?,
        @RequestParam(required = false) usesintermediary: String?,
        @RequestParam(required = false) isintermediary: String?,
        @RequestParam(required = false) intendeduseidentifier: String?,
        @RequestParam(required = false) claimpath: String?,
        @RequestParam(required = false) credentialmeta: String?,
        @RequestParam(required = false) credentialformat: String?,
        @RequestParam(required = false) providesattestation: String?,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(required = false) limit: String?,
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) organizationid: String?,
        @RequestParam(required = false) country: String?,
    ): ResponseEntity<SignedWrpArrayResponse> {
        PublicRegisterRequests.refuseUndefinedFilters(claimpath, credentialmeta)
        val search =
            PublicRegisterSearch(
                identifier = filter(identifier),
                legalName = filter(legalname),
                tradeName = filter(tradename),
                policy = filter(policy),
                entitlement = filter(entitlement),
                usesIntermediary = filter(usesintermediary),
                isIntermediary = PublicRegisterRequests.booleanFilter("isintermediary", isintermediary),
                intendedUseIdentifier = filter(intendeduseidentifier),
                credentialFormat = filter(credentialformat),
                providesAttestation = PublicRegisterRequests.providesAttestation(providesattestation, jsonMapper),
                text = filter(q),
                organizationId = filter(organizationid),
                country = PublicRegisterRequests.country(country),
                afterWrpId = PublicRegisterRequests.decodeCursor(cursor, jsonMapper),
                limit = PublicRegisterRequests.limit(limit),
            )

        val page = publicRegisterService.search(search)
        val nextCursor =
            page.nextAfterWrpId?.let {
                PublicRegisterRequests.encodeCursor(it, jsonMapper)
            }
        val body =
            SignedWrpArrayResponse(
                iss = issuer,
                iat = clock.instant().epochSecond,
                data =
                    page.items.map { record ->
                        SignedWrpResponse.publishedData(record, jsonMapper)
                    },
                pagination =
                    PaginationResponse(
                        nextCursor = nextCursor,
                        hasNextPage = nextCursor != null,
                    ),
            )

        val response = ResponseEntity.ok()
        nextCursor?.let { response.header(NEXT_CURSOR_HEADER, it) }
        return response.body(body)
    }

    /** Returns the published WRP registration record with the OE ID [identifier]. */
    @GetMapping(
        path = ["/{identifier}"],
        produces = [MediaType.APPLICATION_JSON_VALUE],
    )
    fun getByIdentifier(
        @PathVariable identifier: String,
    ): SignedWrpResponse =
        SignedWrpResponse.from(
            record = publicRegisterService.get(identifier),
            issuer = issuer,
            issuedAt = clock.instant(),
            jsonMapper = jsonMapper,
        )

    // The APTITUDE API answers errors with `{"message": ...}`, not with a problem.

    @ExceptionHandler(PublicRecordNotFound::class)
    fun handleNotFound(): ResponseEntity<RegisterErrorResponse> =
        registerError(HttpStatus.NOT_FOUND, "Requested Wallet-Relying Party was not found.")

    @ExceptionHandler(InvalidPublicRegisterQuery::class)
    fun handleInvalidQuery(exception: InvalidPublicRegisterQuery): ResponseEntity<RegisterErrorResponse> =
        registerError(HttpStatus.BAD_REQUEST, exception.reason)

    private fun registerError(
        status: HttpStatus,
        message: String,
    ): ResponseEntity<RegisterErrorResponse> =
        ResponseEntity
            .status(status)
            .contentType(MediaType.APPLICATION_JSON)
            .body(RegisterErrorResponse(message))

    private companion object {
        const val NEXT_CURSOR_HEADER = "X-Next-Cursor"
    }
}

data class RegisterErrorResponse(
    val message: String,
)
