package dev.grnet.wrpregistration.application.code

interface ValidationCodeDelivery {

    fun sendRegistrationCode(
        email: String,
        rawCode: String,
    )

    fun sendEmailChangeCode(
        email: String,
        rawCode: String,
    )

    fun sendInvitationCode(
        email: String,
        rawCode: String,
    )
}
