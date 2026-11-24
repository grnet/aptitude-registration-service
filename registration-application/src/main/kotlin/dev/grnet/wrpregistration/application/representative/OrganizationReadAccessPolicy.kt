package dev.grnet.wrpregistration.application.representative

import dev.grnet.wrpregistration.domain.representatives.Representative

class OrganizationReadAccessDenied :
    RuntimeException(
        "Active verified organization membership required",
    )

class OrganizationReadAccessPolicy {
    fun requireAccess(representative: Representative) {
        if (
            !representative.active ||
            !representative.emailVerified ||
            representative.orgInternalId == null ||
            representative.joinedAt == null
        ) {
            throw OrganizationReadAccessDenied()
        }
    }
}
