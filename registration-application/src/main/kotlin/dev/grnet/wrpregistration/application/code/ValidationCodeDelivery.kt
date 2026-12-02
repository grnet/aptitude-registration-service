package dev.grnet.wrpregistration.application.code

interface ValidationCodeDelivery {
    fun sendRegistrationCode(
        email: String,
        rawCode: String,
    )
}
