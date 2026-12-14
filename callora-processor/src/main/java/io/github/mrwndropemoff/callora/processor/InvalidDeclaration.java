package io.github.mrwndropemoff.callora.processor;

import javax.lang.model.element.Element;

/** Aborts validation of one method while retaining the location of the offending declaration. */
final class InvalidDeclaration extends Exception {
    private static final long serialVersionUID = 1L;
    final transient Element element;

    InvalidDeclaration(Element element, String message) {
        super(message);
        this.element = element;
    }
}
