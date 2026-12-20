package io.holbein.ephor.api.service;

import io.holbein.ephor.api.auth.UserContextHolder;
import io.holbein.ephor.api.dto.policy.PolicyMatch;
import io.holbein.ephor.api.dto.policy.PolicyRequest;
import io.holbein.ephor.api.dto.policy.PolicyResponse;
import io.holbein.ephor.api.dto.policy.PolicyWake;
import io.holbein.ephor.api.entity.Policy;
import io.holbein.ephor.api.exception.ApiException;
import io.holbein.ephor.api.exception.ProblemType;
import io.holbein.ephor.api.exception.ResourceNotFoundException;
import io.holbein.ephor.api.export.ExportService;
import io.holbein.ephor.api.export.RecordType;
import io.holbein.ephor.api.model.enums.AuditAction;
import io.holbein.ephor.api.model.enums.EntityType;
import io.holbein.ephor.api.repositories.PolicyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import java.util.Collection;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class PolicyService {

    private static final int MAX_DECISIONS = 500;
    private static final int MASS_CHANGE = 1000;

    private final PolicyRepository policyRepository;
    private final AuditService auditService;
    private final ExportService exportService;

    @Transactional(readOnly = true)
    public List<PolicyResponse> list() {
        Map<Long, Long> counts = policyRepository.decidedInstanceCounts();
        return policyRepository.findAllByOrderByIdAsc().stream()
                .map(policy -> PolicyResponse.from(policy, counts.getOrDefault(policy.getId(), 0L)))
                .toList();
    }

    @Transactional(readOnly = true)
    public PolicyResponse.Detail get(long id) {
        return new PolicyResponse.Detail(response(find(id)), policyRepository.decisions(id, MAX_DECISIONS));
    }

    /** Saves the policy, counts what it covers and rolls back, so the count is the one a real save gives. */
    @Transactional
    public PolicyResponse.Preview preview(PolicyRequest request) {
        Policy policy = new Policy();
        apply(request, policy);
        policy.setEnabled(true);
        PolicyResponse.Preview preview = policyRepository.coverageOfOpen(policyRepository.saveAndFlush(policy).getId());
        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        return preview;
    }

    @Transactional
    public PolicyResponse create(PolicyRequest request) {
        Policy policy = new Policy();
        apply(request, policy);
        policy.setCreatedBy(UserContextHolder.getUsername("system"));
        return saveAndEvaluate(policy, AuditAction.POLICY_CREATED);
    }

    @Transactional
    public PolicyResponse update(long id, PolicyRequest request) {
        Policy policy = find(id);
        apply(request, policy);
        return saveAndEvaluate(policy, AuditAction.POLICY_UPDATED);
    }

    @Transactional
    public void delete(long id) {
        Policy policy = find(id);
        PolicyResponse deleted = response(policy);
        int released = policyRepository.reopenDecidedBy(id);
        policyRepository.delete(policy);
        policyRepository.flush();
        auditService.log(AuditAction.POLICY_DELETED, EntityType.POLICY, id, deleted);
        exportService.changed(RecordType.POLICIES, id,
                "Policy deleted by %s.".formatted(UserContextHolder.getUsername("system")));
        evaluate(null, released);
    }

    @Scheduled(cron = "${ephor.policies.evaluation-cron:0 15 0 * * *}")
    @Transactional
    public void evaluateAll() {
        evaluate(null);
    }

    @Transactional
    public void evaluateNamespace(String namespace) {
        evaluate(namespace);
    }

    private void evaluate(String namespace) {
        evaluate(namespace, 0);
    }

    private void evaluate(String namespace, int alreadyChanged) {
        int reopened = policyRepository.reopenUncovered(namespace);
        int decided = policyRepository.applyToOpen(namespace);
        if (alreadyChanged + reopened + decided >= MASS_CHANGE) {
            policyRepository.refreshStatistics();
        }
        if (reopened > 0 || decided > 0) {
            log.info("Policies evaluated for {}: {} instances reopened, {} decided",
                    namespace == null ? "all namespaces" : "namespace " + namespace, reopened, decided);
        }
    }

    private PolicyResponse saveAndEvaluate(Policy policy, AuditAction action) {
        Policy saved = policyRepository.saveAndFlush(policy);
        evaluate(null);
        PolicyResponse response = response(saved);
        auditService.log(action, EntityType.POLICY, saved.getId(), response);
        exportService.changed(RecordType.POLICIES, saved.getId(),
                "Policy changed by %s.".formatted(UserContextHolder.getUsername("system")));
        return response;
    }

    private PolicyResponse response(Policy policy) {
        return PolicyResponse.from(policy, policyRepository.decidedInstanceCounts().getOrDefault(policy.getId(), 0L));
    }

    private Policy find(long id) {
        return policyRepository.findById(id).orElseThrow(() -> ResourceNotFoundException.policy(id));
    }

    private static void apply(PolicyRequest request, Policy policy) {
        PolicyMatch match = request.match();
        policy.setCveIds(orNull(match.cveId()));
        policy.setPackageNames(orNull(match.packageName()));
        policy.setSeverities(orNull(match.severity()));
        policy.setTiers(orNull(match.tier()));
        policy.setFixAvailable(match.fixAvailable());
        policy.setNamespaces(orNull(match.namespace()));
        policy.setWorkloadLabels(match.workloadLabels() == null || match.workloadLabels().isEmpty()
                ? null : match.workloadLabels());
        policy.setImages(orNull(match.image()));
        if (policy.getCveIds() == null && policy.getPackageNames() == null && policy.getSeverities() == null
                && policy.getTiers() == null && policy.getFixAvailable() == null && policy.getNamespaces() == null
                && policy.getWorkloadLabels() == null && policy.getImages() == null) {
            throw new ApiException(ProblemType.VALIDATION_ERROR, "A policy needs at least one match criterion");
        }

        PolicyWake wake = request.wake();
        policy.setWakeKevListed(wake != null && Boolean.TRUE.equals(wake.kevListed()));
        policy.setWakeEpssAtLeast(wake == null ? null : wake.epssAtLeast());
        policy.setWakeFixAvailable(wake != null && Boolean.TRUE.equals(wake.fixAvailable()));

        policy.setName(request.name());
        policy.setReason(request.reason());
        policy.setEffect(request.effect());
        policy.setEnabled(request.enabled() == null || request.enabled());
        policy.setExpiresOn(request.expiresOn());
    }

    private static String[] orNull(Collection<?> values) {
        return values == null || values.isEmpty() ? null : values.stream().map(Object::toString).toArray(String[]::new);
    }
}
