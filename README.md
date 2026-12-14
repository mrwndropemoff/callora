# Callora

[![Maven Central](https://img.shields.io/maven-central/v/io.github.mrwndropemoff/callora-core)](https://central.sonatype.com/artifact/io.github.mrwndropemoff/callora-core)
[![CI](https://github.com/mrwndropemoff/callora/actions/workflows/ci.yml/badge.svg)](https://github.com/mrwndropemoff/callora/actions/workflows/ci.yml)
[![GitHub release](https://img.shields.io/github/v/release/mrwndropemoff/callora)](https://github.com/mrwndropemoff/callora/releases/latest)

Declarative stored procedure clients for Java. Define an interface, annotate your parameters, and let Callora generate the JDBC implementation at compile time.

```java
package org.example;

import io.github.mrwndropemoff.callora.Call;
import io.github.mrwndropemoff.callora.DbClient;
import io.github.mrwndropemoff.callora.Param;
import java.math.BigDecimal;

@DbClient
public interface InventoryClient {
    @Call("STOCK.ADJUST")
    StockResult adjust(@Param("P_PRODUCT_ID") Long id,
                       @Param("P_QUANTITY") BigDecimal quantity);

    record StockResult(@Param("P_STATUS") String status,
                       @Param("p_quantity") BigDecimal updatedQuantity) {}

    @Call("CHECK_INVENTORY")
    void checkInventory();
}
```

`P_QUANTITY` appears in both the arguments and the result. Callora binds and registers the same JDBC slot, even if its input value is null. The result constructor gets status first, then the updated quantity.

```sql
BEGIN STOCK.ADJUST(P_PRODUCT_ID => ?, P_QUANTITY => ?, P_STATUS => ?); END;
```

The generated class uses standard JDBC and closes each statement and connection handle. You can step through the generated Java source in a debugger. The compiler checks mappings without connecting to a database.

## Quick start

To try the [standalone examples](examples/) from a checkout with JDK 17 or 21, install the artifacts locally. This path needs no GitHub credentials.

```sh
./mvnw clean install
./mvnw -f examples/plain-java/pom.xml clean verify
./mvnw -f examples/quarkus/pom.xml clean verify
examples/plain-java/test-oracle.sh
```

The last command needs Docker or Podman and runs the [SQL fixtures](examples/plain-java/src/test/resources/inventory.sql) in a disposable Oracle Free container. The other commands need no Oracle server.

## Installation

Check the [versioned POM on Maven Central](https://repo.maven.apache.org/maven2/io/github/mrwndropemoff/callora-core/0.1.0/callora-core-0.1.0.pom) for availability. Once the version is published, use the configuration below with a standard Maven or Gradle installation. Central requires no account, token, custom Maven repository or settings. If the POM is unavailable, use [GitHub Packages](#install-from-github-packages) or build from source.

### Maven

Merge the following into your Maven project. The processor path enables explicit discovery and keeps the generator off the application runtime classpath. Add your JDBC driver or use a container-managed data source.

```xml
<properties>
    <maven.compiler.release>17</maven.compiler.release>
    <callora.version>0.1.0</callora.version>
</properties>
<dependencies>
    <dependency>
        <groupId>io.github.mrwndropemoff</groupId>
        <artifactId>callora-core</artifactId>
        <version>${callora.version}</version>
    </dependency>
</dependencies>
<build>
    <plugins>
        <plugin>
            <groupId>org.apache.maven.plugins</groupId>
            <artifactId>maven-compiler-plugin</artifactId>
            <version>3.14.0</version>
            <configuration>
                <annotationProcessorPaths>
                    <path>
                        <groupId>io.github.mrwndropemoff</groupId>
                        <artifactId>callora-processor</artifactId>
                        <version>${callora.version}</version>
                    </path>
                </annotationProcessorPaths>
            </configuration>
        </plugin>
    </plugins>
</build>
```

For an existing list of processors, append the path alongside the others. If you also specify `annotationProcessors`, include `io.github.mrwndropemoff.callora.processor.CalloraProcessor`. See the [plain Java POM](examples/plain-java/pom.xml).

### Gradle

In a Kotlin DSL build with the Java plugin, specify both the library and its annotation processor.

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.mrwndropemoff:callora-core:0.1.0")
    annotationProcessor("io.github.mrwndropemoff:callora-processor:0.1.0")
}
```

For a Quarkus project use `implementation("io.github.mrwndropemoff:callora-quarkus:0.1.0")` with the same annotation processor, Arc, Agroal and a JDBC driver. To generate clients in test sources, add the processor to `testAnnotationProcessor` too.

### Plain Java

Put the interface above in `src/main/java/org/example/InventoryClient.java`. From code with a configured `javax.sql.DataSource` and access to the example procedures, call the generated class directly.

```java
InventoryClient client = new InventoryClientImpl(dataSource);
InventoryClient.StockResult result = client.adjust(9L, BigDecimal.ONE);
```

The fixture returns `ADJUSTED` and `10`. To use an explicit schema, pass `CalloraConfig.from("WAREHOUSE", "oracle", false)` as the second constructor argument.

### Quarkus

Use the same processor path and add the dependency below. It brings in `callora-core` transitively. Include `quarkus-arc`, `quarkus-agroal` and `quarkus-jdbc-oracle` under the Quarkus BOM, then configure the default data source. The [Quarkus example](examples/quarkus/) uses H2 for CDI and rollback tests.

```xml
<dependency>
    <groupId>io.github.mrwndropemoff</groupId>
    <artifactId>callora-quarkus</artifactId>
    <version>0.1.0</version>
</dependency>
```

```java
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.math.BigDecimal;

@ApplicationScoped
public class InventoryService {
    @Inject InventoryClient inventory;

    @Transactional
    public InventoryClient.StockResult adjust(Long id, BigDecimal quantity) {
        return inventory.adjust(id, quantity);
    }
}
```

The generated bean uses the managed pool. The caller controls transaction boundaries. Callora never changes auto-commit, commits, or rolls back. See [runtime behavior](docs/runtime.md) for plain JDBC transaction considerations.

| Optional property | Default | Effect |
| --- | --- | --- |
| `callora.schema` | absent | Prefix procedures with a schema. Blank omits the prefix. |
| `callora.dialect` | `oracle` | Generate named PL/SQL calls. |
| `callora.logging.enabled` | `false` | Log procedure name and elapsed milliseconds, excluding values. |

## Install from GitHub Packages

[GitHub Packages requires authentication](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-apache-maven-registry) for Maven downloads, including public packages. Set `GITHUB_ACTOR` to your username and `GITHUB_TOKEN` to a personal access token (classic) with `read:packages` through your environment or secret manager. Merge this server into `~/.m2/settings.xml`. Keep credentials out of the project.

```xml
<settings>
    <servers>
        <server>
            <id>github</id>
            <username>${env.GITHUB_ACTOR}</username>
            <password>${env.GITHUB_TOKEN}</password>
        </server>
    </servers>
</settings>
```

Add these repositories to your POM alongside the [Maven configuration](#maven).

```xml
<repositories>
    <repository>
        <id>central</id>
        <url>https://repo.maven.apache.org/maven2</url>
    </repository>
    <repository>
        <id>github</id>
        <url>https://maven.pkg.github.com/mrwndropemoff/callora</url>
        <snapshots><enabled>false</enabled></snapshots>
    </repository>
</repositories>
```

For Gradle, add this repository after `mavenCentral()` inside the repositories block.

```kotlin
maven {
    url = uri("https://maven.pkg.github.com/mrwndropemoff/callora")
    credentials {
        username = System.getenv("GITHUB_ACTOR")
        password = System.getenv("GITHUB_TOKEN")
    }
    content { includeGroup("io.github.mrwndropemoff") }
}
```

## Mapping rules

Annotate each scalar argument or each component of a record argument. Return a record for outputs or `void` for none. Nested and separate records work alike. This method and its records can live inside a client interface.

```java
@Call("CREATE_ITEM")
Created create(NewItem item);

record NewItem(@Param("P_NAME") String name, @Param("P_PRICE") BigDecimal price) {}
record Created(@Param("P_ID") Long id) {}
```

| Database name occurs in | Direction |
| --- | --- |
| Inputs only | IN |
| Result only | OUT |
| Both, ignoring case | IN OUT, with identical Java types |

Duplicate names on the same side fail compilation. Null record arguments are invalid. Individual values may be null, including numeric outputs.

| Java | JDBC |
| --- | --- |
| `String` | VARCHAR |
| `BigDecimal`, `Integer`, `Long` | NUMERIC |
| `Double` | DOUBLE |
| `LocalDate` | DATE |
| `LocalDateTime`, `java.sql.Timestamp` | TIMESTAMP |
| `byte[]` | VARBINARY for Oracle RAW |

See [mapping and generated code](docs/mapping.md) for identifier rules and a generated method. JDBC failures throw `ProcedureExecutionException` with the original `SQLException`, SQL state, vendor code and procedure. `ConfigurationException` and `ParameterMappingException` distinguish invalid settings from mapping failures. All extend `CalloraException`. Applications interpret returned status values.

## Compatibility and scope

| Component | Version or scope |
| --- | --- |
| Java | 17 minimum, CI on 17 and 21 |
| Database | Oracle procedures, tested with Oracle Free 23 and ojdbc17 |
| Quarkus | JVM, default managed data source, example on 3.27.6.1 |
| MapStruct | Joint compilation tested with 1.6.3 |
| Distribution | [Check Central availability](#installation) or use GitHub Packages under `io.github.mrwndropemoff` |

Use a top-level client interface without type parameters, sealing or superinterfaces. The processor validates the Java contract. Oracle checks the actual procedure signature and grants at execution. Functions, cursors, object types, SQL arrays, quoted identifiers and named CDI data sources are outside 0.1.0. Native images are unverified.

Maintainers can preview the next release with `./scripts/release.sh X.Y.Z --dry-run`. See [publishing, signing and recovery](docs/releasing.md) for the tag workflow.

Future work includes evaluation of additional dialects and richer result mappings. See [architecture and releases](docs/architecture.md), [changelog](CHANGELOG.md), [contributing](CONTRIBUTING.md) and [security](SECURITY.md).

Licensed under [Apache 2.0](LICENSE).
