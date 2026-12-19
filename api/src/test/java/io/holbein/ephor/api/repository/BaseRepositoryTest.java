package io.holbein.ephor.api.repository;

import io.holbein.ephor.api.BaseTestcontainersTest;
import io.holbein.ephor.api.enrichment.EnrichmentProperties;
import io.holbein.ephor.api.prioritization.PrioritizationProperties;
import io.holbein.ephor.api.prioritization.PriorityTiers;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PriorityTiers.class)
@EnableConfigurationProperties({PrioritizationProperties.class, EnrichmentProperties.class})
public abstract class BaseRepositoryTest extends BaseTestcontainersTest {
}
