package io.github.mrwndropemoff.callora;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class OracleDialectTest {
    private final DatabaseDialect dialect = OracleDialect.INSTANCE;

    @Test
    void rendersPackagedCallInBindingOrder() {
        assertEquals("BEGIN HR.EMPLOYEE_API.FIND(P_ID => ?, P_NAME => ?, P_DATE => ?); END;",
                dialect.callSql("HR", "EMPLOYEE_API.FIND", List.of("P_ID", "P_NAME", "P_DATE")));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t\n"})
    void omitsBlankSchemaAndAllowsNoParameters(String schema) {
        assertEquals("BEGIN PING(); END;", dialect.callSql(schema, "PING", List.of()));
        assertEquals(CalloraConfig.defaults(), CalloraConfig.from(schema, null, false));
    }

    @Test
    void validatesConfigurationAndNormalizesSpaces() {
        assertEquals(new CalloraConfig("HR", dialect, true), CalloraConfig.from(" HR ", "oRaClE", true));
        assertThrows(ConfigurationException.class, () -> new CalloraConfig("", null, false));
        assertThrows(ConfigurationException.class, () -> CalloraConfig.from(null, "unknown", false));
        assertThrows(ConfigurationException.class, () -> CalloraConfig.from("a.b", "oracle", false));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"1EMP", "_APP", "A.B.C", "A.", ".B", "A.B()", "X; END; --", "F@LINK",
            "P => ?", "Ｘ", "A--", "P\n", "A/*x*/", "\"quoted\""})
    void rejectsInvalidNamesBeforeRendering(String name) {
        assertThrows(IllegalArgumentException.class, () -> Identifiers.requireName(name));
        assertThrows(IllegalArgumentException.class, () -> Identifiers.requireProcedure(name));
        assertThrows(ParameterMappingException.class, () -> dialect.callSql("", name, List.of()));
        if (name != null) {
            assertThrows(ParameterMappingException.class, () -> dialect.callSql("", "FIND", List.of(name)));
            if (!name.isBlank() && name.equals(name.strip())) {
                assertThrows(ConfigurationException.class, () -> dialect.callSql(name, "FIND", List.of()));
            }
        }
    }

    @Test
    void checksLengthAndRejectsCaseInsensitiveDuplicates() {
        String name = "A$#_" + "Z".repeat(124);
        assertEquals(name, Identifiers.requireName(name));
        assertThrows(IllegalArgumentException.class, () -> Identifiers.requireName(name + "0"));
        assertThrows(ParameterMappingException.class,
                () -> dialect.callSql("", "FIND", List.of("P_ID", "p_id")));
    }
}
