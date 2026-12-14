# Contributing

Thank you for helping improve the EUDIW Registration Application. Please keep
changes focused, explain the user-visible or architectural reason, and update
the documentation when behavior or configuration changes.

## Before opening a pull request

1. Create a short-lived branch from `main`.
2. Run formatting and tests from the Gradle project:

   ```bash
   cd registration-application
   ./gradlew ktlintCheck test
   ```

3. If the change affects the local stack or the Bruno collection, exercise the
   relevant flow and describe it in the pull request.
4. Do not commit credentials, tokens, private keys, `.env` files, build output,
   or real user data.

## Pull requests

Use a descriptive title and include:

- what changed and why;
- the tests or checks that passed;
- configuration, migration, API, or documentation changes;
- known limitations or follow-up work.

Keep pull requests reviewable. Prefer separate changes for unrelated fixes,
and include tests at the boundary that changed: domain, application,
infrastructure, presentation, or configuration.

## Design and compatibility

Keep the dependency direction described in the README. Domain code must remain
framework-free; SQL and external-service details belong in infrastructure; HTTP
mapping belongs in presentation. Use application ports when adding a replaceable
integration. Database changes must use a new Flyway migration and must not edit
an already-applied migration.

## Security

Please do not report suspected vulnerabilities in a public issue. Contact the
repository maintainers privately with a reproducible description and affected
version. Do not include secrets or personal data in the report.

By contributing, you agree that your work may be distributed under the license
chosen for this repository.
