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

## Release automation

The opt-in `central` profile stages a bundle using the Sonatype plugin. The workflow signs files separately and uses the Portal API to preserve deployment state across retries. The existing 0.1.0 release uses its original GitHub Packages bytes. See the [release guide](releasing.md) for setup, verification and recovery.
