package dev.grnet.wrpregistration.presentation.cli

import dev.grnet.wrpregistration.application.organization.OrganizationAdminService
import dev.grnet.wrpregistration.application.trustlists.PublishedTrustListSnapshot

data class TrustListAdminArguments(
    val mode: String,
    val organizationId: String? = null,
    val domain: String? = null,
    val operator: String? = null,
) {
    companion object {
        fun parse(args: Array<String>): TrustListAdminArguments {
            val modes = setOf("--sync", "--list", "--add-domain", "--help")
            val values = setOf("--organization-id", "--domain", "--operator")
            val parsed = linkedMapOf<String, String>()
            var mode: String? = null
            var index = 0
            while (index < args.size) {
                val flag = args[index++]
                if (flag in modes) {
                    require(mode == null) { "Choose exactly one mode" }
                    mode = flag
                } else {
                    require(flag in values && flag !in parsed) { "Unknown or duplicate option: $flag" }
                    require(index < args.size) { "Missing value for $flag" }
                    val value = args[index++]
                    require(value.isNotBlank() && !value.startsWith("--")) { "Missing value for $flag" }
                    parsed[flag] = value
                }
            }
            val selected = requireNotNull(mode) { "Choose --sync, --list or --add-domain" }
            if (selected == "--add-domain") {
                require(parsed.keys == values) { "Add requires --organization-id, --domain and --operator" }
            } else {
                require(parsed.isEmpty()) { "This mode accepts no additional options" }
            }
            return TrustListAdminArguments(
                selected,
                parsed["--organization-id"],
                parsed["--domain"],
                parsed["--operator"],
            )
        }
    }
}

class TrustListAdminCommand(
    private val organizations: OrganizationAdminService,
    private val sync: () -> PublishedTrustListSnapshot,
    private val output: (String) -> Unit,
) {
    fun execute(args: TrustListAdminArguments) {
        when (args.mode) {
            "--sync" -> {
                val snapshot = sync()
                output("Synced ${snapshot.records.size} unique entries to the database at ${snapshot.collectedAt}")
            }
            "--list" -> {
                output("Organization ID\tName\tDomain(s)")
                organizations.list().forEach { org ->
                    val domains = org.domains.joinToString(", ").ifEmpty { "-" }
                    output("${org.organizationId}\t${org.name}\t$domains")
                }
            }
            "--add-domain" -> {
                val added =
                    organizations.addDomain(
                        requireNotNull(args.organizationId),
                        requireNotNull(args.domain),
                        requireNotNull(args.operator),
                    )
                output(if (added) "Domain added successfully" else "Domain already assigned to this Organization.")
            }
            else -> error("Unsupported command")
        }
    }
}
