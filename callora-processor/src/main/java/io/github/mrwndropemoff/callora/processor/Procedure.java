package io.github.mrwndropemoff.callora.processor;

import io.github.mrwndropemoff.callora.Call;
import io.github.mrwndropemoff.callora.Identifiers;
import io.github.mrwndropemoff.callora.JdbcTypes;
import io.github.mrwndropemoff.callora.Param;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;

/** Keeps JDBC placeholder order independent of the result constructor order. */
record Procedure(String method, String name, String returnType, List<Argument> arguments,
                 List<String> names, List<Input> inputs, List<Parameter> outputs) {

    record Argument(String type, String variable, boolean recordInput) {}

    record Parameter(String name, String javaType, String mapping, int index) {}

    record Input(Parameter parameter, String expression) {}

    static Procedure parse(ExecutableElement method) throws InvalidDeclaration {
        Call call = method.getAnnotation(Call.class);
        if (call == null) {
            throw new InvalidDeclaration(method, "Add @Call to this abstract method");
        }
        if (method.isVarArgs() || !method.getTypeParameters().isEmpty()) {
            throw new InvalidDeclaration(method, "Use a non-generic method with fixed arguments");
        }
        try {
            Identifiers.requireProcedure(call.value());
        } catch (IllegalArgumentException invalid) {
            throw new InvalidDeclaration(method, "Invalid @Call procedure name. Use PROCEDURE or PACKAGE.PROCEDURE");
        }

        var arguments = new ArrayList<Argument>();
        var bindings = new Bindings();
        for (var argument : method.getParameters()) {
            TypeElement record = recordType(argument.asType(), argument);
            String variable = "input" + arguments.size();
            if (record == null) {
                bindings.input(argument, variable);
            } else {
                if (argument.getAnnotation(Param.class) != null) {
                    throw new InvalidDeclaration(argument, "Move @Param from the record argument to its components");
                }
                for (var component : record.getRecordComponents()) {
                    bindings.input(component, variable + "." + component.getSimpleName() + "()");
                }
            }
            arguments.add(new Argument(typeName(argument.asType()), variable, record != null));
        }

        TypeMirror result = method.getReturnType();
        if (result.getKind() != TypeKind.VOID) {
            TypeElement record = recordType(result, method);
            if (record == null) {
                throw new InvalidDeclaration(method, "Return void or a record with @Param components");
            }
            for (var component : record.getRecordComponents()) {
                bindings.output(component);
            }
        }
        List<String> names = bindings.parameters.values().stream().map(Parameter::name).toList();
        return new Procedure(method.getSimpleName().toString(), call.value(), typeName(result),
                arguments, names, bindings.inputs, bindings.outputs);
    }

    private static TypeElement recordType(TypeMirror type, Element location) throws InvalidDeclaration {
        if (!(type instanceof DeclaredType declared) || declared.asElement().getKind() != ElementKind.RECORD) {
            return null;
        }
        TypeElement record = (TypeElement) declared.asElement();
        if (!record.getTypeParameters().isEmpty() || record.getRecordComponents().isEmpty()) {
            throw new InvalidDeclaration(location, "Use a non-generic record with at least one @Param component");
        }
        for (Element owner = record; owner instanceof TypeElement; owner = owner.getEnclosingElement()) {
            if (owner.getModifiers().contains(Modifier.PRIVATE)) {
                throw new InvalidDeclaration(location, "Make record type " + record + " accessible to the client");
            }
        }
        return record;
    }

    private static String typeName(TypeMirror type) {
        if (type instanceof DeclaredType declared && declared.getTypeArguments().isEmpty()) {
            return ((TypeElement) declared.asElement()).getQualifiedName().toString();
        }
        if (type instanceof ArrayType array && array.getComponentType().getKind() == TypeKind.BYTE) {
            return "byte[]";
        }
        return type.toString();
    }

    private static final class Bindings {
        private final Map<String, Parameter> parameters = new LinkedHashMap<>();
        private final List<Input> inputs = new ArrayList<>();
        private final List<Parameter> outputs = new ArrayList<>();
        private final Set<String> outputNames = new HashSet<>();

        void input(Element source, String expression) throws InvalidDeclaration {
            inputs.add(new Input(resolve(source, false), expression));
        }

        void output(Element source) throws InvalidDeclaration {
            outputs.add(resolve(source, true));
        }

        private Parameter resolve(Element source, boolean output) throws InvalidDeclaration {
            Param annotation = source.getAnnotation(Param.class);
            if (annotation == null) {
                throw new InvalidDeclaration(source, "Add @Param to " + source.getSimpleName());
            }
            String name = annotation.value();
            try {
                Identifiers.requireName(name);
            } catch (IllegalArgumentException invalid) {
                throw new InvalidDeclaration(source, "Invalid @Param name on " + source.getSimpleName()
                        + ". Use a single unquoted identifier");
            }

            String type = typeName(source.asType());
            String mapping = JdbcTypes.constantFor(type);
            if (mapping == null) {
                throw new InvalidDeclaration(source, "Unsupported Java type " + type + " on "
                        + source.getSimpleName() + ". Use a supported nullable JDBC type");
            }

            String key = name.toUpperCase(Locale.ROOT);
            Parameter existing = parameters.get(key);
            if (output ? !outputNames.add(key) : existing != null) {
                throw new InvalidDeclaration(source, "Duplicate " + (output ? "output" : "input")
                        + " mapping for " + name + ". Assign distinct @Param names");
            }
            if (existing != null) {
                if (!existing.javaType().equals(type)) {
                    throw new InvalidDeclaration(source, "Incompatible IN OUT types for " + name
                            + ". Use " + existing.javaType() + " for both directions");
                }
                return existing;
            }
            Parameter parameter = new Parameter(name, type, mapping, parameters.size() + 1);
            parameters.put(key, parameter);
            return parameter;
        }
    }
}
