package dev.grnet.wrpregistration.application.record

import org.springframework.transaction.annotation.Transactional

/** Reads the published records of the Entity Register, for anyone. */
interface PublishedRegistrationRecordQueryRepository {
    /**
     * Returns the published record whose WRP ID (OE ID) is [wrpId], or null.
     * Removed (revoked) records are not returned.
     */
    fun findPublished(wrpId: String): ControlledRegistrationRecord?

    /** Returns the published records that match all the filters of [search], ordered by WRP ID. */
    fun search(search: PublicRegisterSearch): PublishedRecordPage
}

/**
 * The filters of `GET /wrp`; a null filter is not applied. Text filters
 * ([legalName], [tradeName], [text]) match case-insensitive parts; the
 * others match whole values. Filters on intended uses look only at current
 * (not ended) intended uses.
 */
data class PublicRegisterSearch(
    val identifier: String? = null,
    val legalName: String? = null,
    val tradeName: String? = null,
    val policy: String? = null,
    val entitlement: String? = null,
    val usesIntermediary: String? = null,
    val isIntermediary: Boolean? = null,
    val intendedUseIdentifier: String? = null,
    val credentialFormat: String? = null,
    /** A JSON `Credential` object that one of `providesAttestations` must contain. */
    val providesAttestation: String? = null,
    /** Free text over names, trade names, service descriptions and purposes. */
    val text: String? = null,
    val organizationId: String? = null,
    val country: String? = null,
    /** Only records whose WRP ID comes after this one (the page cursor). */
    val afterWrpId: String? = null,
    val limit: Int = DEFAULT_LIMIT,
) {
    init {
        require(limit in 1..MAXIMUM_LIMIT) {
            "Limit must be between 1 and $MAXIMUM_LIMIT"
        }
    }

    companion object {
        const val DEFAULT_LIMIT = 50
        const val MAXIMUM_LIMIT = 200
    }
}

/** One page of published records; [nextAfterWrpId] is null on the last page. */
data class PublishedRecordPage(
    val items: List<ControlledRegistrationRecord>,
    val nextAfterWrpId: String?,
)

/**
 * The public view of the Entity Register: the "Public Register"
 * functionality of the APTITUDE Wallet-Relying Party Register API.
 */
@Transactional
class PublicRegisterService(
    private val recordQueryRepository: PublishedRegistrationRecordQueryRepository,
) {
    /** Returns the published record with the OE ID [oeId]. */
    @Transactional(readOnly = true)
    fun get(oeId: String): ControlledRegistrationRecord =
        recordQueryRepository.findPublished(oeId)
            ?: throw PublicRecordNotFound(oeId)

    /** Returns one page of the published records that match [search]. */
    @Transactional(readOnly = true)
    fun search(search: PublicRegisterSearch): PublishedRecordPage = recordQueryRepository.search(search)
}

class PublicRecordNotFound(
    val oeId: String,
) : RuntimeException("No published WRP registration record has the OE ID $oeId")
