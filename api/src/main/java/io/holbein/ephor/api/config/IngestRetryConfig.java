package io.holbein.ephor.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Duration;

@Configuration
public class IngestRetryConfig {

    @Bean
    public RetryTemplate ingestRetryTemplate() {
        return new RetryTemplate(RetryPolicy.builder()
                // Integrity violation: another scan inserted the same new finding first.
                .includes(CannotAcquireLockException.class, DataIntegrityViolationException.class)
                .maxRetries(2)
                .delay(Duration.ofMillis(200))
                .multiplier(2.0)
                .maxDelay(Duration.ofSeconds(2))
                .jitter(Duration.ofMillis(100))
                .build());
    }
}
