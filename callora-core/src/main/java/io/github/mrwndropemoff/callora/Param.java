package io.github.mrwndropemoff.callora;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Names a database parameter independently of its Java name. An input and a result
 * component with the same case-insensitive name share one IN OUT binding.
 */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
public @interface Param {
    /** @return unquoted database parameter name */
    String value();
}
