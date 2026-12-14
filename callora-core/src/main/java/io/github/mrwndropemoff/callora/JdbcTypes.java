package io.github.mrwndropemoff.callora;

import java.math.BigDecimal;
import java.sql.CallableStatement;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/** Standard mappings shared by generated clients and the annotation processor. */
public final class JdbcTypes {
    private static final Map<String, String> CONSTANTS = new HashMap<>();

    /** VARCHAR text. */
    public static final Mapping<String> STRING = mapping("java.lang.String", "STRING", Types.VARCHAR,
            CallableStatement::setString, CallableStatement::getString);

    /** Arbitrary-precision NUMERIC. */
    public static final Mapping<BigDecimal> BIG_DECIMAL = mapping("java.math.BigDecimal", "BIG_DECIMAL",
            Types.NUMERIC, CallableStatement::setBigDecimal, CallableStatement::getBigDecimal);

    /** NUMERIC with exact 32-bit integer conversion. */
    public static final Mapping<Integer> INTEGER = mapping("java.lang.Integer", "INTEGER", Types.NUMERIC,
            CallableStatement::setInt, (statement, index) -> {
                BigDecimal value = statement.getBigDecimal(index);
                return value == null ? null : value.intValueExact();
            });

    /** NUMERIC with exact 64-bit integer conversion. */
    public static final Mapping<Long> LONG = mapping("java.lang.Long", "LONG", Types.NUMERIC,
            CallableStatement::setLong, (statement, index) -> {
                BigDecimal value = statement.getBigDecimal(index);
                return value == null ? null : value.longValueExact();
            });

    /** Nullable DOUBLE. */
    public static final Mapping<Double> DOUBLE = mapping("java.lang.Double", "DOUBLE", Types.DOUBLE,
            CallableStatement::setDouble, (statement, index) -> {
                double value = statement.getDouble(index);
                return statement.wasNull() ? null : value;
            });

    /** Calendar date with no time component. */
    public static final Mapping<LocalDate> LOCAL_DATE = mapping("java.time.LocalDate", "LOCAL_DATE", Types.DATE,
            (statement, index, value) -> statement.setDate(index, Date.valueOf(value)),
            (statement, index) -> {
                Date value = statement.getDate(index);
                return value == null ? null : value.toLocalDate();
            });

    /** TIMESTAMP without a time zone. */
    public static final Mapping<LocalDateTime> LOCAL_DATE_TIME = mapping("java.time.LocalDateTime", "LOCAL_DATE_TIME",
            Types.TIMESTAMP, (statement, index, value) -> statement.setTimestamp(index, Timestamp.valueOf(value)),
            (statement, index) -> {
                Timestamp value = statement.getTimestamp(index);
                return value == null ? null : value.toLocalDateTime();
            });

    /** JDBC TIMESTAMP. */
    public static final Mapping<Timestamp> TIMESTAMP = mapping("java.sql.Timestamp", "TIMESTAMP", Types.TIMESTAMP,
            CallableStatement::setTimestamp, CallableStatement::getTimestamp);

    /** VARBINARY, corresponding to Oracle RAW. */
    public static final Mapping<byte[]> BYTES = mapping("byte[]", "BYTES", Types.VARBINARY,
            CallableStatement::setBytes, CallableStatement::getBytes);

    private JdbcTypes() {}

    /**
     * Resolves the mapping used by generated source.
     * @param javaType fully qualified Java type or {@code byte[]}
     * @return field name in this class, or null for an unsupported type
     */
    public static String constantFor(String javaType) {
        return CONSTANTS.get(javaType);
    }

    private static <T> Mapping<T> mapping(String type, String field, int code, Writer<T> writer, Reader<T> reader) {
        CONSTANTS.put(type, field);
        return new Mapping<>(code, writer, reader);
    }

    @FunctionalInterface
    private interface Writer<T> {
        void set(CallableStatement statement, int index, T value) throws SQLException;
    }

    @FunctionalInterface
    private interface Reader<T> {
        T get(CallableStatement statement, int index) throws SQLException;
    }

    /**
     * A stateless binding for a supported Java type.
     * @param <T> nullable Java type
     */
    public static final class Mapping<T> {
        private final int code;
        private final Writer<T> writer;
        private final Reader<T> reader;

        private Mapping(int code, Writer<T> writer, Reader<T> reader) {
            this.code = code;
            this.writer = writer;
            this.reader = reader;
        }

        /**
         * Sets an input value, using a typed SQL NULL if absent.
         * @param statement active call
         * @param index one-based JDBC index
         * @param value nullable input
         * @throws SQLException on JDBC failure
         */
        public void bind(CallableStatement statement, int index, T value) throws SQLException {
            if (value == null) {
                statement.setNull(index, code);
            } else {
                writer.set(statement, index, value);
            }
        }

        /**
         * Declares an OUT or IN OUT parameter before execution.
         * @param statement active call
         * @param index one-based JDBC index
         * @throws SQLException on JDBC failure
         */
        public void register(CallableStatement statement, int index) throws SQLException {
            statement.registerOutParameter(index, code);
        }

        /**
         * Reads a result after execution.
         * @param statement active call
         * @param index one-based JDBC index
         * @return output value or null for SQL NULL
         * @throws SQLException on JDBC failure
         * @throws ParameterMappingException if integral conversion loses precision
         */
        public T read(CallableStatement statement, int index) throws SQLException {
            try {
                return reader.get(statement, index);
            } catch (ArithmeticException e) {
                throw new ParameterMappingException("Cannot convert output at index " + index
                        + " to the declared integral type without loss", e);
            }
        }
    }
}
