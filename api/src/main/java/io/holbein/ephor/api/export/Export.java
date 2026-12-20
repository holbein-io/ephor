package io.holbein.ephor.api.export;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** Read-only for JPA: every write is a statement in {@link ExportRepository}, so a change and the worker cannot overwrite each other. */
@Entity
@Table(name = "exports")
@Getter
@NoArgsConstructor
public class Export {

    @Id
    private Long id;

    private String target;

    @Enumerated(EnumType.STRING)
    @Column(name = "record_type")
    private RecordType recordType;

    @Column(name = "record_id")
    private long recordId;

    @Column(name = "issue_key")
    private String issueKey;

    @Enumerated(EnumType.STRING)
    private ExportState state;

    private int attempts;

    @Column(name = "last_error")
    private String lastError;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "pending_comments", columnDefinition = "text[]")
    private String[] pendingComments;

    private long version;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
