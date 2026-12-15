package ua.rhushpit.trading.shared.retry.impl;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import ua.rhushpit.trading.shared.retry.RetryExecutor;
import ua.rhushpit.trading.shared.retry.RetryProfile;
import ua.rhushpit.trading.shared.retry.RetryProperties;

public class SpringRetryExecutor implements RetryExecutor {

    private final Map<RetryProfile, RetryTemplate> templates;

    public SpringRetryExecutor(RetryProperties properties) {
        this.templates = buildTemplates(properties);
    }

    @Override
    public <T> T execute(RetryProfile profile, Supplier<T> operation) {
        RetryTemplate template = templates.get(profile);
        if (template == null) {
            throw new IllegalArgumentException("No retry policy configured for profile: " + profile);
        }

        try {
            return template.execute(operation::get);
        } catch (RetryException ex) {
            if (ex.getLastException() instanceof RuntimeException runtimeEx) {
                throw runtimeEx;
            }
            throw new IllegalStateException("Unexpected checked exception during retry", ex.getLastException());
        }
    }

    private Map<RetryProfile, RetryTemplate> buildTemplates(RetryProperties properties) {
        Map<RetryProfile, RetryProperties.ProfileConfig> profiles =
                properties.profiles() != null ? properties.profiles() : Map.of();

        Map<RetryProfile, RetryTemplate> templates = new EnumMap<>(RetryProfile.class);

        for (RetryProfile profile : RetryProfile.values()) {
            var config = profiles.get(profile);
            if (config == null) {
                throw new IllegalArgumentException("No retry profile configured for: " + profile);
            }

            var policy = RetryPolicy.builder()
                    .maxRetries(config.maxRetries())
                    .delay(config.delay())
                    .multiplier(config.multiplier())
                    .includes(profile.getIncludes())
                    .build();

            templates.put(profile, new RetryTemplate(policy));
        }

        return Collections.unmodifiableMap(templates);
    }
}
