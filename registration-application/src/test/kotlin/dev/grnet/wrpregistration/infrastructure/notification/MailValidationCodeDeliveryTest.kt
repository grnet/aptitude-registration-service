package dev.grnet.wrpregistration.infrastructure.notification

import dev.grnet.wrpregistration.application.code.ValidationCodeDeliveryFailure
import org.junit.jupiter.api.Test
import org.springframework.mail.MailSendException
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSenderImpl
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class MailValidationCodeDeliveryTest {
    @Test
    fun `sends the registration code in the expected email`() {
        val mailSender = CapturingMailSender()
        val delivery =
            MailValidationCodeDelivery(
                mailSender = mailSender,
                fromAddress = "registration@example.com",
            )

        delivery.sendRegistrationCode(
            email = "maria@example.com",
            rawCode = "raw-registration-code",
        )

        val message = requireNotNull(mailSender.sentMessage)
        assertEquals("registration@example.com", message.from)
        assertContentEquals(
            arrayOf("maria@example.com"),
            message.to,
        )
        assertEquals(
            "[WRP Register] Your registration code",
            message.subject,
        )
        assertEquals(
            """
            Use the following code to validate your registration:

            raw-registration-code

            This code expires in 2 days.
            """.trimIndent(),
            message.text,
        )
        assertEquals(1, mailSender.sendCount)
    }

    @Test
    fun `reports mail server failures as delivery failures`() {
        val mailFailure = MailSendException("mail server down")
        val delivery =
            MailValidationCodeDelivery(
                mailSender =
                    object : JavaMailSenderImpl() {
                        override fun send(vararg simpleMessages: SimpleMailMessage): Unit = throw mailFailure
                    },
                fromAddress = "registration@example.com",
            )

        val failure =
            assertFailsWith<ValidationCodeDeliveryFailure> {
                delivery.sendRegistrationCode(
                    email = "maria@example.com",
                    rawCode = "raw-registration-code",
                )
            }

        assertSame(mailFailure, failure.cause)
    }

    @Test
    fun `rejects a blank sender address`() {
        assertFailsWith<IllegalArgumentException> {
            MailValidationCodeDelivery(
                mailSender = CapturingMailSender(),
                fromAddress = " ",
            )
        }
    }

    @Test
    fun `rejects blank delivery values without sending`() {
        val mailSender = CapturingMailSender()
        val delivery =
            MailValidationCodeDelivery(
                mailSender = mailSender,
                fromAddress = "registration@example.com",
            )

        assertFailsWith<IllegalArgumentException> {
            delivery.sendRegistrationCode(
                email = " ",
                rawCode = "raw-registration-code",
            )
        }
        assertFailsWith<IllegalArgumentException> {
            delivery.sendRegistrationCode(
                email = "maria@example.com",
                rawCode = " ",
            )
        }

        assertEquals(0, mailSender.sendCount)
    }
}

private class CapturingMailSender : JavaMailSenderImpl() {
    var sentMessage: SimpleMailMessage? = null
        private set
    var sendCount: Int = 0
        private set

    override fun send(vararg simpleMessages: SimpleMailMessage) {
        require(simpleMessages.size == 1)
        sentMessage = SimpleMailMessage(simpleMessages.single())
        sendCount += 1
    }
}
