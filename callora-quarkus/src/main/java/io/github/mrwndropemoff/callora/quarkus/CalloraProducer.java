package io.github.mrwndropemoff.callora.quarkus;

import io.github.mrwndropemoff.callora.CalloraConfig;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Optional;

/**
 * Supplies immutable client settings for injection alongside the default managed data source.
 * The processor detects this class on the application compile classpath to enable CDI generation.
 */
@ApplicationScoped
public class CalloraProducer {
    /** Reads optional Callora settings through MicroProfile Config. */
    @Produces
    @Singleton
    public CalloraConfig configuration(
            @ConfigProperty(name = "callora.schema") Optional<String> schema,
            @ConfigProperty(name = "callora.dialect", defaultValue = "oracle") String dialect,
            @ConfigProperty(name = "callora.logging.enabled", defaultValue = "false") boolean logging) {
        return CalloraConfig.from(schema.orElse(""), dialect, logging);
    }
}
