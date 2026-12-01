package io.holbein.ephor.api.prioritization;

import io.holbein.ephor.api.dto.dashboard.NamespacePriorityResponse;
import io.holbein.ephor.api.model.enums.SeverityLevel;
import io.holbein.ephor.api.service.DashboardService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class DefaultPriorityTiersTest extends PriorityTierFixture {

    @Autowired private DashboardService dashboardService;

    private final List<Finding> findings = new ArrayList<>();

    @BeforeEach
    void setUp() {
        int n = 0;
        for (boolean deployed : List.of(true, false)) {
            for (boolean fixable : List.of(true, false)) {
                for (boolean kev : List.of(true, false)) {
                    for (Double epss : Arrays.asList(null, 0.05, 0.10, 0.5)) {
                        findings.add(new Finding("CVE-2025-%04d".formatted(n++), deployed, fixable, kev, epss,
                                null, SeverityLevel.CRITICAL, 9.8));
                    }
                }
            }
        }
        ingest(findings);
    }

    @Test
    void list_matchesAdr004Tiers() {
        assertThat(listedTiers()).isEqualTo(findings.stream()
                .collect(Collectors.toMap(Finding::cveId, DefaultPriorityTiersTest::adr004Tier)));
    }

    @Test
    void dashboard_matchesAdr004Tiers() {
        Map<String, Long> expected = findings.stream()
                .collect(Collectors.groupingBy(DefaultPriorityTiersTest::adr004Tier, TreeMap::new, Collectors.counting()));

        assertThat(dashboardService.getMetrics().byPriority()).containsExactlyInAnyOrderEntriesOf(expected);
        assertThat(dashboardService.getNamespacePriority()).containsExactly(new NamespacePriorityResponse("prod",
                expected.get("P0"), expected.get("P1"), expected.get("P2"), expected.get("P3")));
    }

    // The fixed CASE that ADR-004 shipped, kept as the oracle for the default rules.
    private static String adr004Tier(Finding f) {
        boolean exploitable = f.kev() || Optional.ofNullable(f.epss()).orElse(0.0) >= 0.10;
        if (!f.deployed() || !exploitable) {
            return "P3";
        }
        if (f.fixable()) {
            return f.kev() ? "P0" : "P1";
        }
        return "P2";
    }
}
