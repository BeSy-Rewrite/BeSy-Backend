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
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "documents")
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class Document {
    @EmbeddedId
    private DocumentId documentId;

    @Column(name = "document_date")
    private LocalDate documentDate;

    @Column(name = "comment", nullable = false, columnDefinition = "TEXT")
    private String comment;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    /**
     * Last successfully linked Paperless document.
     * Remains unchanged on failed replacement upload.
     */
    @Column(name = "paperless_id")
    private Long paperlessId;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "upload_state", nullable = false)
    private DocumentState state = DocumentState.NONE;

    @Enumerated(EnumType.STRING)
    @Column(name = "error_code")
    private DocumentErrorCode errorCode;

    @Column(name = "result_message", columnDefinition = "TEXT")
    private String resultMessage;

    @Column(name = "paperless_task_id")
    private String paperlessTaskId;

    @Column(name = "upload_started_at")
    private OffsetDateTime uploadStartedAt;

    @Column(name = "next_poll_at")
    private OffsetDateTime nextPollAt;

    @Column(name = "deleted_at")
    private OffsetDateTime deletedAt;

    /**
     * Wrapper type: {@code null} = new entity, thus no additional SELECT on first
     * save().
     */
    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
