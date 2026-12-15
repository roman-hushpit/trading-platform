package ua.rhushpit.trading.shared.configuration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ua.rhushpit.trading.shared.retry.RetryExecutor;
import ua.rhushpit.trading.shared.retry.RetryProperties;
import ua.rhushpit.trading.shared.retry.impl.SpringRetryExecutor;

@Configuration
@EnableConfigurationProperties(RetryProperties.class)
public class SharedConfiguration {

    @Bean
    public RetryExecutor retryExecutor(RetryProperties properties) {
        return new SpringRetryExecutor(properties);
    }
}
