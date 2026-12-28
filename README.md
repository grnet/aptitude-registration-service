# EUDIW Registration Application

Proof of concept for the EUDIW registration backend. The application is written
in Kotlin, uses Spring Boot, stores data in PostgreSQL, and validates bearer
tokens as an OAuth2 resource server.

No local Kotlin or system-wide Gradle installation is required. The Gradle
wrapper downloads the correct Gradle and Kotlin versions for the project.

## Repository layout

The Git repository contains the Gradle application in a subdirectory:

```text
registration-application/          Git repository root
├── README.md
├── docker-compose.yaml            Local PostgreSQL
├── execute_gradle_tests.sh        Container-based test command
└── registration-application/      Gradle project
    ├── build.gradle.kts
    ├── gradlew
    └── src/
```

Commands that start with `./gradlew` must therefore run from the Gradle project:

```bash
cd registration-application
```

## Project map and profile extensions

The application is one Gradle module with five logical packages. The diagrams
below keep the dependency direction visible while separating the runtime
profiles. Blue is the shared application core; green is an environment service;
amber is a profile extension.

### Shared application core

```mermaid
flowchart LR
    HTTP["HTTP / JWT"] --> P["presentation<br/>REST API and validation"]
    P --> A["application<br/>Use cases and workflows"]
    A --> D["domain<br/>Entities and business rules"]
    I["infrastructure<br/>Adapters and persistence"] --> A
    C["configuration<br/>Wiring and security"] -.-> P
    C -.-> A
    C -.-> I
    classDef core fill:#dbeafe,stroke:#1d4ed8,color:#172554
    class P,A,D,I,C core
```

### `prod` deployment

```mermaid
flowchart TB
    WEB["Caddy<br/>HTTPS / reverse proxy"] --> APP["registration-application"]
    APP --> DB[("PostgreSQL")]
    APP --> KC["Keycloak<br/>OIDC + users"]
    APP --> SMTP["External SMTP"]
    classDef core fill:#dbeafe,stroke:#1d4ed8,color:#172554
    classDef env fill:#dcfce7,stroke:#15803d,color:#14532d
    class APP core
    class WEB,DB,KC,SMTP env
```

### `test` / local development

```mermaid
flowchart TB
    APP["registration-application<br/>Spring local"] --> DB[("PostgreSQL")]
    APP --> KC["Keycloak"]
    APP --> MAIL["Mailpit<br/>email inbox"]
    PG["pgAdmin"] --> DB
    APP -.-> AUTO["Automatic acceptance<br/>local property"]
    classDef core fill:#dbeafe,stroke:#1d4ed8,color:#172554
    classDef env fill:#dcfce7,stroke:#15803d,color:#14532d
    classDef ext fill:#fef3c7,stroke:#b45309,color:#78350f
    class APP core
    class DB,KC,MAIL,PG env
    class AUTO ext
```

### Optional `demo` extensions

```mermaid
flowchart LR
    FETCH["Published trust lists"] --> VERIFY["Fetch / verify / deduplicate"]
    VERIFY --> TRUST["Existing trust-list consumer"] --> PROFILE["/api/v1/me dashboard"]
    ORG["OrganizationListSource"] -.-> PROFILE
    CA["CertificateAuthorityPort<br/>unavailable / openssl / partner"] -.-> APP["application + infrastructure"]
    classDef core fill:#dbeafe,stroke:#1d4ed8,color:#172554
    classDef ext fill:#fef3c7,stroke:#b45309,color:#78350f
    class PROFILE,APP core
    class FETCH,VERIFY,TRUST,ORG,CA ext
```

| Profile / configuration | Core and extensions |
| --- | --- |
| Compose `prod` | Backend, PostgreSQL, Keycloak. The server overlay adds Caddy; configure external SMTP. |
| Compose `test` | Same core plus Mailpit and pgAdmin. |
| Spring `local` | Local defaults and automatic acceptance. **Currently selected by both Compose profiles**, including the server overlay. |
| Spring `demo` | Trust-list snapshots only when `wrp.demo.trustlist.enabled=true` and snapshot bindings are configured; can be combined with `local`. |
| Any Spring profile | Organization list uses `wrp.organizations.source=demo` by default (does not require the `demo` profile). Notifications are enabled by shared configuration. CA mode is selected with `wrp.certificate-authority.mode`; `partner` requires exactly one supplied adapter. |

`prod` and `test` are Compose profiles, not separate Spring configurations.
Automatic acceptance is property-controlled (`wrp.auto-accept.enabled`), so it
can also be enabled or disabled independently of a profile. The partner CA and
an alternative organization source are extension points, not bundled external
integrations. Trust-list snapshots enrich the dashboard without publishing
local records.

## Layered architecture

The code is organized by technical responsibility. Each layer has a clear job,
and dependencies point toward the business rules.

```text
HTTP request
    │
    ▼
presentation ─────► application ─────► domain
                         ▲                ▲
                         │                │
                    infrastructure ───────┘

configuration wires the layers together
```

The important rule is that arrows do not point back toward an outer layer. For
example, the domain does not know that Spring, HTTP, or PostgreSQL exist.

### Domain

Location:

```text
src/main/kotlin/dev/grnet/wrpregistration/domain
```

The domain contains business concepts and business rules. Examples include:

- `Organization`
- `Representative`
- organization membership rules
- application state transitions

This is the innermost layer. It does not contain controllers, SQL, Spring
annotations, or JSON models. Domain tests are fast unit tests and do not start
Spring or Docker.

### Application

Location:

```text
src/main/kotlin/dev/grnet/wrpregistration/application
```

The application layer describes what the system can do.
`RepresentativeRegistrationService`, for example, coordinates the steps required
to register a User and send them a validation code.

This layer also declares repository interfaces such as:

```text
OrganizationRepository
RepresentativeRepository
```

An interface is a contract. It says what storage operations the use case needs,
without deciding whether the data is stored in PostgreSQL, memory, or another
system. The application layer never imports the JDBC implementations.

The organization creation method is the transaction boundary. Both database
writes either succeed together or are rolled back together.

### Infrastructure

Location:

```text
src/main/kotlin/dev/grnet/wrpregistration/infrastructure
```

Infrastructure contains technical implementations of application contracts.
The current adapters use Spring JDBC:

```text
JdbcOrganizationRepository     implements OrganizationRepository
JdbcRepresentativeRepository   implements RepresentativeRepository
```

SQL and database row mapping stay in this layer. PostgreSQL schema changes are
versioned separately as Flyway migrations under:

```text
src/main/resources/db/migration
```

### Presentation

Location:

```text
src/main/kotlin/dev/grnet/wrpregistration/presentation
```

Presentation is the HTTP boundary. It contains:

- controllers and endpoint paths;
- request models and input validation;
- response models;
- conversion between HTTP data and application commands.

The presentation layer may call the application layer, but it must not execute
SQL or contain business rules. Authentication data such as the Representative's
Keycloak ID comes from the JWT `sub` claim, not from client-provided JSON.

### Configuration

Location:

```text
src/main/kotlin/dev/grnet/wrpregistration/configuration
```

Configuration is the composition layer. It connects interfaces to their
implementations and defines cross-cutting runtime behavior, including:

- dependency injection;
- stateless OAuth2/JWT security;
- public and protected routes.

### Enforced dependency rules

`ArchitectureTest` uses ArchUnit to verify that:

- domain code does not depend on outer layers or frameworks;
- application code does not depend on presentation, infrastructure, or
  configuration;
- top-level packages do not form dependency cycles.

These tests protect the architecture as the codebase grows.

## Current demo flow

The demo follows the API contract in `registration-application/src/api/openapi.json`:

```text
register user
    → receive validation email in Mailpit
    → validate registration code
    → log in through local Keycloak
    → read /api/v1/me dashboard
    → submit a registration application
    → read the pending application in the dashboard
```

The current public API does not expose a Registrar acceptance endpoint. A
submitted application therefore remains `pending` when using the documented
demo flow. Publishing and Registrar administration are intentionally outside
the public API described by the OpenAPI contract.

The dashboard is organization-scoped. It returns the authenticated
Representative, their Organization, pending applications, published controlled
records, and—when configured—trust-list entries split into
`walletRelyingParties` and `walletProviders`.

## Organization list

On startup the application loads the participating Organization list from
`src/main/resources/application.yaml` (`wrp.organizations`) through the
source-independent `OrganizationListSource` port. Registration always checks
the email domain against this list: an email whose domain is not listed gets
`422`. A Representative joins the Organization of their domain when they
validate their registration code, and the other members get an email.
The list applies in every profile. It currently contains:

| Organization | Email domain |
| --- | --- |
| `org-grnet` | `grnet.gr` |
| `org-siros` | `siros.org` |
| `org-itb` | `aegean.gr` |
| `org-pagopa` | `pagopa.it` |

The configured source is replaceable. A future SIROS-backed source can implement
the same application port without changing Organization resolution or the
dashboard contract. The writer is idempotent, so loading the same list again
does not create duplicate Organizations or domains.

## Trust-list dashboard data

Trust lists are separate from local Organization membership. The provider is
represented by the snapshot `source` URI; the application does not infer
Organization ownership from a trust-list name.

For the demo, a local JSON snapshot can be enabled with properties such as:

```yaml
wrp:
  demo:
    trustlist:
      enabled: true
      snapshots:
        - path: /path/to/snapshot.json
          source: https://trust.siros.org/example.json
          entries:
            - name: Demo Wallet
              organizationId: org-siros
              kind: WP
```

The snapshot reader validates `LoTE.TrustedEntitiesList`, requires an exact
entity-name binding, checks that the mapped Organization exists, and closes the
snapshot input stream after reading it. The resulting entries are exposed on
`GET /api/v1/me`; they are not inserted into the local controlled-record
registry.

## Certificate-authority adapter

The application has a provider-neutral `CertificateAuthorityPort` for the
future CA integration. The configuration supports these modes:

```yaml
wrp:
  certificate-authority:
    mode: unavailable # unavailable, openssl, or partner
    executable: openssl
    timeout: 10s
```

`unavailable` is the safe default and preserves the
`IntegrationUnavailable` response path. `openssl` is a local adapter that
creates an X.509 certificate in DER format, stores its Base64 representation
in the existing certificate value field, and uses an injectable process runner
for tests. `partner` is the extension point for the external CA integration;
it requires exactly one `PartnerCertAuthority` adapter.

The adapter is configuration/infrastructure work only at this stage. It is not
exposed through a new public acceptance endpoint, because such an endpoint is
not part of the current OpenAPI contract.

## Requirements

For the normal local workflow:

- Java 25
- Docker with an accessible Docker daemon

Docker is needed even when PostgreSQL is not started manually because the
integration tests use Testcontainers to create temporary PostgreSQL containers.

Check the installed Java version with:

```bash
java -version
```

Gradle should always be invoked through `./gradlew`; a global Gradle installation
is neither required nor recommended.

## Running tests locally

From the repository root:

```bash
cd registration-application
./gradlew test
```

The test suite includes:

- domain unit tests;
- application service unit tests with fake repositories;
- architecture dependency tests;
- JDBC integration tests against temporary PostgreSQL containers;
- transaction rollback integration tests;
- MVC controller and security tests;
- Spring context, Flyway, database, and health checks.

Testcontainers starts and removes its own containers. It does not use the
PostgreSQL container from `docker-compose.yaml`.

### Run a single test class

Use a wildcard when the file name and Kotlin class name are not identical:

```bash
./gradlew test --tests "*OrganizationControllerTest"
```

Other examples:

```bash
./gradlew test --tests "*OrganizationServiceTest"
./gradlew test --tests "*JdbcOrganizationRepositoryTest"
./gradlew test --tests "*LayeredArchitectureTest"
```

### Force tests to run again

Gradle may report `UP-TO-DATE` when neither inputs nor outputs changed. To force a
real execution:

```bash
./gradlew test --rerun-tasks
```

### Verbose test output

Readable detailed output:

```bash
./gradlew test --info --console=plain
```

Include Gradle stack traces when diagnosing a build failure:

```bash
./gradlew test --stacktrace --console=plain
```

Force execution and combine both options:

```bash
./gradlew test --rerun-tasks --info --stacktrace --console=plain
```

Gradle also supports `--debug`, but its output is extremely large:

```bash
./gradlew test --debug --console=plain
```

Use `--debug` only when `--info` and the HTML report are insufficient.

### Open the HTML test report

After a test run, Gradle writes a browsable report to:

```text
registration-application/build/reports/tests/test/index.html
```

When already inside the Gradle project, open it on Linux with:

```bash
xdg-open build/reports/tests/test/index.html
```

The report lists every test, duration, failure message, and stack trace.

## Running tests inside a Java container

If Java 25 is not installed locally, run the repository helper from the Git
repository root:

```bash
./execute_gradle_tests.sh
```

The script runs Gradle inside `eclipse-temurin:25-jdk` and mounts the host Docker
socket so Testcontainers can start PostgreSQL. Docker must still be installed and
running on the host.

## Running the local development stack

The repository includes a self-contained local stack:

- PostgreSQL for application data;
- Keycloak, including the local `wrp-registry` realm and its service client;
- Mailpit, which captures validation emails without sending real email;
- optionally, the application itself.

Create a local environment file once. It is intentionally ignored by Git:

```bash
cp .env.sample .env
```

Change all `change-me-...` values in `.env`, then start dependencies from the
repository root:

```bash
docker compose up -d postgres keycloak mailpit
```

Useful local addresses are:

- application health: <http://localhost:8080/actuator/health>
- Keycloak administration: <http://localhost:8081/admin>
- Mailpit inbox: <http://localhost:8025>

Start Spring Boot on the host after the services are healthy:

```bash
cd registration-application
SPRING_PROFILES_ACTIVE=local ./gradlew bootRun
```

Alternatively start the application in the Compose network as well:

```bash
docker compose --profile app up --build
```

The Keycloak realm import includes a local-only service client used by the
backend to manage Representative users. Its secret comes from `.env`; it must
never be reused outside local development. Before exercising Representative
registration, sign in as the local Keycloak administrator and assign the
`manage-users`, `query-users`, and `view-users` roles from the
`realm-management` client to the service account of
`wrp-registration-service`. `wrp-local-cli` is only a local password-grant
testing client, not a browser/frontend client.

`bootRun` is a long-running task. Gradle may display a percentage such as `85%`
while the application is running; this does not mean that startup is stuck. Stop
it with `Ctrl+C`.

Verify the public health endpoint:

```bash
curl -i http://localhost:8080/actuator/health
```

An authenticated API request also requires a reachable Keycloak-compatible OIDC
provider. Override the local defaults when necessary:

```bash
export OIDC_ISSUER_URI="https://auth.example.org/realms/wrp-registry"
export OIDC_JWK_SET_URI="https://auth.example.org/realms/wrp-registry/protocol/openid-connect/certs"
```

Stop the local stack with:

```bash
docker compose down
```

The named PostgreSQL volume is preserved by this command. To deliberately
remove all local database data, use `docker compose down --volumes`.

## Running the Bruno demo flow

Open the `bruno/wrp-registration` collection and select the `local`
environment. The environment points Bruno at:

```text
Application:  http://localhost:8080/api/v1
Keycloak:     http://localhost:8081
Mailpit:      http://localhost:8025
Email domain: grnet.gr
Organization: org-grnet
```

The collection has five folders. `1-main-flow` is the main flow: right
click, Run, or run its requests in order:

1. `01-register-user`: registers a new user with a unique email
2. `02-find-registration-email`, `03-read-registration-email`: read the
   code from Mailpit
3. `04-validate-registration-code`: the user joins the Organization
4. `05-login-keycloak`: stores the access token for the next requests
5. `06-get-profile`, `07-get-organization`, `08-list-organization-records`
6. `09-submit-create-application`: a create application with a unique
   `wrpId`
7. `10-list-applications`, `11-get-application`: the application is pending
8. `12-record-is-published`: waits until the application is accepted
   automatically, and checks that the record is published

The other folders show one flow each. Each one logs in with the user of
`1-main-flow` and runs to the end, so run 01-05 of `1-main-flow` once and
then any folder on its own:

- `2-edit-a-record`: the record is published, then an edit changes its
  intended use and adds a second one
- `3-revoke-a-record`: the record is published, then a revoke removes it
- `4-withdraw-a-pending-application`: the application is withdrawn while it is
  still pending
- `5-edit-the-organization`: sets the legal name, address and website of
  GRNET, checks that they are saved, and that the name cannot be edited

The requests that wait ask for the application every 5 seconds, for up to 2
minutes, until it is accepted (after 30 seconds in the `local` profile).

### On the server

Select the `prod` environment. The server has no Mailpit, so requests 02 and
03 of `1-main-flow` are skipped:

1. In the environment, set `email` to a real inbox and `password` (a secret,
   it is not saved in the file).
2. Run `01-register-user` and copy the code from the email into
   `registrationCode`.
3. Run the requests from `04-validate-registration-code` on.

## Continuous integration

GitHub Actions runs for every pull request and for pushes to `main`:

- `lint` runs `./gradlew ktlintCheck`;
- `test` runs `./gradlew test` with Java 25 and Docker available for
  Testcontainers;
- test reports are uploaded as workflow artifacts, including when tests fail.

The Testcontainers integration tests mark their Spring contexts dirty after
each test class. This prevents a cached datasource from pointing to a
PostgreSQL container that has already been stopped.

## Contributing

Development and pull-request conventions are documented in
[`CONTRIBUTING.md`](CONTRIBUTING.md). In brief, run `./gradlew ktlintCheck test`
from `registration-application`, keep changes focused, and never commit local
credentials or generated build output.

## Main technology choices

- Kotlin 2.3
- Java 25
- Spring Boot 4.1
- Gradle Wrapper 9.8
- PostgreSQL 18
- Flyway database migrations
- Spring JDBC
- Spring Security OAuth2 Resource Server
- JUnit 5, Testcontainers, MockMvc, Mockito, and ArchUnit
