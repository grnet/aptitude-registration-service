package com.example.wrpregistration.infrastructure.notification

import com.example.wrpregistration.application.code.ValidationCodeDelivery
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
        require(email.isNotBlank()) {
            "Registration-code recipient must not be blank"
        }
        require(rawCode.isNotBlank()) {
            "Registration code must not be blank"
        }

        val message = SimpleMailMessage().apply {
            from = fromAddress
            setTo(email)
            subject = REGISTRATION_SUBJECT
            text =
                """
                Use the following code to validate your registration:

                $rawCode

                This code expires in 2 days.
                """.trimIndent()
        }

        mailSender.send(message)
    }

    private companion object {
        const val REGISTRATION_SUBJECT =
            "Validate your WRP registration"
    }
}