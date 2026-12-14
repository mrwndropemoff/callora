# Architecture and release process

| Artifact | Responsibility |
| --- | --- |
| `callora-parent` | Maven build, versions, project metadata and publication settings |
| `callora-core` | Public annotations, configuration, dialect, JDBC execution, type mappings and exceptions. No runtime dependencies beyond the JDK. |
| `callora-processor` | Standard javac processor, validation and Java source generation. Depends on core. |
| `callora-quarkus` | CDI settings producer and bean discovery descriptor. The application supplies Jakarta CDI and MicroProfile Config. |

The processor registers through `META-INF/services/javax.annotation.processing.Processor`. It handles only the three Callora annotations. Validation builds an ordered parameter list for each method before writing any source for that client. The generated code uses direct record accessors and constructors. It needs no runtime reflection or dynamic proxy for procedure execution.

`JdbcTypes` defines how each Java type binds, registers and reads a JDBC value. Add a new typed mapping there and cover it with a compiler test and a database round trip. The processor uses the same registry. `DatabaseDialect.callSql` translates a schema, procedure and ordered parameter names into a statement. New dialects must validate identifiers, preserve slot order and account for vendor-specific semantics. Only Oracle is shipped.

## Verification

`./mvnw clean verify` runs core and compiler tests and packages all three libraries with source and Javadoc JARs. Use `./mvnw clean install` before testing the [independent consumers](../examples/). CI builds on Java 17 and 21 and runs a disposable Oracle Free database on Java 17. The Quarkus tests use H2 for pool and transaction checks.

## Release checklist

1. Align the parent and child POM versions, SCM tag, consumer versions, README, changelog and `docs/releases/vX.Y.Z.md`.
2. Review all changes and wait for CI on the intended main commit. Only trusted maintainers should push version tags.
3. Push an annotated `vX.Y.Z` tag. The release workflow checks the version, tests the build and deploys the parent and attached artifacts to GitHub Packages using a job-scoped token.
4. A separate job with package read access builds both consumers from an empty Maven repository and checks source and Javadoc archives. The final job creates the GitHub Release from the versioned notes. If verification fails after deployment, rerun only failed jobs and inspect the registry before attempting a second deployment.

Maven Central is a future destination. The POM includes project, developer, Apache license and SCM metadata. Namespace verification, signing keys and Central publishing credentials remain separate release work. No Central deployment is configured.
