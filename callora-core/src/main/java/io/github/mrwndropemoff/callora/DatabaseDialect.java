package io.github.mrwndropemoff.callora;

import java.util.List;

/** Generates procedure calls. Implementations shared between clients must be thread-safe. */
@FunctionalInterface
public interface DatabaseDialect {
    /**
     * Renders a call with one JDBC placeholder per name, in binding order.
     * Implementations must validate identifiers before inserting them into SQL.
     * @param schema optional schema
     * @param procedure procedure name
     * @param parameters distinct database parameter names in binding order
     * @return statement text for JDBC
     */
    String callSql(String schema, String procedure, List<String> parameters);
}
