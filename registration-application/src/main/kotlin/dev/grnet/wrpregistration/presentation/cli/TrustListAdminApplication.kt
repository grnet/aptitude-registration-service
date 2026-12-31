package dev.grnet.wrpregistration.presentation.cli

import dev.grnet.wrpregistration.RegistrationApplication
import dev.grnet.wrpregistration.application.organization.OrganizationAdminService
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListSyncer
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val parsed =
        try {
            TrustListAdminArguments.parse(args)
        } catch (exception: IllegalArgumentException) {
            System.err.println(exception.message)
            exitProcess(2)
        }
    if (parsed.mode == "--help") {
        println("tl-sync --sync | --list | --add-domain --organization-id ID --domain DOMAIN --operator NAME")
        return
    }
    val status =
        try {
            SpringApplicationBuilder(RegistrationApplication::class.java)
                .web(WebApplicationType.NONE)
                .run(
                    "--wrp.trust-lists.enabled=${parsed.mode == "--sync"}",
                    "--wrp.trust-lists.polling-enabled=false",
                    "--wrp.auto-accept.enabled=false",
                    "--wrp.notification.enabled=false",
                ).use { context ->
                    val command =
                        TrustListAdminCommand(
                            organizations = context.getBean(OrganizationAdminService::class.java),
                            sync = { context.getBean(PublishedTrustListSyncer::class.java).sync() },
                            output = ::println,
                        )
                    try {
                        command.execute(parsed)
                        0
                    } catch (exception: IllegalArgumentException) {
                        System.err.println("Admin command rejected: ${exception.message}")
                        1
                    }
                }
        } catch (exception: Exception) {
            System.err.println("Admin command failed (${exception.javaClass.simpleName}); no success reported.")
            1
        }
    exitProcess(status)
}
