package io.holbein.ephor.api.export;

import io.holbein.ephor.api.export.ExportProperties.Target;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Sends queued exports to Jira. A failure never touches the record it exports. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExportWorker {

    private static final int BATCH = 20;
    private static final Duration MAX_DELAY = Duration.ofHours(6);
    private static final Duration DEFAULT_QUOTA_PAUSE = Duration.ofHours(1);
    // IN () needs a value; no target has an empty name.
    private static final String NO_TARGET = "";

    private final ExportProperties properties;
    private final ExportRepository exportRepository;
    private final IssueContents issueContents;
    private final ClientHttpRequestFactory outboundRequestFactory;

    private final Map<String, JiraClient> clients = new ConcurrentHashMap<>();
    final Map<String, Instant> quotaPause = new ConcurrentHashMap<>();

    @Scheduled(fixedDelayString = "${ephor.export.interval:60000}", initialDelayString = "${ephor.export.interval:60000}")
    public void run() {
        if (properties.getJira().getTargets().isEmpty()) {
            return;
        }
        List<Long> claimed;
        do {
            claimed = exportRepository.claim(blockedTargets(), BATCH);
            claimed.forEach(id -> exportRepository.findById(id).ifPresent(this::send));
        } while (claimed.size() == BATCH);
    }

    private List<String> blockedTargets() {
        quotaPause.values().removeIf(until -> until.isBefore(Instant.now()));
        List<String> blocked = new ArrayList<>(quotaPause.keySet());
        blocked.add(NO_TARGET);
        return blocked;
    }

    private void send(Export export) {
        Target target = properties.getJira().getTargets().get(export.getTarget());
        if (target == null) {
            finish(export, ExportState.failed, "Target " + export.getTarget() + " is not configured", null);
            return;
        }
        if (quotaPause.containsKey(export.getTarget())) {
            finish(export, ExportState.pending, export.getLastError(), quotaPause.get(export.getTarget()));
            return;
        }
        try {
            JiraClient jira = clients.computeIfAbsent(export.getTarget(),
                    name -> new JiraClient(target, outboundRequestFactory));
            Optional<IssueContent> content = issueContents.of(export.getRecordType(), export.getRecordId());
            if (export.getIssueKey() == null) {
                if (content.isEmpty()) {
                    exportRepository.deleteById(export.getId());
                    return;
                }
                create(jira, export, content.get());
            } else {
                if (content.isPresent()) {
                    jira.update(export.getIssueKey(), content.get());
                }
                for (String comment : export.getPendingComments()) {
                    jira.comment(export.getIssueKey(), comment);
                    exportRepository.commentSent(export.getId());
                }
            }
            finish(export, ExportState.exported, null, null);
        } catch (JiraException e) {
            if (e.quotaExceeded()) {
                Instant until = Instant.now().plus(e.retryAfter() != null ? e.retryAfter() : DEFAULT_QUOTA_PAUSE);
                quotaPause.put(export.getTarget(), until);
                log.warn("Export target {} is over its quota; paused until {}", export.getTarget(), until);
                finish(export, ExportState.pending, e.getMessage(), until);
            } else if (e.permanent()) {
                log.warn("Export {} to {} failed: {}", export.getId(), export.getTarget(), e.getMessage());
                finish(export, ExportState.failed, e.getMessage(), null);
            } else {
                retryLater(export, e);
            }
        } catch (Exception e) {
            retryLater(export, e);
        }
    }

    private void create(JiraClient jira, Export export, IssueContent content) {
        String issueKey = jira.create(content);
        exportRepository.created(export.getId(), issueKey);
        try {
            jira.link(issueKey, export.getRecordType(), export.getRecordId());
        } catch (Exception e) {
            log.warn("Issue {} was created but could not be linked to its record: {}", issueKey, e.getMessage());
        }
    }

    private void retryLater(Export export, Exception e) {
        Duration delay = Duration.ofMinutes(1L << Math.min(export.getAttempts(), 9));
        log.warn("Export {} to {} failed, next attempt in {}: {}",
                export.getId(), export.getTarget(), delay.compareTo(MAX_DELAY) > 0 ? MAX_DELAY : delay, e.toString());
        finish(export, ExportState.pending, e.toString(),
                Instant.now().plus(delay.compareTo(MAX_DELAY) > 0 ? MAX_DELAY : delay));
    }

    private void finish(Export export, ExportState state, String error, Instant nextAttemptAt) {
        int attempts = state == ExportState.exported ? 0 : export.getAttempts() + 1;
        int finished = exportRepository.finish(export.getId(), export.getVersion(), state.name(), attempts, error,
                nextAttemptAt != null ? nextAttemptAt : Instant.now());
        if (finished == 0) {
            // The record changed while it was being sent; send it again at once.
            exportRepository.release(export.getId());
        }
    }
}
