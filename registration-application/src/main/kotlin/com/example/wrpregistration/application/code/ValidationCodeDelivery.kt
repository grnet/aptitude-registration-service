package com.example.wrpregistration.application.code

interface ValidationCodeDelivery {

    fun sendRegistrationCode(
        email: String,
        rawCode: String,
    )
}
