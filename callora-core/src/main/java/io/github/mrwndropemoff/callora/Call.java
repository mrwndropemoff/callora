package io.github.mrwndropemoff.callora;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Maps a client method to a procedure with a record result or a void return type. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Call {
    /** @return procedure name, optionally qualified by a package, e.g. {@code HR_PACKAGE.GET_EMPLOYEE} */
    String value();
}
