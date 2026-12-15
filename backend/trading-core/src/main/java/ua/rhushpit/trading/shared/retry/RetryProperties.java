package ua.rhushpit.trading.shared.retry;

import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app.retry")
public record RetryProperties(Map<RetryProfile, ProfileConfig> profiles) {

    public record ProfileConfig(
            @DefaultValue("2") int maxRetries,
            @DefaultValue("100ms") Duration delay,
            @DefaultValue("1.0") double multiplier) {

        public ProfileConfig {
            if (maxRetries < 0) throw new IllegalArgumentException("maxRetries must be >= 0");
            if (multiplier < 1.0) throw new IllegalArgumentException("multiplier must be >= 1.0");
        }
    }
}
