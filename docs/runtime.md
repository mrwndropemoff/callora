# Configuration, transactions and failures

## Plain Java

The generated implementation has constructors for a data source alone or a data source and immutable settings.

```java
var settings = CalloraConfig.from("WAREHOUSE", "oracle", true);
InventoryClient client = new InventoryClientImpl(dataSource, settings);
```

Use `CalloraConfig.defaults()` for an unqualified call with timing disabled. A null, empty or whitespace-only schema leaves the procedure name unprefixed. A nonblank schema is trimmed and validated before any connection is opened. Configure separate client instances to use separate data sources. The application owns the pool.

## Quarkus

Add `callora-quarkus` to the application compile classpath and `callora-processor` to the processor path. The processor detects the integration and emits an application-scoped bean with constructor injection. A CDI producer in the integration JAR reads MicroProfile Config and supplies a singleton configuration. No application-side producer or generated-class registration is needed.

```properties
quarkus.datasource.db-kind=oracle
quarkus.datasource.jdbc.url=jdbc:oracle:thin:@//localhost:1521/FREEPDB1
callora.schema=WAREHOUSE
callora.dialect=oracle
callora.logging.enabled=false
```

Supply the default data source credentials separately, for example through `QUARKUS_DATASOURCE_USERNAME` and `QUARKUS_DATASOURCE_PASSWORD`. The three Callora properties are optional. They apply to every injected client. Place the client in the application or ensure its dependency is indexed by Quarkus. Use [Quarkus CDI discovery](https://quarkus.io/guides/cdi-reference#bean_discovery) and [data source configuration](https://quarkus.io/guides/datasource) for details.

## Resource lifecycle

Each invocation obtains a connection from the supplied data source, prepares one call, materializes the result, then closes the statement and connection handle using try-with-resources. JDBC calls block. Use a worker thread when running in a reactive application. Client instances keep no request state and can be shared with a thread-safe data source and dialect.

Wrap the calling service in `@Transactional` when a Quarkus transaction should cover multiple calls. A managed pool can enlist each handle in that transaction. Plain Java calls follow the data source's auto-commit and enlistment behavior. With a non-enlisting pool, separate calls can use different physical connections. For an atomic group of calls, supply a transaction-aware data source. Disabling auto-commit alone is insufficient. Callora never calls commit, rollback or setAutoCommit. Procedures can still change transaction state themselves.

## Exceptions and diagnostics

| Exception | Action |
| --- | --- |
| `ConfigurationException` | Check schema syntax, dialect name, data source and settings. |
| `ParameterMappingException` | Check the supplied record and the range and scale of numeric results. |
| `ProcedureExecutionException` | Inspect `getProcedure()`, `getSQLState()`, `getErrorCode()` and the original `SQLException` in `getCause()`. |

The common base class is `CalloraException`, an unchecked exception. Callora leaves business status codes unchanged. It does not retry failures, since a procedure may have side effects. When cleanup fails alongside the original JDBC operation, check suppressed exceptions on the cause.

Opt-in logging uses `System.Logger` at INFO. Timing includes connection acquisition, execution, mapping and cleanup for successful and failed attempts. Parameter values are excluded. Driver messages, nested exceptions, and application-level logs may contain sensitive information. Review redaction before sharing diagnostics.
