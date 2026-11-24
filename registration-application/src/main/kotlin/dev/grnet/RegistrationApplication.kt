package dev.grnet.wrpregistration

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class RegistrationApplication

fun main(args: Array<String>) {
    runApplication<dev.grnet.wrpregistration.RegistrationApplication>(*args)
}
