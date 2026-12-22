package dev.grnet.wrpregistration.application.code

interface ValidationCodeDelivery {
    /**
     * Emails the registration code.
     *
     * Throws [ValidationCodeDeliveryFailure] when the mail server cannot
     * accept the message (for example it is down or rejects it).
     */
    fun sendRegistrationCode(
        email: String,
        rawCode: String,
    )
}

class ValidationCodeDeliveryFailure(
    cause: Throwable,
) : RuntimeException("Validation code delivery failed", cause)
