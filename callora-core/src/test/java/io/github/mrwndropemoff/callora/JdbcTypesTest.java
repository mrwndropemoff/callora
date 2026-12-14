package io.github.mrwndropemoff.callora;

import static io.github.mrwndropemoff.callora.JdbcTypes.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.sql.CallableStatement;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class JdbcTypesTest {
    private final CallableStatement statement = mock(CallableStatement.class);

    static Stream<Arguments> mappings() {
        return Stream.of(
                Arguments.of(STRING, Types.VARCHAR),
                Arguments.of(BIG_DECIMAL, Types.NUMERIC),
                Arguments.of(INTEGER, Types.NUMERIC),
                Arguments.of(LONG, Types.NUMERIC),
                Arguments.of(DOUBLE, Types.DOUBLE),
                Arguments.of(LOCAL_DATE, Types.DATE),
                Arguments.of(LOCAL_DATE_TIME, Types.TIMESTAMP),
                Arguments.of(TIMESTAMP, Types.TIMESTAMP),
                Arguments.of(BYTES, Types.VARBINARY));
    }

    @ParameterizedTest
    @MethodSource("mappings")
    void acceptsNullInOutValues(Mapping<?> mapping, int code) throws SQLException {
        when(statement.wasNull()).thenReturn(true);
        mapping.bind(statement, 3, null);
        mapping.register(statement, 3);
        verify(statement).setNull(3, code);
        verify(statement).registerOutParameter(3, code);
        assertNull(mapping.read(statement, 3));
    }

    @Test
    void bindsAndReadsTextAndBinaryWithoutConversion() throws SQLException {
        String text = "D'Arcy";
        byte[] bytes = {0, -1, 42};
        STRING.bind(statement, 1, text);
        BYTES.bind(statement, 2, bytes);
        verify(statement).setString(1, text);
        verify(statement).setBytes(2, bytes);
        when(statement.getString(1)).thenReturn(text);
        when(statement.getBytes(2)).thenReturn(bytes);
        assertEquals(text, STRING.read(statement, 1));
        assertArrayEquals(bytes, BYTES.read(statement, 2));
    }

    @Test
    void preservesNumericPrecisionAndZero() throws SQLException {
        BigDecimal decimal = new BigDecimal("913702957892025.4220");
        BIG_DECIMAL.bind(statement, 1, decimal);
        DOUBLE.bind(statement, 2, 2.25);
        INTEGER.bind(statement, 3, Integer.MIN_VALUE);
        LONG.bind(statement, 4, Long.MAX_VALUE);
        verify(statement).setBigDecimal(1, decimal);
        verify(statement).setDouble(2, 2.25);
        verify(statement).setInt(3, Integer.MIN_VALUE);
        verify(statement).setLong(4, Long.MAX_VALUE);

        when(statement.getBigDecimal(1)).thenReturn(decimal);
        when(statement.getDouble(2)).thenReturn(0d, 2.25);
        when(statement.getBigDecimal(3)).thenReturn(BigDecimal.valueOf(Integer.MIN_VALUE));
        when(statement.getBigDecimal(4)).thenReturn(BigDecimal.valueOf(Long.MAX_VALUE));
        assertEquals(decimal, BIG_DECIMAL.read(statement, 1));
        assertEquals(0d, DOUBLE.read(statement, 2));
        assertEquals(2.25, DOUBLE.read(statement, 2));
        assertEquals(Integer.MIN_VALUE, INTEGER.read(statement, 3));
        assertEquals(Long.MAX_VALUE, LONG.read(statement, 4));
    }

    @Test
    void refusesOverflowAndFractionalIntegers() throws SQLException {
        when(statement.getBigDecimal(1)).thenReturn(new BigDecimal("2147483648"));
        when(statement.getBigDecimal(2)).thenReturn(new BigDecimal("3.7"));
        var error = assertThrows(ParameterMappingException.class, () -> INTEGER.read(statement, 1));
        assertInstanceOf(ArithmeticException.class, error.getCause());
        assertThrows(ParameterMappingException.class, () -> LONG.read(statement, 2));
    }

    @Test
    void convertsDatesAndPreservesNanoseconds() throws SQLException {
        LocalDate day = LocalDate.of(2024, 2, 29);
        LocalDateTime time = day.atTime(12, 45, 12, 123456789);
        Timestamp timestamp = Timestamp.valueOf(time);

        LOCAL_DATE.bind(statement, 1, day);
        LOCAL_DATE_TIME.bind(statement, 2, time);
        TIMESTAMP.bind(statement, 3, timestamp);
        verify(statement).setDate(1, Date.valueOf(day));
        verify(statement).setTimestamp(2, timestamp);
        verify(statement).setTimestamp(3, timestamp);
        when(statement.getDate(1)).thenReturn(Date.valueOf(day));
        when(statement.getTimestamp(2)).thenReturn(timestamp);
        when(statement.getTimestamp(3)).thenReturn(timestamp);
        assertEquals(day, LOCAL_DATE.read(statement, 1));
        assertEquals(time, LOCAL_DATE_TIME.read(statement, 2));
        assertEquals(timestamp, TIMESTAMP.read(statement, 3));
    }

    @Test
    void returnsOnlyKnownMappingNames() {
        assertEquals("LONG", constantFor("java.lang.Long"));
        assertEquals("BYTES", constantFor("byte[]"));
        assertNull(constantFor("long"));
        assertNull(constantFor("java.net.URI"));
    }
}
