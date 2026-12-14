package io.github.mrwndropemoff.callora;

import java.util.regex.Pattern;

/** Shared validation rules for the compiler and SQL generator. */
public final class Identifiers {
    private static final String NAME = "[A-Za-z][A-Za-z0-9_$#]{0,127}";
    private static final Pattern SINGLE = Pattern.compile(NAME);
    private static final Pattern PROCEDURE = Pattern.compile("(?:" + NAME + "[.])?" + NAME);

    private Identifiers() {}

    /**
     * Checks one unquoted identifier.
     * @param name identifier to validate
     * @return the original name
     * @throws IllegalArgumentException if the name is absent or invalid
     */
    public static String requireName(String name) {
        if (name == null || !SINGLE.matcher(name).matches()) {
            throw new IllegalArgumentException("Expected an unquoted identifier matching " + NAME);
        }
        return name;
    }

    /**
     * Checks a procedure name with an optional package.
     * @param procedure procedure to validate
     * @return the original name
     * @throws IllegalArgumentException if either part is invalid
     */
    public static String requireProcedure(String procedure) {
        if (procedure == null || !PROCEDURE.matcher(procedure).matches()) {
            throw new IllegalArgumentException(
                    "Expected PROCEDURE or PACKAGE.PROCEDURE with each identifier matching " + NAME);
        }
        return procedure;
    }
}
