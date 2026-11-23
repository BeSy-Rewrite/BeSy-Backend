package de.hs_esslingen.besy.documents.paperless;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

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
}
