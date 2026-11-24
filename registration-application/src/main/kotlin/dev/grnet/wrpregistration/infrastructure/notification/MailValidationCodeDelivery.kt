package dev.grnet.wrpregistration.infrastructure.notification

import dev.grnet.wrpregistration.application.code.ValidationCodeDelivery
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

    override fun sendEmailChangeCode(
        email: String,
        rawCode: String,
    ) {
        sendCode(
            email = email,
            rawCode = rawCode,
            subject = EMAIL_CHANGE_SUBJECT,
            purpose = "validate your new email address",
        )
    }

    override fun sendInvitationCode(
        email: String,
        rawCode: String,
    ) {
        sendCode(
            email = email,
            rawCode = rawCode,
            subject = INVITATION_SUBJECT,
            purpose = "accept your Organization invitation",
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
                this.subject = subject
                text =
                    """
                    Use the following code to $purpose:

                    $rawCode

                    This code expires in 2 days.
                    """.trimIndent()
            }

        mailSender.send(message)
    }

    private companion object {
        const val REGISTRATION_SUBJECT =
            "Validate your WRP registration"
        const val EMAIL_CHANGE_SUBJECT =
            "Validate your new WRP email address"
        const val INVITATION_SUBJECT =
            "Accept your WRP Organization invitation"
    }
}
