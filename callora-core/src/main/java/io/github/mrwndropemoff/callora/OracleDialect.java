package io.github.mrwndropemoff.callora;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.StringJoiner;

/** Oracle PL/SQL anonymous blocks using named parameter association. */
public enum OracleDialect implements DatabaseDialect {
    /** Stateless Oracle SQL generator. */
    INSTANCE;

    @Override
    public String callSql(String schema, String procedure, List<String> parameters) {
        String prefix = CalloraConfig.normalizeSchema(schema);
        try {
            Identifiers.requireProcedure(procedure);
            StringJoiner arguments = new StringJoiner(", ");
            Set<String> seen = new HashSet<>();
            for (String parameter : parameters) {
                Identifiers.requireName(parameter);
                if (!seen.add(parameter.toUpperCase(Locale.ROOT))) {
                    throw new ParameterMappingException("Duplicate parameter " + parameter + " in " + procedure);
                }
                arguments.add(parameter + " => ?");
            }
            return "BEGIN " + (prefix.isEmpty() ? "" : prefix + ".") + procedure + "(" + arguments + "); END;";
        } catch (IllegalArgumentException e) {
            throw new ParameterMappingException("Invalid procedure or parameter name", e);
        }
    }
}
