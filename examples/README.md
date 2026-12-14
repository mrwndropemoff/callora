# Running the consumers

Each example has its own Maven build. Run these commands from the repository root with Java 17 or 21. For a version already on Central, Maven can resolve it anonymously. Otherwise use the GitHub Packages credentials described in the [installation guide](../README.md) or run `./mvnw clean install` first to test against local artifacts.

```sh
./mvnw -f examples/plain-java/pom.xml clean verify
./mvnw -f examples/quarkus/pom.xml clean verify
```

The plain Java test constructs `InventoryClientImpl` with a mock JDBC data source. It checks the SQL, bindings and return value. The Quarkus test starts the application and injects the generated client into `InventoryService`. H2 reports the submitted Oracle block in a syntax error, which the test uses to verify schema configuration and error propagation. A second test uses a fixed SQL statement with the managed pool to confirm a caller rollback undoes a write. H2 cannot execute PL/SQL.

## Oracle Free

To exercise actual PL/SQL, run the following command with Docker, Bash and OpenSSL available.

```sh
examples/plain-java/test-oracle.sh
```

Set `CONTAINER_ENGINE=podman` to use Podman. The script starts a disposable Oracle Free container with a random application user, publishes a port on loopback, waits for initialization and runs the Maven `oracle` profile. It removes the container and anonymous volumes on exit. Extra arguments are passed to Maven. The tests install [inventory procedures](plain-java/src/test/resources/inventory.sql) and exercise standalone and packaged calls, reordered named arguments, nulls, driver errors and all supported mappings.

For a Quarkus application targeting Oracle, replace `quarkus-jdbc-h2` with `quarkus-jdbc-oracle`, set `quarkus.datasource.db-kind=oracle`, configure the JDBC URL and supply credentials using your application's secret management. Match the schema and client declarations to your own procedures.
