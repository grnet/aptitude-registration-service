package dev.grnet.wrpregistration.infrastructure.notification

import dev.grnet.wrpregistration.application.code.ValidationCodeDelivery
import dev.grnet.wrpregistration.application.code.ValidationCodeDeliveryFailure
import org.springframework.mail.MailException
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender

class MailValidationCodeDelivery(
    private val mailSender: JavaMailSender,
    private val fromAddress: String,
) : ValidationCodeDelivery {
    init {
        require(fromAddress.isNotBlank()) {
            "Validation-code sender address must not be blank"
        }
    }

    override fun sendRegistrationCode(
        email: String,
        rawCode: String,
    ) {
        sendCode(
            email = email,
            rawCode = rawCode,
            subject = REGISTRATION_SUBJECT,
            purpose = "validate your registration",
        )
    }

    private fun sendCode(
        email: String,
        rawCode: String,
        subject: String,
        purpose: String,
    ) {
        require(email.isNotBlank()) {
            "Registration-code recipient must not be blank"
        }
        require(rawCode.isNotBlank()) {
            "Registration code must not be blank"
        }

        val message =
            SimpleMailMessage().apply {
                from = fromAddress
                setTo(email)
                this.subject = registerEmailSubject(subject)
                text =
                    """
                    Use the following code to $purpose:

                    $rawCode

                    This code expires in 2 days.
                    """.trimIndent()
            }

        try {
            mailSender.send(message)
        } catch (failure: MailException) {
            throw ValidationCodeDeliveryFailure(failure)
        }
    }

    private companion object {
        const val REGISTRATION_SUBJECT =
            "Your registration code"
    }
}
