package io.github.mrwndropemoff.callora;

/**
 * Immutable settings for a client.
 * @param schema optional schema name, normalized to an empty string when absent
 * @param dialect SQL generator
 * @param loggingEnabled whether to log the procedure name and elapsed time
 */
public record CalloraConfig(String schema, DatabaseDialect dialect, boolean loggingEnabled) {
    /**
     * Validates settings before a connection can be opened.
     * @param schema optional schema name
     * @param dialect SQL generator
     * @param loggingEnabled whether to report execution time
     * @throws ConfigurationException for invalid schema or missing dialect
     */
    public CalloraConfig {
        schema = normalizeSchema(schema);
        if (dialect == null) {
            throw new ConfigurationException("A database dialect is required");
        }
    }

    static String normalizeSchema(String schema) {
        if (schema == null || schema.isBlank()) {
            return "";
        }
        try {
            return Identifiers.requireName(schema.strip());
        } catch (IllegalArgumentException e) {
            throw new ConfigurationException("Invalid schema. Use one unquoted identifier", e);
        }
    }

    /** @return Oracle settings with no schema prefix and logging disabled */
    public static CalloraConfig defaults() {
        return new CalloraConfig("", OracleDialect.INSTANCE, false);
    }

    /**
     * Creates settings from application configuration.
     * @param schema optional schema name
     * @param dialect dialect name, defaulting to {@code oracle} when absent
     * @param loggingEnabled whether to report execution time
     * @return validated settings
     * @throws ConfigurationException for invalid schema or unsupported dialect
     */
    public static CalloraConfig from(String schema, String dialect, boolean loggingEnabled) {
        if (dialect != null && !dialect.isBlank() && !"oracle".equalsIgnoreCase(dialect.strip())) {
            throw new ConfigurationException("Unsupported dialect. Use oracle");
        }
        return new CalloraConfig(schema, OracleDialect.INSTANCE, loggingEnabled);
    }
}
