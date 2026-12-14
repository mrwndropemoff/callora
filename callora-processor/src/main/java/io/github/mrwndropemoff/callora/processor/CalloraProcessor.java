package io.github.mrwndropemoff.callora.processor;

import io.github.mrwndropemoff.callora.Call;
import io.github.mrwndropemoff.callora.DbClient;
import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.NestingKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;

/** Generates a concrete JDBC implementation of each valid {@link DbClient} interface. */
@SupportedAnnotationTypes({
    "io.github.mrwndropemoff.callora.DbClient",
    "io.github.mrwndropemoff.callora.Call",
    "io.github.mrwndropemoff.callora.Param"
})
public final class CalloraProcessor extends AbstractProcessor {
    private static final String QUARKUS_PRODUCER = "io.github.mrwndropemoff.callora.quarkus.CalloraProducer";

    /** Creates the annotation processor used by javac. */
    public CalloraProcessor() {}

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
        for (Element method : round.getElementsAnnotatedWith(Call.class)) {
            if (method.getEnclosingElement().getAnnotation(DbClient.class) == null) {
                error(method, "@Call requires an enclosing @DbClient interface");
            }
        }
        for (TypeElement client : ElementFilter.typesIn(round.getElementsAnnotatedWith(DbClient.class))) {
            generate(client);
        }
        return true;
    }

    private void generate(TypeElement client) {
        if (client.getKind() != ElementKind.INTERFACE || client.getNestingKind() != NestingKind.TOP_LEVEL) {
            error(client, "Apply @DbClient to a top-level interface");
            return;
        }
        if (client.getModifiers().contains(Modifier.SEALED) || !client.getInterfaces().isEmpty()
                || !client.getTypeParameters().isEmpty()) {
            error(client, "Use a non-generic, non-sealed @DbClient interface without superinterfaces");
            return;
        }

        List<Procedure> procedures = new ArrayList<>();
        boolean valid = true;
        for (var method : ElementFilter.methodsIn(client.getEnclosedElements())) {
            if (method.getModifiers().contains(Modifier.ABSTRACT)) {
                try {
                    procedures.add(Procedure.parse(method));
                } catch (InvalidDeclaration problem) {
                    error(problem.element, client.getQualifiedName() + "." + method.getSimpleName()
                            + ": " + problem.getMessage());
                    valid = false;
                }
            } else if (method.getAnnotation(Call.class) != null) {
                error(method, "Use @Call only on abstract procedure methods");
                valid = false;
            }
        }
        if (!valid) {
            return;
        }
        if (procedures.isEmpty()) {
            error(client, "Declare at least one abstract method annotated with @Call");
            return;
        }

        var elements = processingEnv.getElementUtils();
        String packageName = elements.getPackageOf(client).getQualifiedName().toString();
        boolean inject = elements.getTypeElement(QUARKUS_PRODUCER) != null;
        String implementation = client.getQualifiedName() + "Impl";
        try (Writer file = processingEnv.getFiler().createSourceFile(implementation, client).openWriter()) {
            file.write(ClientWriter.render(packageName, client.getSimpleName().toString(), procedures, inject));
        } catch (IOException failure) {
            error(client, "Cannot generate " + implementation + ": " + failure.getMessage());
        }
    }

    private void error(Element source, String message) {
        processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, message, source);
    }
}
