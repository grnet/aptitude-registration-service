package com.example.wrpregistration.application.organization

import com.example.wrpregistration.domain.organization.Organization
import com.example.wrpregistration.domain.representatives.Representative

data class OrganizationDetails (
    val organization: Organization,
    val members: List<Representative>,
)