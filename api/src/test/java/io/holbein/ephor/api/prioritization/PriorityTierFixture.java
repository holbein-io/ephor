package io.holbein.ephor.api.prioritization;

import io.holbein.ephor.api.dto.ContainerData;
import io.holbein.ephor.api.dto.ScanIngestRequest;
import io.holbein.ephor.api.dto.WorkloadData;
import io.holbein.ephor.api.dto.vulnerability.VulnerabilityData;
import io.holbein.ephor.api.dto.vulnerability.VulnerabilityListQuery;
import io.holbein.ephor.api.dto.vulnerability.VulnerabilityWithAffectedWorkloads;
import io.holbein.ephor.api.entity.Workload;
import io.holbein.ephor.api.model.enums.ScanStatus;
import io.holbein.ephor.api.model.enums.SeverityLevel;
import io.holbein.ephor.api.repositories.*;
import io.holbein.ephor.api.service.BaseIntegrationTest;
import io.holbein.ephor.api.service.ScanIngestionService;
import io.holbein.ephor.api.service.VulnerabilitiesService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

abstract class PriorityTierFixture extends BaseIntegrationTest {

    @Autowired private ScanIngestionService scanIngestionService;
    @Autowired private VulnerabilitiesService vulnerabilitiesService;
    @Autowired private VulnerabilityInstanceRepository vulnerabilityInstanceRepository;
    @Autowired private ContainerRepository containerRepository;
    @Autowired private WorkloadRepository workloadRepository;
    @Autowired private ScanRepository scanRepository;
    @Autowired private VulnerabilityRepository vulnerabilityRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    record Finding(String cveId, boolean deployed, boolean fixable, boolean kev, Double epss,
                   Double epssPercentile, SeverityLevel severity, Double cvss) {}

    void ingest(List<Finding> findings) {
        vulnerabilityInstanceRepository.deleteAll();
        containerRepository.deleteAll();
        workloadRepository.deleteAll();
        scanRepository.deleteAll();
        vulnerabilityRepository.deleteAll();

        ContainerData container = new ContainerData();
        container.setName("app");
        container.setImageName("registry/app");
        container.setImageTag("1.0");
        container.setVulnerabilities(findings.stream().map(PriorityTierFixture::vulnerability).toList());

        WorkloadData workload = new WorkloadData();
        workload.setNamespace("prod");
        workload.setName("app");
        workload.setKind(Workload.WorkloadKind.Deployment);
        workload.setContainers(List.of(container));

        ScanIngestRequest request = new ScanIngestRequest();
        request.setNamespace("prod");
        request.setScanLabel("scan-1");
        request.setStatus(ScanStatus.completed);
        request.setStartedAt(Instant.now());
        request.setWorkloads(List.of(workload));
        scanIngestionService.ingestScan(request);

        for (Finding finding : findings) {
            jdbcTemplate.update("UPDATE vulnerabilities SET kev_listed = ?, epss_score = ?, epss_percentile = ? WHERE cve_id = ?",
                    finding.kev(), finding.epss(), finding.epssPercentile(), finding.cveId());
            if (!finding.deployed()) {
                jdbcTemplate.update("""
                        UPDATE vulnerability_instances vi SET status = 'resolved'
                        FROM vulnerabilities v WHERE v.id = vi.vulnerability_id AND v.cve_id = ?
                        """, finding.cveId());
            }
        }
    }

    Map<String, String> listedTiers() {
        VulnerabilityListQuery query = new VulnerabilityListQuery();
        query.setLimit(500);
        return vulnerabilitiesService.getAllVulnerabilities(query).getData().stream()
                .collect(Collectors.toMap(VulnerabilityWithAffectedWorkloads::getCveId,
                        VulnerabilityWithAffectedWorkloads::getPriorityTier));
    }

    private static VulnerabilityData vulnerability(Finding finding) {
        VulnerabilityData vuln = new VulnerabilityData();
        vuln.setCveId(finding.cveId());
        vuln.setPackageName("pkg-" + finding.cveId());
        vuln.setPackageVersion("1.0.0");
        vuln.setSeverity(finding.severity());
        vuln.setCvssV3Score(finding.cvss());
        vuln.setFixedVersion(finding.fixable() ? "1.0.1" : null);
        vuln.setScannerType("trivy");
        vuln.setTitle(finding.cveId());
        return vuln;
    }
}
