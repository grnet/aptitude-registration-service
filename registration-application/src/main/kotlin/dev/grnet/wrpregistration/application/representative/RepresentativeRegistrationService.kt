package dev.grnet.wrpregistration.application.representative

import dev.grnet.wrpregistration.application.code.NewRegistrationValidationCode
import dev.grnet.wrpregistration.application.code.ValidationCodeDelivery
import dev.grnet.wrpregistration.application.code.ValidationCodeDeliveryFailure
import dev.grnet.wrpregistration.application.code.ValidationCodeGenerator
import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import dev.grnet.wrpregistration.domain.representatives.Representative
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

class RegisterRepresentativeCommand(
    val email: String,
    val firstName: String,
    val lastName: String,
    val password: String,
) {
    init {
        require(email.isNotBlank()) {
            "Representative email must not be blank"
        }
        require(firstName.isNotBlank()) {
            "Representative first name must not be blank"
        }
        require(lastName.isNotBlank()) {
            "Representative last name must not be blank"
        }
        require(password.isNotBlank()) {
            "Representative password must not be blank"
        }
    }

    override fun toString(): String =
        "RegisterRepresentativeCommand(" +
            "email=$email, " +
            "firstName=$firstName, " +
            "lastName=$lastName, " +
            "password=[REDACTED])"
}

@Transactional
class RepresentativeRegistrationService(
    private val representativeRepository: RepresentativeRepository,
    private val representativeIdentityProvider: RepresentativeIdentityProvider,
    private val validationCodeGenerator: ValidationCodeGenerator,
    private val validationCodeRepository: ValidationCodeRepository,
    private val validationCodeDelivery: ValidationCodeDelivery,
    private val organizationResolver: RegistrationOrganizationResolver,
    private val clock: Clock = Clock.systemUTC(),
    private val idGenerator: () -> UUID = UUID::randomUUID,
) {
    /**
     * Registers a Representative, or replaces a registration that has
     * not been completed yet.
     *
     * The email domain must belong to a listed Organization. The
     * Representative joins it only when the code is validated.
     *
     * An email address that already completed registration (its code
     * was validated) is rejected with [RepresentativeEmailAlreadyExists].
     * An email address whose registration is still unverified is
     * registered again: names and password are replaced, the previous
     * code is invalidated and a new code is emailed.
     *
     * An account that an earlier failed registration left in the
     * identity provider (disabled and unverified, but unknown to the
     * database) is reused instead of answering with a conflict.
     *
     * If the code cannot be emailed, [ValidationCodeDeliveryFailure] is
     * thrown and the registration is not kept, so the same email
     * address can try again later.
     */
    fun register(command: RegisterRepresentativeCommand) {
        val existing = representativeRepository.findByEmail(command.email)
        if (existing == null) {
            registerNew(command)
            return
        }
        if (existing.emailVerified) {
            throw RepresentativeEmailAlreadyExists(command.email)
        }
        replaceUnverified(existing, command)
    }

    private fun replaceUnverified(
        existing: Representative,
        command: RegisterRepresentativeCommand,
    ) {
        // Lock the row so that concurrent re-registrations of the same
        // email address cannot leave two valid codes behind.
        val representative =
            checkNotNull(
                representativeRepository.findByInternalIdForUpdate(
                    existing.internalID,
                ),
            ) {
                "Representative ${existing.internalID} disappeared during registration"
            }
        if (representative.emailVerified) {
            throw RepresentativeEmailAlreadyExists(command.email)
        }

        val organizationId = organizationResolver.resolve(command.email)
        // Registrations made before membership moved to code validation
        // already have an Organization.
        if (
            representative.orgInternalId != null &&
            representative.orgInternalId != organizationId
        ) {
            throw RegistrationOrganizationUnavailable()
        }

        val replacedAt = clock.instant()
        val validationCodeId = idGenerator()

        representativeIdentityProvider.replaceUnverifiedRepresentative(
            representativeKeycloakId = representative.keycloakID,
            firstName = command.firstName,
            lastName = command.lastName,
            password = command.password,
        )

        val generatedCode = validationCodeGenerator.generate()

        val renamed =
            representative.changeNames(
                firstName = command.firstName,
                lastName = command.lastName,
                changedAt = replacedAt,
            )

        representativeRepository.save(renamed)

        validationCodeRepository.createRegistration(
            NewRegistrationValidationCode(
                id = validationCodeId,
                representativeInternalId = representative.internalID,
                codeHashHex = generatedCode.hashHex,
                createdAt = replacedAt,
                expiresAt =
                    replacedAt.plus(
                        CODE_VALIDITY_DAYS,
                        ChronoUnit.DAYS,
                    ),
            ),
        )

        validationCodeDelivery.sendRegistrationCode(
            email = representative.email,
            rawCode = generatedCode.value,
        )
    }

    private fun registerNew(command: RegisterRepresentativeCommand) {
        organizationResolver.resolve(command.email)
        val registeredAt = clock.instant()
        val representativeInternalId = idGenerator()
        val validationCodeId = idGenerator()

        // Null when the identity provider already has an account for
        // this email address.
        val createdKeycloakId =
            try {
                representativeIdentityProvider
                    .createUnverifiedRepresentative(
                        NewRepresentativeIdentity(
                            email = command.email,
                            firstName = command.firstName,
                            lastName = command.lastName,
                            password = command.password,
                        ),
                    )
            } catch (_: RepresentativeEmailAlreadyExists) {
                null
            }
        val keycloakId =
            createdKeycloakId
                ?: reuseLeftOverIdentity(command)
                ?: throw RepresentativeEmailAlreadyExists(command.email)

        // The identity provider is not part of the database transaction:
        // if anything below fails, the database rolls back but the
        // account would stay, and the email address could never register
        // again. Delete the account before reporting the failure.
        // A reused left-over account is not deleted: the next
        // registration reuses it again.
        try {
            storeAndSendCode(command, keycloakId, representativeInternalId, validationCodeId, registeredAt)
        } catch (failure: Exception) {
            if (createdKeycloakId != null) {
                try {
                    representativeIdentityProvider.deleteUnverifiedRepresentative(createdKeycloakId)
                } catch (cleanupFailure: Exception) {
                    failure.addSuppressed(cleanupFailure)
                }
            }
            throw failure
        }
    }

    /**
     * The identity provider already has an account for this email, but
     * the database does not: an earlier registration failed after
     * creating it (for example before the account was deleted on
     * failure). Reuse that account with the new names and password,
     * if it is still disabled and unverified. Returns its ID, or null.
     */
    private fun reuseLeftOverIdentity(command: RegisterRepresentativeCommand): UUID? {
        val keycloakId =
            representativeIdentityProvider.findLeftOverUnverifiedRepresentative(command.email)
                ?: return null

        representativeIdentityProvider.replaceUnverifiedRepresentative(
            representativeKeycloakId = keycloakId,
            firstName = command.firstName,
            lastName = command.lastName,
            password = command.password,
        )
        return keycloakId
    }

    private fun storeAndSendCode(
        command: RegisterRepresentativeCommand,
        keycloakId: UUID,
        representativeInternalId: UUID,
        validationCodeId: UUID,
        registeredAt: Instant,
    ) {
        val generatedCode = validationCodeGenerator.generate()

        representativeRepository.save(
            Representative(
                internalID = representativeInternalId,
                keycloakID = keycloakId,
                email = command.email,
                firstName = command.firstName,
                lastName = command.lastName,
                createdAt = registeredAt,
                updatedAt = registeredAt,
                syncedAt = registeredAt,
            ),
        )

        validationCodeRepository.createRegistration(
            NewRegistrationValidationCode(
                id = validationCodeId,
                representativeInternalId =
                representativeInternalId,
                codeHashHex = generatedCode.hashHex,
                createdAt = registeredAt,
                expiresAt =
                    registeredAt.plus(
                        CODE_VALIDITY_DAYS,
                        ChronoUnit.DAYS,
                    ),
            ),
        )

        validationCodeDelivery.sendRegistrationCode(
            email = command.email,
            rawCode = generatedCode.value,
        )
    }

    private companion object {
        const val CODE_VALIDITY_DAYS = 2L
    }
}

class RepresentativeEmailAlreadyExists(
    val email: String,
) : RuntimeException(
        "A Representative with email $email already exists",
    )
