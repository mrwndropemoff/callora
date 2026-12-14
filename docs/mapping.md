# From method to statement

Declare a top-level `@DbClient` interface. Every abstract method must have a `@Call`. You can add unannotated default or static helpers. Use fixed arguments and concrete types. Generic methods, varargs, sealed clients and interface inheritance are unsupported.

## Inputs and results

A scalar argument carries its own `@Param`. Record arguments carry an annotation on every component. Mix both forms in one method, or omit inputs entirely. Put a nonempty, non-generic record in the return type to receive outputs. A procedure with no outputs returns `void`.

```java
@DbClient
public interface CatalogClient {
    @Call("CATALOG.RENAME")
    Receipt rename(@Param("P_ID") Long id, Rename request);

    record Rename(@Param("P_NAME") String name) {}
    record Receipt(@Param("P_STATUS") String status, @Param("p_name") String normalizedName) {}
}
```

Records may also live in separate source files or dependencies. Use a record accessible to the generated class in the client's package. An input record must be present, even when all its components are null.

1. The compiler visits method parameters left to right, expanding each record in declaration order.
2. Each distinct input name gets one JDBC index, starting at one.
3. A result component reuses its matching input index or receives the next free index. Matching uses the database name, ignoring case. IN OUT requires exactly the same Java type on both sides.
4. The generated class reads outputs in result component order. Changing the database's formal argument order does not affect Oracle named notation.

For the README's `adjust` method, the generated body is equivalent to the following code, with qualified names shortened for readability.

```java
return this.executor.execute("STOCK.ADJUST",
        List.of("P_PRODUCT_ID", "P_QUANTITY", "P_STATUS"), statement -> {
    JdbcTypes.LONG.bind(statement, 1, input0);
    JdbcTypes.BIG_DECIMAL.bind(statement, 2, input1);
    JdbcTypes.STRING.register(statement, 3);
    JdbcTypes.BIG_DECIMAL.register(statement, 2);
    statement.execute();
    return new InventoryClient.StockResult(
            JdbcTypes.STRING.read(statement, 3),
            JdbcTypes.BIG_DECIMAL.read(statement, 2));
});
```

Inspect `target/generated-sources/annotations` after `mvn compile`. For missing implementations, check that the compiler plugin has the processor path and annotation processing is enabled. After changing the integration dependency, regenerate with a clean build.

## Validation boundaries

Oracle names use `[A-Za-z][A-Za-z0-9_$#]{0,127}`. A call accepts one procedure identifier, optionally preceded by one package identifier and a dot. Configure the schema separately. Quoted names, database links and SQL expressions are excluded. Identifiers are checked again during SQL generation. Bindings always use placeholders.

The compiler flags duplicate inputs, duplicate outputs, conflicting types, bad annotations and unsupported declarations. It cannot confirm Oracle grants, reserved words, overload selection, parameter lengths or precision. Test the actual database contract separately.

## Values

Use nullable Java reference types. SQL NULL becomes Java null. For integer outputs the runtime reads NUMERIC as BigDecimal and converts exactly. Fractional and out-of-range values raise `ParameterMappingException`. Prefer BigDecimal for exact decimals. Double is approximate. Oracle treats empty character strings as null.

LocalDate represents only the day, even when an Oracle DATE includes a time. LocalDateTime and Timestamp have no explicit database time zone mapping here. Account for the driver's default time zone and the target column's fractional precision. Use byte arrays for RAW values within driver and database size limits. LOB streaming is unsupported.
