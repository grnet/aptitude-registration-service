package dev.grnet.wrpregistration.application.representative

import java.util.UUID

class RepresentativeNotFound(
    val keycloakId: UUID,
) : RuntimeException(
        "Representative with Keycloak ID $keycloakId was not found",
    )
