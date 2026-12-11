package dev.grnet.registrar

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class RegistrarApplication

fun main(args: Array<String>) {
    runApplication<RegistrarApplication>(*args)
}
