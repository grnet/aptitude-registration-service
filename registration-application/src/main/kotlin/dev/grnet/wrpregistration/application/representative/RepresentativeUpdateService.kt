package dev.grnet.wrpregistration.application.representative

import dev.grnet.wrpregistration.application.code.NewEmailChangeValidationCode
import dev.grnet.wrpregistration.application.code.ValidationCodeDelivery
import dev.grnet.wrpregistration.application.code.ValidationCodeGenerator
import dev.grnet.wrpregistration.application.code.ValidationCodeRepository
import dev.grnet.wrpregistration.domain.representatives.Representative
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.UUID

sealed interface RepresentativeFieldUpdate<out T> {
    data object Unchanged : RepresentativeFieldUpdate<Nothing>

    data object Clear : RepresentativeFieldUpdate<Nothing>

    data class Set<T>(
        val value: T,
    ) : RepresentativeFieldUpdate<T>
}

data class UpdateRepresentativeCommand(
    val representativeKeycloakId: UUID,
    val email: RepresentativeFieldUpdate<String> =
        RepresentativeFieldUpdate.Unchanged,
    val firstName: RepresentativeFieldUpdate<String> =
        RepresentativeFieldUpdate.Unchanged,
    val lastName: RepresentativeFieldUpdate<String> =
        RepresentativeFieldUpdate.Unchanged,
)

@Transactional
class RepresentativeUpdateService(
    private val representativeRepository: RepresentativeRepository,
    private val representativeIdentityProvider: RepresentativeIdentityProvider,
    private val validationCodeGenerator: ValidationCodeGenerator,
    private val validationCodeRepository: ValidationCodeRepository,
    private val validationCodeDelivery: ValidationCodeDelivery,
    private val clock: Clock = Clock.systemUTC(),
    private val idGenerator: () -> UUID = UUID::randomUUID,
) {
    /** Applies an authenticated Representative profile update atomically. */
    fun update(command: UpdateRepresentativeCommand): Representative {
        val current =
            representativeRepository.findByKeycloakId(
                command.representativeKeycloakId,
            ) ?: throw RepresentativeNotFound(command.representativeKeycloakId)
        val updatedAt = clock.instant()
        val firstName =
            requiredValue(
                update = command.firstName,
                current = current.firstName,
                fieldName = "firstName",
            )
        val lastName =
            requiredValue(
                update = command.lastName,
                current = current.lastName,
                fieldName = "lastName",
            )
        val updatedRepresentative =
            updateNamesIfNeeded(
                current = current,
                firstName = firstName,
                lastName = lastName,
                updatedAt = updatedAt,
            )

        requestEmailChangeIfNeeded(
            command = command,
            current = current,
            requestedAt = updatedAt,
        )

        return updatedRepresentative
    }

    private fun updateNamesIfNeeded(
        current: Representative,
        firstName: String,
        lastName: String,
        updatedAt: java.time.Instant,
    ): Representative {
        if (firstName == current.firstName && lastName == current.lastName) {
            return current
        }

        representativeIdentityProvider.changeNames(
            representativeKeycloakId = current.keycloakID,
            firstName = firstName,
            lastName = lastName,
        )
        return current
            .changeNames(
                firstName = firstName,
                lastName = lastName,
                changedAt = updatedAt,
            ).also(representativeRepository::save)
    }

    private fun requestEmailChangeIfNeeded(
        command: UpdateRepresentativeCommand,
        current: Representative,
        requestedAt: java.time.Instant,
    ) {
        val email = requestedEmail(command.email) ?: return
        if (email == current.email) {
            return
        }
        if (representativeRepository.existsByEmail(email)) {
            throw RepresentativeEmailAlreadyExists(email)
        }

        val generatedCode = validationCodeGenerator.generate()
        validationCodeRepository.replaceEmailChange(
            NewEmailChangeValidationCode(
                id = idGenerator(),
                representativeInternalId = current.internalID,
                newEmail = email,
                codeHashHex = generatedCode.hashHex,
                createdAt = requestedAt,
                expiresAt =
                    requestedAt.plus(
                        CODE_VALIDITY_DAYS,
                        ChronoUnit.DAYS,
                    ),
            ),
        )
        validationCodeDelivery.sendEmailChangeCode(
            email = email,
            rawCode = generatedCode.value,
        )
    }

    private fun requiredValue(
        update: RepresentativeFieldUpdate<String>,
        current: String,
        fieldName: String,
    ): String =
        when (update) {
            RepresentativeFieldUpdate.Unchanged -> current
            RepresentativeFieldUpdate.Clear ->
                throw InvalidRepresentativeUpdate(
                    "$fieldName cannot be null",
                )

            is RepresentativeFieldUpdate.Set ->
                update.value.takeIf(String::isNotBlank)
                    ?: throw InvalidRepresentativeUpdate(
                        "$fieldName must not be blank",
                    )
        }

    private fun requestedEmail(update: RepresentativeFieldUpdate<String>): String? =
        when (update) {
            RepresentativeFieldUpdate.Unchanged -> null
            RepresentativeFieldUpdate.Clear ->
                throw InvalidRepresentativeUpdate("email cannot be null")

            is RepresentativeFieldUpdate.Set ->
                update.value.takeIf(String::isNotBlank)
                    ?: throw InvalidRepresentativeUpdate(
                        "email must not be blank",
                    )
        }

    private companion object {
        const val CODE_VALIDITY_DAYS = 2L
    }
}

class InvalidRepresentativeUpdate(
    val reason: String,
) : RuntimeException(reason)
