package de.hs_esslingen.besy.documents;

import java.time.LocalDate;
import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "documents")
@Builder
@AllArgsConstructor
@RequiredArgsConstructor
public class Document {
    @EmbeddedId
    private DocumentId documentId;

    @Column(name = "document_date", nullable = true)
    private LocalDate documentDate;

    @Column(name = "comment", nullable = false, columnDefinition = "TEXT")
    private String comment;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "paperless_id", nullable = true)
    private Long paperlessId;

    @Column(name = "upload_state", nullable = false)
    @Enumerated(EnumType.STRING)
    private DocumentState state;

    @Column(name = "error_code", nullable = true)
    private String errorCode;

    @Column(name = "result_message", nullable = true, columnDefinition = "TEXT")
    private String resultMessage;

    @Column(name = "paperless_task_id", nullable = true)
    private String paperlessTaskId;

    @Column(name = "upload_started_at", nullable = true)
    private OffsetDateTime uploadStartedAt;

    @Column(name = "next_poll_at", nullable = true)
    private OffsetDateTime nextPollAt;

    @Column(name = "deleted_at", nullable = true)
    private OffsetDateTime deletedAt;

    @Version
    long version;
}
