package com.example.wrpregistration.presentation.error

import com.example.wrpregistration.application.organization.OrganizationAlreadyInUse
import com.example.wrpregistration.application.organization.RepresentativeNotInOrganization
import com.example.wrpregistration.domain.representatives.RepresentativeAlreadyToOrganization
import com.example.wrpregistration.application.organization.InvalidOrganizationUpdate
import com.example.wrpregistration.presentation.organization.InvalidOrganizationPatch
import com.example.wrpregistration.application.registration.ApplicationAccessDenied
import com.example.wrpregistration.application.registration.RegistrationApplicationNotFound
import com.example.wrpregistration.application.registration.RegistrationApplicationNotPending
import com.example.wrpregistration.presentation.registration.InvalidRegistrationApplicationQuery
import com.example.wrpregistration.application.registration.PublishedRegistrationRecordNotFound
import com.example.wrpregistration.application.registration.RegistrationApplicationIdentifierMismatch
import com.example.wrpregistration.application.registration.RegistrationRecordAlreadyPublished
import com.example.wrpregistration.presentation.registration.InvalidRegistrationApplicationRequest
import com.example.wrpregistration.application.record.ControlledRegistrationRecordAccessDenied
import com.example.wrpregistration.presentation.record.InvalidControlledRegistrationRecordQuery
import com.example.wrpregistration.application.code.InvalidValidationCode
import com.example.wrpregistration.application.representative.RepresentativeEmailAlreadyExists
import com.example.wrpregistration.application.representative.RepresentativeNotFound
import com.example.wrpregistration.application.invitation.InvitedRepresentativeAlreadyInOrganization
import com.example.wrpregistration.application.invitation.InvitedRepresentativeNotFound
import com.example.wrpregistration.application.invitation.InviterNotInOrganization
import com.example.wrpregistration.application.representative.InvalidRepresentativeUpdate
import com.example.wrpregistration.presentation.profile.InvalidRepresentativePatch
import java.net.URI
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
class ApiExceptionHandler {

    @ExceptionHandler(
        InvalidRepresentativePatch::class,
        InvalidRepresentativeUpdate::class,
    )
    fun handleInvalidRepresentativeUpdate(
        exception: RuntimeException,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.BAD_REQUEST,
            typeUri = "urn:problem:invalid-representative-update",
            title = "Invalid representative update",
            detail = exception.message
                ?: "The representative update is invalid.",
        )

    @ExceptionHandler(RepresentativeEmailAlreadyExists::class)
    fun handleRepresentativeEmailAlreadyExists(
        exception: RepresentativeEmailAlreadyExists,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.CONFLICT,
            typeUri =
                "urn:problem:representative-email-already-exists",
            title = "Representative email already exists",
            detail =
                "A Representative with this email address " +
                    "already exists.",
        )

    @ExceptionHandler(RepresentativeNotFound::class)
    fun handleRepresentativeNotFound(
        exception: RepresentativeNotFound,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.FORBIDDEN,
            typeUri = "urn:problem:representative-not-registered",
            title = "Representative is not registered",
            detail = "The authenticated representative is not registered.",
        )

    @ExceptionHandler(InvitedRepresentativeNotFound::class)
    fun handleInvitedRepresentativeNotFound(
        exception: InvitedRepresentativeNotFound,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.NOT_FOUND,
            typeUri = "urn:problem:invited-representative-not-found",
            title = "Invited representative was not found",
            detail = "No registered Representative has this email address.",
        )

    @ExceptionHandler(
        InvitedRepresentativeAlreadyInOrganization::class,
    )
    fun handleInvitationOrganizationConflict(
        exception: RuntimeException,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.CONFLICT,
            typeUri = "urn:problem:representative-already-in-organization",
            title = "Representative already belongs to an Organization",
            detail = exception.message
                ?: "The Organization invitation cannot be sent.",
        )

    @ExceptionHandler(InviterNotInOrganization::class)
    fun handleInviterNotInOrganization(
        exception: InviterNotInOrganization,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.FORBIDDEN,
            typeUri = "urn:problem:representative-not-in-organization",
            title = "Representative does not belong to an Organization",
            detail = exception.message
                ?: "The authenticated representative has no Organization.",
        )

    @ExceptionHandler(OrganizationAlreadyInUse::class)
    fun handleOrganizationAlreadyInUse(
        exception: OrganizationAlreadyInUse
    ) : ProblemDetail =
        createProblem(
            status = HttpStatus.CONFLICT,
            typeUri = "urn:problem:organization-id-already-in-use",
            title = "Organization ID is already in use",
            detail = "Organization ID '${exception.orgId}' is already in use.",
        )

    @ExceptionHandler(RepresentativeAlreadyToOrganization::class)
    fun handleRepresentativeAlreadyToOrganization(
        exception: RepresentativeAlreadyToOrganization
    ) : ProblemDetail =
        createProblem(
            status = HttpStatus.CONFLICT,
            typeUri = "urn:problem:representative-already-in-organization",
            title = "Representative already in an Organization",
            detail = "The representative already belongs to an organization"
        )

    @ExceptionHandler(RepresentativeNotInOrganization::class)
    fun handleRepresentativeNotInOrganization(
        exception: RepresentativeNotInOrganization
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.NOT_FOUND,
            typeUri = "urn:problem:representative-not-in-organization",
            title = "Representative does not belong to an organization",
            detail = "The representative does not belong to an organization."
        )

    @ExceptionHandler(InvalidOrganizationPatch::class)
    fun handleInvalidOrganizationPatch(
        exception: InvalidOrganizationPatch,
    ): ProblemDetail =
        createInvalidOrganizationPatchProblem(
            reason = exception.reason,
        )

    @ExceptionHandler(InvalidOrganizationUpdate::class)
    fun handleInvalidOrganizationUpdate(
        exception: InvalidOrganizationUpdate,
    ): ProblemDetail =
        createInvalidOrganizationPatchProblem(
            reason = exception.reason,
        )

    @ExceptionHandler(ApplicationAccessDenied::class)
    fun handleApplicationAccessDenied(
        exception: ApplicationAccessDenied,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.FORBIDDEN,
            typeUri = "urn:problem:application-access-denied",
            title = "Application access denied",
            detail =
                "The authenticated representative cannot access " +
                        "registration applications.",
        )

    @ExceptionHandler(RegistrationApplicationNotFound::class)
    fun handleRegistrationApplicationNotFound(
        exception: RegistrationApplicationNotFound,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.NOT_FOUND,
            typeUri = "urn:problem:registration-application-not-found",
            title = "Registration application not found",
            detail =
                "Registration application " +
                        "'${exception.applicationId}' was not found.",
        )

    @ExceptionHandler(RegistrationApplicationNotPending::class)
    fun handleRegistrationApplicationNotPending(
        exception: RegistrationApplicationNotPending,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.CONFLICT,
            typeUri = "urn:problem:registration-application-not-pending",
            title = "Registration application is not pending",
            detail =
                "Registration application " +
                        "'${exception.applicationId}' is not pending " +
                        "and cannot be withdrawn.",
        )

    @ExceptionHandler(InvalidRegistrationApplicationQuery::class)
    fun handleInvalidRegistrationApplicationQuery(
        exception: InvalidRegistrationApplicationQuery,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.BAD_REQUEST,
            typeUri = "urn:problem:invalid-application-query",
            title = "Invalid application query",
            detail = exception.reason,
        )

    @ExceptionHandler(InvalidRegistrationApplicationRequest::class)
    fun handleInvalidRegistrationApplicationRequest(
        exception: InvalidRegistrationApplicationRequest,
    ): ProblemDetail =
        createInvalidApplicationRequestProblem(
            reason = exception.message
                ?: "The application request is invalid.",
        )

    @ExceptionHandler(RegistrationApplicationIdentifierMismatch::class)
    fun handleRegistrationApplicationIdentifierMismatch(
        exception: RegistrationApplicationIdentifierMismatch,
    ): ProblemDetail =
        createInvalidApplicationRequestProblem(
            reason =
                "Application data does not contain WRP ID " +
                        "'${exception.wrpId}'.",
        )

    @ExceptionHandler(PublishedRegistrationRecordNotFound::class)
    fun handlePublishedRegistrationRecordNotFound(
        exception: PublishedRegistrationRecordNotFound,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.NOT_FOUND,
            typeUri =
                "urn:problem:published-registration-record-not-found",
            title = "Published registration record not found",
            detail =
                "Published registration record " +
                        "'${exception.wrpId}' was not found.",
        )

    @ExceptionHandler(RegistrationRecordAlreadyPublished::class)
    fun handleRegistrationRecordAlreadyPublished(
        exception: RegistrationRecordAlreadyPublished,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.CONFLICT,
            typeUri =
                "urn:problem:registration-record-already-published",
            title = "Registration record already published",
            detail =
                "A published registration record already exists " +
                        "for WRP ID '${exception.wrpId}'.",
        )

    @ExceptionHandler(
        ControlledRegistrationRecordAccessDenied::class,
    )
    fun handleControlledRegistrationRecordAccessDenied(
        exception: ControlledRegistrationRecordAccessDenied,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.FORBIDDEN,
            typeUri =
                "urn:problem:controlled-registration-record-access-denied",
            title = "Controlled registration record access denied",
            detail =
                "The authenticated representative cannot access " +
                        "controlled registration records.",
        )

    @ExceptionHandler(
        InvalidControlledRegistrationRecordQuery::class,
    )
    fun handleInvalidControlledRegistrationRecordQuery(
        exception: InvalidControlledRegistrationRecordQuery,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.BAD_REQUEST,
            typeUri =
                "urn:problem:invalid-controlled-record-query",
            title = "Invalid controlled registration record query",
            detail = exception.reason,
        )

    @ExceptionHandler(InvalidValidationCode::class)
    fun handleInvalidValidationCode(
        exception: InvalidValidationCode,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.BAD_REQUEST,
            typeUri = "urn:problem:invalid-validation-code",
            title = "Invalid validation code",
            detail =
                "The validation code is invalid, expired, " +
                        "already used, or otherwise unavailable.",
        )

    private fun createProblem(
        status: HttpStatus,
        typeUri: String,
        title: String,
        detail: String,
    ) : ProblemDetail =
        ProblemDetail.forStatusAndDetail(status, detail).apply {
            type = URI.create(typeUri)
            this.title = title
        }

    private fun createInvalidOrganizationPatchProblem(
        reason: String,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.BAD_REQUEST,
            typeUri = "urn:problem:invalid-organization-patch",
            title = "Invalid organization patch",
            detail = reason,
        )

    private fun createInvalidApplicationRequestProblem(
        reason: String,
    ): ProblemDetail =
        createProblem(
            status = HttpStatus.BAD_REQUEST,
            typeUri = "urn:problem:invalid-application-request",
            title = "Invalid application request",
            detail = reason,
        )
}
