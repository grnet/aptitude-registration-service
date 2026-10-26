[PLANS]
- 2026-10-21T19:29+03:00 [USER] Continue incrementally; next implementation work is deferred until the user requests it.
- 2026-10-21T21:35+03:00 [USER] Next incremental step is an integration test for the JDBC organization adapter before adding another adapter.
- 2026-10-21T22:12+03:00 [USER] Next implementation step is the JDBC adapter for the existing `RepresentativeRepository` port.
- 2026-10-21T22:46+03:00 [USER] Next step is Spring composition of `OrganizationService` plus a transaction boundary around organization creation.
- 2026-10-21T23:21+03:00 [USER] Transaction behavior is complete; begin the organization HTTP presentation contract from the authoritative OpenAPI schema.
- 2026-10-21T23:48+03:00 [USER] Next step is explicit stateless OAuth2 resource-server security with JWT validation and OpenAPI-aligned public/protected routes.
- 2026-10-22T00:20+03:00 [USER] Document the layered architecture and test workflows, then split current work into understandable thematic commits without creating the commits yet.

[DECISIONS]
- 2026-10-21T19:29+03:00 [USER] Use pragmatic layered architecture with domain, application, infrastructure, presentation, and configuration layers.
- 2026-10-21T19:29+03:00 [USER] Preserve the project's existing ID/Id naming choices; avoid naming-only refactors.
- 2026-10-21T19:29+03:00 [CODE] OrganizationService coordinates separate OrganizationRepository and RepresentativeRepository contracts; repositories do not depend on each other.
- 2026-10-21T19:40+03:00 [USER] RepresentativeRepository lives in its own `application.representative` package.

[PROGRESS]
- 2026-10-21T19:29+03:00 [CODE] Refactored existing organization application files and their unit test without adding application features.
- 2026-10-21T19:29+03:00 [CODE] Added an ArchUnit rule preventing application imports from presentation, infrastructure, or configuration.
- 2026-10-21T21:35+03:00 [CODE] Added `JdbcOrganizationRepository`, implementing the application port with Spring `JdbcClient` and the existing organizations schema.
- 2026-10-21T22:39+03:00 [CODE] Added `JdbcRepresentativeRepository` with Keycloak-ID lookup, row mapping, and insert/update persistence.
- 2026-10-21T23:15+03:00 [CODE] Wired `OrganizationService` through explicit Spring configuration and made the service class transactional/proxyable through the Kotlin Spring plugin.
- 2026-10-21T23:21+03:00 [CODE] Added and verified an integration test proving organization persistence rolls back when the representative write fails.
- 2026-10-21T23:35+03:00 [CODE] Added OpenAPI-aligned organization request/response models with validation and presentation-to-application/domain mapping.
- 2026-10-21T23:40+03:00 [CODE] Added `OrganizationController` for authenticated `POST /api/v1/organizations`, returning OpenAPI-aligned `201 Created`, body, and Location header.
- 2026-10-21T23:47+03:00 [CODE] Added `OrganizationControllerTest` covering authenticated creation, exact request-to-command mapping, response JSON, Location header, and invalid-request rejection.
- 2026-10-22T00:08+03:00 [CODE] Added stateless OAuth2 resource-server security with JWT validation, OpenAPI public routes, protected remaining routes, and startup-safe issuer/JWK configuration.
- 2026-10-22T00:16+03:00 [CODE] Added security coverage for unauthenticated organization creation (`401`), CSRF-free authenticated POSTs, and unauthenticated health access (`200`).
- 2026-10-22T00:20+03:00 [CODE] Replaced the generated README with project-specific architecture, local/container execution, verbose testing, reports, and local runtime documentation.

[DISCOVERIES]
- 2026-10-21T19:29+03:00 [TOOL] Full `./gradlew test --console=plain` passed in 13 seconds after the refactor.
- 2026-10-21T21:35+03:00 [TOOL] Full test suite passed after adding `JdbcOrganizationRepository`; its actual PostgreSQL queries are not covered yet.
- 2026-10-21T22:12+03:00 [TOOL] `JdbcOrganizationRepositoryTest` passed alone, and the complete test suite passed in 15 seconds.
- 2026-10-21T22:39+03:00 [TOOL] Full test suite, including architecture and PostgreSQL integration tests, passed in 16 seconds after adding the representative adapter.
- 2026-10-21T22:46+03:00 [TOOL] `JdbcRepresentativeRepositoryTest` passed alone in 9 seconds; the complete suite passed in 22 seconds.
- 2026-10-21T22:50+03:00 [TOOL] Spring context fails with `StackOverflowError` because the bean method `OrganizationService` has the same capitalized name as the class and recursively resolves its body call to itself.
- 2026-10-21T23:06+03:00 [TOOL] Lowercasing the bean method fixed recursion, but method-only `@Transactional` left `OrganizationService` final; Spring CGLIB fails with `Cannot subclass final class`. Move `@Transactional` to the class so the Kotlin Spring compiler plugin opens it.
- 2026-10-21T23:15+03:00 [TOOL] A forced rerun of `RegistrationApplicationTests` passed in 12 seconds, confirming that the transactional Spring proxy and application context now start successfully.
- 2026-10-21T23:21+03:00 [TOOL] The rollback test passed alone in 12 seconds and the complete suite passed in 34 seconds; test-only `@Primary` configuration does not leak into other contexts.
- 2026-10-21T23:35+03:00 [TOOL] Forced full compilation and test execution passed in 36 seconds after adding presentation models; `CreateOrganizationRequest` should be a data class for value semantics.
- 2026-10-21T23:40+03:00 [TOOL] Full suite passed in 34 seconds after adding the controller. Spring Boot 4.1.1 provides `WebMvcTest` under `org.springframework.boot.webmvc.test.autoconfigure` and Spring 7 provides `MockitoBean` under `org.springframework.test.context.bean.override.mockito`.
- 2026-10-21T23:47+03:00 [TOOL] Java Mockito `any()` caused a Kotlin non-null NPE during stubbing; exact `OrganizationCommands` value stubbing fixed it. The MVC test passed in 7 seconds and the complete suite passed in 34 seconds.
- 2026-10-22T00:00+03:00 [TOOL] Initial security configuration does not compile because Spring Security 7 exposes `Jwt.subject` as nullable while the explicit `JwtAuthenticationToken` name is non-null; the custom converter is unnecessary because the default converter already uses `sub`.
- 2026-10-22T00:08+03:00 [TOOL] Corrected security configuration passed the MVC test in 7 seconds and the complete suite in 34 seconds without contacting Keycloak during startup.
- 2026-10-22T00:16+03:00 [TOOL] `@WebMvcTest` initially loaded Boot's default JWT filter chain (yielding CSRF `403`); explicitly importing `SecurityConfiguration` made the slice exercise production rules. Targeted tests passed in 14 seconds and the full suite in 34 seconds.
- 2026-10-22T00:20+03:00 [TOOL] Existing history uses small feature-oriented commits. Current work can remain buildable as five ordered commits: persistence, transactional application wiring, security, HTTP presentation, and docs; `.agent/CONTINUITY.md` should not be staged.

[OUTCOMES]
- 2026-10-21T19:29+03:00 [TOOL] Domain, application, architecture, Flyway, and Testcontainers tests all pass.
