package io.holbein.ephor.api.prioritization;

import io.holbein.ephor.api.model.enums.SeverityLevel;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@TestPropertySource(properties = {
        "ephor.prioritization.epss-missing=ignore-condition",
        "ephor.prioritization.tiers[0].tier=P0",
        "ephor.prioritization.tiers[0].when.all[0].fixable=true",
        "ephor.prioritization.tiers[0].when.all[1].any[0].kev=true",
        "ephor.prioritization.tiers[0].when.all[1].any[1].epss-min=0.7",
        "ephor.prioritization.tiers[1].tier=P1",
        "ephor.prioritization.tiers[1].when.all[0].fixable=true",
        "ephor.prioritization.tiers[1].when.all[1].severity-min=CRITICAL",
        "ephor.prioritization.tiers[2].tier=P2",
        "ephor.prioritization.tiers[2].when.all[0].kev=false",
        "ephor.prioritization.tiers[2].when.all[1].cvss-min=7",
        "ephor.prioritization.tiers[2].when.all[2].epss-percentile-min=0.9"
})
class CustomPriorityTiersTest extends PriorityTierFixture {

    @Test
    void list_appliesConfiguredRules() {
        ingest(List.of(
                new Finding("CVE-2025-0001", true, true, false, 0.9, 0.99, SeverityLevel.LOW, 3.0),
                new Finding("CVE-2025-0002", true, true, false, 0.02, 0.4, SeverityLevel.CRITICAL, 9.8),
                new Finding("CVE-2025-0003", true, false, false, null, null, SeverityLevel.HIGH, 7.5),
                new Finding("CVE-2025-0004", true, false, true, null, null, SeverityLevel.HIGH, 7.5),
                new Finding("CVE-2025-0005", true, true, false, 0.02, 0.4, SeverityLevel.HIGH, 8.0),
                new Finding("CVE-2025-0006", false, true, true, 0.9, 0.99, SeverityLevel.CRITICAL, 9.8)));

        assertThat(listedTiers()).isEqualTo(Map.of(
                "CVE-2025-0001", "P0",
                "CVE-2025-0002", "P1",
                "CVE-2025-0003", "P2",
                "CVE-2025-0004", "P3",
                "CVE-2025-0005", "P3",
                "CVE-2025-0006", "P3"));
    }
}
