package io.holbein.ephor.api.service;

import io.holbein.ephor.api.auth.UserContext;
import io.holbein.ephor.api.auth.UserContextHolder;
import io.holbein.ephor.api.dto.vulnerability.CommentRequest;
import io.holbein.ephor.api.entity.Comment;
import io.holbein.ephor.api.entity.Comment.CommentType;
import io.holbein.ephor.api.entity.Vulnerability;
import io.holbein.ephor.api.exception.ForbiddenException;
import io.holbein.ephor.api.exception.ResourceNotFoundException;
import io.holbein.ephor.api.model.enums.EntityType;
import io.holbein.ephor.api.model.enums.SeverityLevel;
import io.holbein.ephor.api.repositories.CommentRepository;
import io.holbein.ephor.api.repositories.VulnerabilityRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommentServiceTest extends BaseIntegrationTest {

    @Autowired
    private CommentService commentService;

    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private VulnerabilitiesService vulnerabilitiesService;

    @Autowired
    private VulnerabilityRepository vulnerabilityRepository;

    @BeforeEach
    void setUp() {
        commentRepository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clearContext();
    }

    @Test
    void addComment_setsEntityTypeAndBody() {
        setUser("alice", List.of("ephor-analysts"));

        Comment comment = commentService.addComment(EntityType.VULNERABILITY, 1L, "Needs investigation");

        assertThat(comment.getId()).isNotNull();
        assertThat(comment.getEntityType()).isEqualTo(EntityType.VULNERABILITY);
        assertThat(comment.getEntityId()).isEqualTo(1L);
        assertThat(comment.getBody()).isEqualTo("Needs investigation");
        assertThat(comment.getCreatedBy()).isEqualTo("alice");
    }

    @Test
    void getComments_returnsByEntityTypeAndId() {
        setUser("alice", List.of("ephor-analysts"));

        commentService.addComment(EntityType.VULNERABILITY, 1L, "Comment on vuln 1");
        commentService.addComment(EntityType.VULNERABILITY, 1L, "Another comment on vuln 1");
        commentService.addComment(EntityType.REMEDIATION, 2L, "Comment on remediation 2");

        List<Comment> vulnComments = commentService.getComments(EntityType.VULNERABILITY, 1L);
        assertThat(vulnComments).hasSize(2);

        List<Comment> remediationComments = commentService.getComments(EntityType.REMEDIATION, 2L);
        assertThat(remediationComments).hasSize(1);

        List<Comment> emptyComments = commentService.getComments(EntityType.VULNERABILITY, 999L);
        assertThat(emptyComments).isEmpty();
    }

    @Test
    void updateComment_ownerCanUpdate() {
        setUser("alice", List.of("ephor-analysts"));
        Comment comment = commentService.addComment(EntityType.VULNERABILITY, 1L, "Original text");

        Comment updated = commentService.updateComment(comment.getId(), "Updated text");

        assertThat(updated.getBody()).isEqualTo("Updated text");
    }

    @Test
    void updateComment_nonOwnerForbidden() {
        setUser("alice", List.of("ephor-analysts"));
        Comment comment = commentService.addComment(EntityType.VULNERABILITY, 1L, "Alice's comment");

        setUser("bob", List.of("ephor-analysts"));

        assertThatThrownBy(() -> commentService.updateComment(comment.getId(), "Bob's edit"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("your own comments");
    }

    @Test
    void updateComment_adminCanUpdateAnyComment() {
        setUser("alice", List.of("ephor-analysts"));
        Comment comment = commentService.addComment(EntityType.VULNERABILITY, 1L, "Alice's comment");

        setUser("admin-user", List.of("ephor-admins"));

        Comment updated = commentService.updateComment(comment.getId(), "Admin override");
        assertThat(updated.getBody()).isEqualTo("Admin override");
    }

    @Test
    void deleteComment_ownerCanDelete() {
        setUser("alice", List.of("ephor-analysts"));
        Comment comment = commentService.addComment(EntityType.VULNERABILITY, 1L, "To be deleted");

        commentService.deleteComment(comment.getId());

        assertThat(commentRepository.findById(comment.getId())).isEmpty();
    }

    @Test
    void deleteComment_nonOwnerForbidden() {
        setUser("alice", List.of("ephor-analysts"));
        Comment comment = commentService.addComment(EntityType.VULNERABILITY, 1L, "Alice's comment");

        setUser("bob", List.of("ephor-analysts"));

        assertThatThrownBy(() -> commentService.deleteComment(comment.getId()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void deleteComment_adminCanDeleteAnyComment() {
        setUser("alice", List.of("ephor-analysts"));
        Comment comment = commentService.addComment(EntityType.VULNERABILITY, 1L, "Alice's comment");

        setUser("admin-user", List.of("ephor-admins"));

        commentService.deleteComment(comment.getId());
        assertThat(commentRepository.findById(comment.getId())).isEmpty();
    }

    @Test
    void deleteVulnerabilityComment_nonOwnerForbidden() {
        Vulnerability vulnerability = vulnerabilityRepository.save(Vulnerability.builder()
                .cveId("CVE-2025-3000")
                .packageName("openssl")
                .packageVersion("3.0.0")
                .severity(SeverityLevel.HIGH)
                .scannerType("trivy")
                .build());
        setUser("alice", List.of("ephor-analysts"));
        CommentRequest request = new CommentRequest();
        request.setComment("Alice's comment");
        request.setCommentType(CommentType.triage);
        Comment comment = vulnerabilitiesService.addComment(vulnerability.getId(), request);

        setUser("bob", List.of("ephor-analysts"));
        assertThatThrownBy(() -> vulnerabilitiesService.deleteComment(comment.getId(), vulnerability.getId()))
                .isInstanceOf(ForbiddenException.class);

        setUser("alice", List.of("ephor-analysts"));
        assertThat(vulnerabilitiesService.deleteComment(comment.getId(), vulnerability.getId())).isTrue();
    }

    @Test
    void vulnerabilityComments_areSharedByBothEndpointFamilies() {
        Vulnerability vulnerability = vulnerabilityRepository.save(Vulnerability.builder()
                .cveId("CVE-2025-3001")
                .packageName("openssl")
                .packageVersion("3.0.0")
                .severity(SeverityLevel.HIGH)
                .scannerType("trivy")
                .build());
        long id = vulnerability.getId();
        setUser("alice", List.of("ephor-analysts"));
        CommentRequest request = new CommentRequest();
        request.setComment("From the detail page");
        request.setCommentType(CommentType.triage);
        Comment fromDetailPage = vulnerabilitiesService.addComment(id, request);
        Comment generic = commentService.addComment(EntityType.VULNERABILITY, id, "From the comment API");

        assertThat(commentService.getComments(EntityType.VULNERABILITY, id))
                .extracting(Comment::getId).containsExactly(fromDetailPage.getId(), generic.getId());
        assertThat(vulnerabilitiesService.getCommentsByVulnerabilityId(id))
                .extracting(Comment::getId).containsExactly(generic.getId(), fromDetailPage.getId());

        assertThat(commentService.updateComment(fromDetailPage.getId(), "Edited").getBody()).isEqualTo("Edited");
        assertThat(vulnerabilitiesService.deleteComment(generic.getId(), id)).isTrue();
        commentService.deleteComment(fromDetailPage.getId());
        assertThat(commentService.getComments(EntityType.VULNERABILITY, id)).isEmpty();
    }

    @Test
    void updateComment_notFound_throwsException() {
        setUser("alice", List.of("ephor-analysts"));

        assertThatThrownBy(() -> commentService.updateComment(999L, "no such comment"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteComment_notFound_throwsException() {
        setUser("alice", List.of("ephor-analysts"));

        assertThatThrownBy(() -> commentService.deleteComment(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private void setUser(String username, List<String> groups) {
        UserContextHolder.setContext(new UserContext(username, username + "@test.com", groups, username));
    }
}
