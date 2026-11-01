package com.example.wrpregistration.application.representative

import com.example.wrpregistration.application.code.NewRegistrationValidationCode
import com.example.wrpregistration.application.code.ValidationCodeDelivery
import com.example.wrpregistration.application.code.ValidationCodeGenerator
import com.example.wrpregistration.application.code.ValidationCodeRepository
import com.example.wrpregistration.domain.representatives.Representative
import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID
import org.springframework.transaction.annotation.Transactional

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
    private val representativeIdentityProvider:
        RepresentativeIdentityProvider,
    private val validationCodeGenerator: ValidationCodeGenerator,
    private val validationCodeRepository: ValidationCodeRepository,
    private val validationCodeDelivery: ValidationCodeDelivery,
    private val clock: Clock = Clock.systemUTC(),
    private val idGenerator: () -> UUID = UUID::randomUUID,
) {

    fun register(
        command: RegisterRepresentativeCommand,
    ) {
        if (representativeRepository.existsByEmail(command.email)) {
            throw RepresentativeEmailAlreadyExists(command.email)
        }

        val registeredAt = clock.instant()
        val representativeInternalId = idGenerator()
        val validationCodeId = idGenerator()

        val keycloakId =
            representativeIdentityProvider
                .createUnverifiedRepresentative(
                    NewRepresentativeIdentity(
                        email = command.email,
                        firstName = command.firstName,
                        lastName = command.lastName,
                        password = command.password,
                    ),
                )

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
                expiresAt = registeredAt.plus(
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
