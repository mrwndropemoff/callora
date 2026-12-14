# Contributing to Callora

Use JDK 17 or 21 and the checked-in Maven wrapper. Keep production code compatible with Java 17. Run `./mvnw clean verify` for the library, then `./mvnw clean install` and the [consumer tests](examples/README.md). Run the isolated Oracle script for JDBC mapping or SQL changes.

Explain the use case and add a regression test for each fix. Include both a valid compilation and a diagnostic test for changes to declaration rules. Keep examples generic and remove data, credentials, internal addresses and generated files from submissions. Describe the commands run and any tests you could not execute in the pull request.

Report vulnerabilities privately using the [security policy](SECURITY.md). Contributions are licensed under Apache 2.0.
