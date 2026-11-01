# Next implementation steps

The currently available API is sufficient to start integrating a portal:
Representative registration and code validation, profile read/update,
Organization creation/read/update, application submission/read/withdrawal, and
controlled-record reads are implemented. The local stack described in the
README runs PostgreSQL, Keycloak and Mailpit.

## Before extending the API

1. Add focused service, MVC and PostgreSQL tests for the invitation foundation
   in commit `5307ae9`. In particular, prove unknown invitee (404), invitee
   already in an Organization (409), inviter without an Organization (403),
   exact code metadata and email delivery.
2. Start the local stack and manually verify registration, the Mailpit message,
   Keycloak user creation and code validation.
3. Decide whether the frontend uses Keycloak's Authorization Code flow. The
   current `wrp-local-cli` client only makes local password-grant testing
   possible; it is not a production browser client.

## Remaining OpenAPI work

1. Complete `POST /organization/invitations` tests and polish its API errors.
2. Implement public register reads: `GET /wrp`, `GET /wrp/{identifier}` and
   `GET /wrp/check-intended-use`.
3. For those public endpoints, introduce a dedicated signing port and a JWS
   adapter. The production signing key and X.509 chain must come from deployment
   configuration or a secret manager; do not commit private keys. JSON responses
   for `Accept: application/json` can be implemented before signing, but the
   OpenAPI contract also requires `application/jwt` with an `x5c` header.
4. Add rate limiting to the public register routes and the public code and
   registration routes.
5. Finish operational hardening tracked in `HARDENING.md`: secret management,
   audit trail, retries/outbox for email, monitoring and backup/restore tests.

## Definition of done for every slice

- Domain/application behavior has focused unit tests.
- JDBC changes have PostgreSQL/Testcontainers integration tests.
- HTTP routes have MVC/security/error-contract tests.
- `./gradlew test` passes before the commit.
- One coherent Git commit describes one feature or one operational change.
