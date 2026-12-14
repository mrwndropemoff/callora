package io.github.mrwndropemoff.callora;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Generates a stored procedure client implementation for an interface.
 * Each abstract method describes a single {@link Call}.
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface DbClient {}
