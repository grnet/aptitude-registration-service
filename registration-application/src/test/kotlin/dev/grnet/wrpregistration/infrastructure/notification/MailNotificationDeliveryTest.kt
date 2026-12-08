package dev.grnet.wrpregistration.infrastructure.notification

import org.junit.jupiter.api.Test
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSenderImpl
import kotlin.test.assertEquals

class MailNotificationDeliveryTest {
    @Test
    fun `the subject starts with the Register tag`() {
        val mailSender = LastMessageMailSender()
        val delivery = MailNotificationDelivery(sender = mailSender, from = "no-reply@example.com")

        delivery.send(
            email = "maria@example.com",
            subject = "Accepted: edit of wrp-acme",
            body = "The application to edit the WRP wrp-acme was accepted.",
        )

        assertEquals("[WRP Register] Accepted: edit of wrp-acme", mailSender.sentMessage?.subject)
    }
}

private class LastMessageMailSender : JavaMailSenderImpl() {
    var sentMessage: SimpleMailMessage? = null
        private set

    override fun send(vararg simpleMessages: SimpleMailMessage) {
        sentMessage = SimpleMailMessage(simpleMessages.single())
    }
}
