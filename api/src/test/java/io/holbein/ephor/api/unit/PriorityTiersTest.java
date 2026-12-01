package io.holbein.ephor.api.unit;

import io.holbein.ephor.api.dto.dashboard.PriorityRuleResponse;
import io.holbein.ephor.api.enrichment.EnrichmentProperties;
import io.holbein.ephor.api.prioritization.PrioritizationProperties;
import io.holbein.ephor.api.prioritization.PriorityTiers;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PriorityTiersTest {

    private static final String PREFIX = "ephor.prioritization.";

    @Test
    void defaults_describeAdr004Tiers() {
        PriorityTiers tiers = new PriorityTiers(new PrioritizationProperties(), new EnrichmentProperties());

        assertThat(tiers.rules()).containsExactly(
                new PriorityRuleResponse("P0", "fixable AND KEV"),
                new PriorityRuleResponse("P1", "fixable AND (KEV OR EPSS >= 0.1)"),
                new PriorityRuleResponse("P2", "KEV OR EPSS >= 0.1"));
    }

    @Test
    void defaults_useLegacyEpssThreshold() {
        EnrichmentProperties enrichment = new EnrichmentProperties();
        enrichment.setEpssThreshold(0.25);

        PriorityTiers tiers = new PriorityTiers(new PrioritizationProperties(), enrichment);

        assertThat(tiers.rules().get(2).condition()).isEqualTo("KEV OR EPSS >= 0.25");
    }

    @Test
    void binding_nestedRulesFromKebabCaseKeys() {
        PriorityTiers tiers = compile(Map.of(
                "epss-missing", "ignore-condition",
                "tiers[0].tier", "P0",
                "tiers[0].when.all[0].fixable", "true",
                "tiers[0].when.all[1].any[0].kev", "true",
                "tiers[0].when.all[1].any[1].epss-percentile-min", "0.9",
                "tiers[1].tier", "P2",
                "tiers[1].when.severity-min", "HIGH"));

        assertThat(tiers.rules()).containsExactly(
                new PriorityRuleResponse("P0", "fixable AND (KEV OR EPSS percentile >= 0.9)"),
                new PriorityRuleResponse("P2", "severity >= HIGH"));
        assertThat(tiers.caseSql())
                .contains("(v.epss_percentile IS NULL OR v.epss_percentile >= :tier_0)")
                .contains("v.severity IN :tier_1")
                .doesNotContain("THEN 1");
    }

    @Test
    void epssTreatedAsZero_coalescesMissingScore() {
        PriorityTiers tiers = compile(Map.of(
                "tiers[0].tier", "P1",
                "tiers[0].when.epss-min", "0.5"));

        assertThat(tiers.caseSql()).contains("COALESCE(v.epss_score, 0) >= :tier_0");
    }

    @Test
    void negatedConditions() {
        PriorityTiers tiers = compile(Map.of(
                "tiers[0].tier", "P2",
                "tiers[0].when.all[0].fixable", "false",
                "tiers[0].when.all[1].kev", "false",
                "tiers[0].when.all[2].cvss-min", "9"));

        assertThat(tiers.rules().getFirst().condition()).isEqualTo("no fix AND not KEV AND CVSS >= 9");
        assertThat(tiers.caseSql()).contains("(v.fixed_version IS NULL AND NOT v.kev_listed AND v.cvss_v3_score >= :tier_0)");
    }

    @Test
    void rejects_tiersOutOfOrder() {
        assertInvalid(Map.of(
                "tiers[0].tier", "P1",
                "tiers[0].when.kev", "true",
                "tiers[1].tier", "P0",
                "tiers[1].when.kev", "true"),
                "ephor.prioritization.tiers[1].tier");
    }

    @Test
    void rejects_duplicateTier() {
        assertInvalid(Map.of(
                "tiers[0].tier", "P1",
                "tiers[0].when.kev", "true",
                "tiers[1].tier", "P1",
                "tiers[1].when.fixable", "true"),
                "ephor.prioritization.tiers[1].tier");
    }

    @Test
    void rejects_missingWhen() {
        assertInvalid(Map.of("tiers[0].tier", "P0"), "ephor.prioritization.tiers[0].when");
    }

    @Test
    void rejects_twoConditionsInOneNode() {
        assertInvalid(Map.of(
                "tiers[0].tier", "P0",
                "tiers[0].when.kev", "true",
                "tiers[0].when.fixable", "true"),
                "ephor.prioritization.tiers[0].when must set exactly one");
    }

    @Test
    void rejects_epssOutOfRange() {
        assertInvalid(Map.of(
                "tiers[0].tier", "P0",
                "tiers[0].when.any[0].kev", "true",
                "tiers[0].when.any[1].epss-min", "10"),
                "ephor.prioritization.tiers[0].when.any[1].epss-min must be between 0 and 1");
    }

    @Test
    void rejects_cvssOutOfRange() {
        assertInvalid(Map.of(
                "tiers[0].tier", "P0",
                "tiers[0].when.cvss-min", "11"),
                "ephor.prioritization.tiers[0].when.cvss-min must be between 0 and 10");
    }

    private static void assertInvalid(Map<String, String> properties, String message) {
        assertThatThrownBy(() -> compile(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(message);
    }

    private static PriorityTiers compile(Map<String, String> properties) {
        Map<String, String> source = new LinkedHashMap<>();
        properties.forEach((key, value) -> source.put(PREFIX + key, value));
        PrioritizationProperties bound = new Binder(new MapConfigurationPropertySource(source))
                .bind("ephor.prioritization", PrioritizationProperties.class)
                .orElseGet(PrioritizationProperties::new);
        return new PriorityTiers(bound, new EnrichmentProperties());
    }
}
