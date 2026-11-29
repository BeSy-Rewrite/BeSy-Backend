package de.hs_esslingen.besy.documents.paperless;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import de.hs_esslingen.besy.documents.DocumentErrorCode;
import de.hs_esslingen.besy.exceptions.NotFoundException;
import lombok.extern.slf4j.Slf4j;

/**
 * Thin, synchronous client for the parts of the Paperless-ngx API that BeSy
 * uses.
 * Paperless documents are never modified or deleted by BeSy (by design).
 *
 * <p>
 * Errors: {@link PaperlessRejectedException} (upload refused, HTTP 400),
 * {@link PaperlessUnavailableException} (network/timeout/5xx/auth/unexpected
 * answer),
 * {@link NotFoundException} (download/thumbnail of a missing document).
 */
@Slf4j
@Component
public class PaperlessClient {

    private static final ObjectMapper ERROR_MAPPER = new ObjectMapper();
    private static final int MAX_ERROR_BODY_BYTES = 8 * 1024;

    private final RestClient rest;

    @Autowired
    public PaperlessClient(PaperlessProperties properties) {
        this(createRestClient(properties));
    }

    /** For tests (MockRestServiceServer). */
    PaperlessClient(RestClient rest) {
        this.rest = rest;
    }

    static RestClient createRestClient(PaperlessProperties properties) {
        ClientHttpRequestFactorySettings settings = ClientHttpRequestFactorySettings.defaults()
                .withConnectTimeout(properties.getConnectTimeout())
                .withReadTimeout(properties.getReadTimeout());
        ClientHttpRequestFactory factory = ClientHttpRequestFactoryBuilder.httpComponents().build(settings);
        return RestClient.builder()
                // Paperless (Django behind granian) cannot parse chunked multipart bodies:
                // buffer the body
                // so that the request is sent with a Content-Length instead of
                // Transfer-Encoding: chunked.
                .requestFactory(new BufferingClientHttpRequestFactory(factory))
                .baseUrl(properties.getBaseUrl())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Token " + properties.getToken())
                .build();
    }

    // ------------------------------------------------------------------ upload

    /**
     * Uploads the file. Paperless answers with the UUID of the consume task; the
     * document itself exists only after the task succeeded.
     *
     * @param file        resource with a filename (e.g.
     *                    {@code MultipartFile#getResource()})
     * @param contentType the content type of the file, or null to use the default
     *                    (application/octet-stream)
     * @return task UUID
     */
    public String upload(Resource file, MediaType contentType) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        HttpHeaders partHeaders = new HttpHeaders();
        partHeaders.setContentType(contentType != null ? contentType : MediaType.APPLICATION_OCTET_STREAM);
        partHeaders.setContentDisposition(ContentDisposition.formData()
                .name("document")
                .filename(file.getFilename())
                .build());
        body.add("document", new HttpEntity<>(file, partHeaders));
        String response;
        try {
            response = rest.post()
                    .uri("/api/documents/post_document/")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .onStatus(status -> status.value() == 400, (request, res) -> {
                        throw rejected(res);
                    })
                    .body(String.class);
        } catch (RestClientException e) {
            throw unavailable("upload", e);
        }
        return parseTaskId(response);
    }

    // ------------------------------------------------------------------ tasks

    /**
     * @return the task, or empty if Paperless does not know it (yet). Callers treat
     *         empty as "still pending" and rely on their own timeout.
     */
    public Optional<PaperlessTask> findTask(String taskId) {
        try {
            List<PaperlessTask> tasks = rest.get()
                    .uri(uri -> uri.path("/api/tasks/").queryParam("task_id", taskId).build())
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<PaperlessTask>>() {
                    });
            return tasks == null || tasks.isEmpty() ? Optional.empty() : Optional.of(tasks.get(0));
        } catch (RestClientException e) {
            throw unavailable("task lookup", e);
        }
    }

    // -------------------------------------------------------------- documents

    /**
     * Looks up a (non-trashed) document by the MD5 of the original file. Used to
     * link instead of uploading a duplicate.
     */
    public Optional<Long> findDocumentIdByChecksum(String md5) {
        try {
            DocumentPage page = rest.get()
                    .uri(uri -> uri.path("/api/documents/")
                            .queryParam("checksum__iexact", md5)
                            .queryParam("fields", "id")
                            .queryParam("page_size", 1)
                            .build())
                    .retrieve()
                    .body(DocumentPage.class);
            if (page == null || page.results() == null || page.results().isEmpty()) {
                return Optional.empty();
            }
            return Optional.ofNullable(page.results().get(0).id());
        } catch (RestClientException e) {
            throw unavailable("checksum lookup", e);
        }
    }

    /**
     * @return false if Paperless answers 404 (does not exist, is trashed, or is not
     *         visible to our user).
     */
    public boolean documentExists(long documentId) {
        try {
            return rest.get()
                    .uri("/api/documents/{id}/?fields=id", documentId)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 200) {
                            return true;
                        }
                        if (status == 404) {
                            return false;
                        }
                        log.warn("Paperless existence check for document {} answered HTTP {}", documentId, status);
                        throw new PaperlessUnavailableException();
                    });
        } catch (RestClientException e) {
            throw unavailable("existence check", e);
        }
    }

    /**
     * Archive version (OCR'd PDF/A) if Paperless has one, otherwise the original.
     */
    public PaperlessFile download(long documentId) {
        return fetchBinary("download", "/api/documents/{id}/download/", documentId);
    }

    /** Thumbnail (WebP). */
    public PaperlessFile thumbnail(long documentId) {
        return fetchBinary("thumbnail", "/api/documents/{id}/thumb/", documentId);
    }

    // ---------------------------------------------------------------- helpers

    private PaperlessFile fetchBinary(String operation, String path, long documentId) {
        try {
            // Upload limit is 10 MB, so buffering the bytes is acceptable.
            ResponseEntity<byte[]> response = rest.get()
                    .uri(path, documentId)
                    .accept(MediaType.ALL)
                    .retrieve()
                    .onStatus(status -> status.value() == 404, (request, res) -> {
                        throw new NotFoundException("Das verknüpfte Dokument wurde in Paperless nicht gefunden.");
                    })
                    .toEntity(byte[].class);
            HttpHeaders headers = response.getHeaders();
            byte[] content = response.getBody() != null ? response.getBody() : new byte[0];
            MediaType contentType = headers.getContentType() != null
                    ? headers.getContentType()
                    : MediaType.APPLICATION_OCTET_STREAM;
            return new PaperlessFile(content, contentType, headers.getContentDisposition().getFilename());
        } catch (RestClientException e) {
            throw unavailable(operation, e);
        }
    }

    private static String parseTaskId(String response) {
        String candidate = response == null ? "" : response.replace("\"", "").strip();
        try {
            return UUID.fromString(candidate).toString();
        } catch (IllegalArgumentException e) {
            log.warn("Paperless upload answered with something that is not a task id: '{}'", candidate);
            throw new PaperlessUnavailableException(e);
        }
    }

    private static PaperlessRejectedException rejected(ClientHttpResponse response) throws IOException {
        String raw = new String(response.getBody().readNBytes(MAX_ERROR_BODY_BYTES), StandardCharsets.UTF_8);
        String detail = extractMessages(raw);
        DocumentErrorCode code = detail.toLowerCase(Locale.ROOT).contains("not supported")
                ? DocumentErrorCode.UNSUPPORTED_TYPE
                : DocumentErrorCode.UNKNOWN;
        return new PaperlessRejectedException(code, detail);
    }

    /** Flattens {@code {"document":["msg1","msg2"]}} into {@code "msg1; msg2"}. */
    static String extractMessages(String raw) {
        try {
            List<String> messages = new ArrayList<>();
            collectTexts(ERROR_MAPPER.readTree(raw), messages);
            if (!messages.isEmpty()) {
                return String.join("; ", messages);
            }
        } catch (JsonProcessingException _) {
            // not JSON, fall through to the raw text
        }
        return raw.isBlank() ? "Paperless hat die Datei abgelehnt." : raw.strip();
    }

    private static void collectTexts(JsonNode node, List<String> out) {
        if (node == null) {
            return;
        }
        if (node.isTextual()) {
            out.add(node.asText());
        } else {
            node.forEach(child -> collectTexts(child, out));
        }
    }

    private static PaperlessUnavailableException unavailable(String operation, RestClientException cause) {
        if (cause instanceof RestClientResponseException responseException
                && (responseException.getStatusCode().value() == 401
                        || responseException.getStatusCode().value() == 403)) {
            log.error("Paperless refused our credentials during '{}' (HTTP {}). Check paperless.api.token.",
                    operation, responseException.getStatusCode().value());
        } else {
            log.warn("Paperless call '{}' failed: {}", operation, cause.toString());
        }
        return new PaperlessUnavailableException(cause);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record DocumentPage(List<DocumentRef> results) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record DocumentRef(Long id) {
    }
}
