package de.hs_esslingen.besy.documents.paperless;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

/**
 * Binds {@code paperless.api.*}. The legacy keys (upload-url, download-url,
 * ...)
 * are ignored here; they are still read by the old PaperlessService until it is
 * removed.
 */
@Component
@Validated
@ConfigurationProperties(prefix = "paperless.api")
@Getter
@Setter
public class PaperlessProperties {

    @NotBlank
    private String baseUrl;

    @NotBlank
    private String token;

    private Duration connectTimeout = Duration.ofSeconds(5);

    private Duration readTimeout = Duration.ofSeconds(30);

    /** Interval between two poll cycles; also the lease a claimed document gets. */
    private Duration pollInterval = Duration.ofSeconds(2);

    /**
     * A PROCESSING document with a task that is older than this becomes
     * FAILED/TIMEOUT.
     */
    private Duration processingTimeout = Duration.ofMinutes(10);

    /**
     * A PROCESSING document WITHOUT task (upload interrupted) older than this
     * becomes FAILED/UPLOAD_INTERRUPTED.
     */
    private Duration orphanTimeout = Duration.ofMinutes(2);

    /** Max documents per cycle. */
    @Min(1)
    private int pollBatchSize = 20;

    /** Switch the poller off, e.g. for local work without Paperless. */
    private boolean pollEnabled = true;
}
