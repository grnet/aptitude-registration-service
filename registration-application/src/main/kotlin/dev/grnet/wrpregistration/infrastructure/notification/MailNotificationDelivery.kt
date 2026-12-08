package dev.grnet.wrpregistration.infrastructure.notification

import dev.grnet.wrpregistration.application.notification.NotificationDelivery
import dev.grnet.wrpregistration.application.notification.NotificationDeliveryFailure
import org.springframework.mail.MailException
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender

class MailNotificationDelivery(
    private val sender: JavaMailSender,
    private val from: String,
) : NotificationDelivery {
    override fun send(
        email: String,
        subject: String,
        body: String,
    ) {
        val message = SimpleMailMessage()
        message.from = from
        message.setTo(email)
        message.subject = registerEmailSubject(subject)
        message.text = body

        try {
            sender.send(message)
        } catch (failure: MailException) {
            throw NotificationDeliveryFailure(failure)
        }
    }
}
