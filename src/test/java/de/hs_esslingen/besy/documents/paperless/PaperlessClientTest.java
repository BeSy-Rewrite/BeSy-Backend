package de.hs_esslingen.besy.documents.paperless;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import de.hs_esslingen.besy.documents.DocumentErrorCode;
import de.hs_esslingen.besy.exceptions.NotFoundException;

class PaperlessClientTest {

    private static final String BASE = "http://paperless.test";
    private static final String TASK_ID = "82ad5acd-7392-4374-a712-12a6be2a21c0";

    // Real answers of Paperless 2.19.2 (GET /api/tasks/?task_id=...)
    private static final String TASK_SUCCESS = """
            [{"id":345,"task_id":"82ad5acd-7392-4374-a712-12a6be2a21c0","task_name":"consume_file",
            "task_file_name":"restricted.pdf","date_created":"2026-11-23T19:59:02.523791Z",
            "date_done":"2026-11-23T19:59:06.437663Z","type":"auto_task","status":"SUCCESS",
            "result":"Success. New document id 60 created","acknowledged":false,
            "related_document":"60","owner":3}]""";
    private static final String TASK_STARTED = """
            [{"id":348,"task_id":"b08903ad-41bc-45a5-a700-2841503b4595","task_name":"consume_file",
            "task_file_name":"Konzept.pdf","date_created":"2026-11-23T20:03:16.379466Z","date_done":null,
            "type":"auto_task","status":"STARTED","result":null,"acknowledged":false,
            "related_document":null,"owner":3}]""";

    private MockRestServiceServer server;
    private PaperlessClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(BASE)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Token secret");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new PaperlessClient(builder.build());
    }

    @AfterEach
    void verifyAllExpectationsMet() {
        server.verify();
    }

    private static Resource file(String filename) {
        return new ByteArrayResource("%PDF-1.4".getBytes()) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
    }

    // ------------------------------------------------------------------ upload

    @Test
    void upload_returnsTaskId_andSendsTokenAndMultipartWithFilename() {
        server.expect(requestTo(BASE + "/api/documents/post_document/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Token secret"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(content().string(containsString("name=\"document\"")))
                .andExpect(content().string(containsString("filename=\"rechnung.pdf\"")))
                .andExpect(content().string(containsString("Content-Type: application/pdf")))
                .andRespond(withSuccess("\"" + TASK_ID + "\"", MediaType.APPLICATION_JSON));

        assertThat(client.upload(file("rechnung.pdf"), MediaType.APPLICATION_PDF)).isEqualTo(TASK_ID);
    }

    @Test
    void upload_unsupportedFileType_isRejectedWithCode() {
        server.expect(requestTo(BASE + "/api/documents/post_document/"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"document\":[\"File type application/vnd.microsoft.portable-executable not supported\"]}"));

        assertThatThrownBy(() -> client.upload(file("exe.pdf"), MediaType.APPLICATION_OCTET_STREAM))
                .isInstanceOfSatisfying(PaperlessRejectedException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(DocumentErrorCode.UNSUPPORTED_TYPE);
                    assertThat(e.getMessage())
                            .isEqualTo("File type application/vnd.microsoft.portable-executable not supported");
                });
    }

    @Test
    void upload_otherBadRequest_isRejectedAsUnknown() {
        server.expect(requestTo(BASE + "/api/documents/post_document/"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"document\":[\"The submitted file is empty.\"]}"));

        assertThatThrownBy(() -> client.upload(file("empty.pdf"), MediaType.APPLICATION_OCTET_STREAM))
                .isInstanceOfSatisfying(PaperlessRejectedException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(DocumentErrorCode.UNKNOWN));
    }

    @Test
    void upload_serverError_isUnavailable() {
        server.expect(requestTo(BASE + "/api/documents/post_document/")).andRespond(withServerError());

        assertThatThrownBy(() -> client.upload(file("a.pdf"), MediaType.APPLICATION_OCTET_STREAM))
                .isInstanceOf(PaperlessUnavailableException.class);
    }

    @Test
    void upload_invalidToken_isUnavailable() {
        server.expect(requestTo(BASE + "/api/documents/post_document/"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.upload(file("a.pdf"), MediaType.APPLICATION_PDF))
                .isInstanceOf(PaperlessUnavailableException.class);
    }

    @Test
    void upload_connectionProblem_isUnavailable() {
        server.expect(requestTo(BASE + "/api/documents/post_document/"))
                .andRespond(withException(new IOException("Connection refused")));

        assertThatThrownBy(() -> client.upload(file("a.pdf"), MediaType.APPLICATION_PDF))
                .isInstanceOf(PaperlessUnavailableException.class);
    }

    @Test
    void upload_answerWithoutTaskId_isUnavailable() {
        server.expect(requestTo(BASE + "/api/documents/post_document/"))
                .andRespond(withSuccess("\"not-a-uuid\"", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.upload(file("a.pdf"), MediaType.APPLICATION_PDF))
                .isInstanceOf(PaperlessUnavailableException.class);
    }

    @Test
    void upload_forwardsTheGivenContentTypeOfThePart() {
        server.expect(requestTo(BASE + "/api/documents/post_document/"))
                .andExpect(content().string(containsString("Content-Type: image/png")))
                .andRespond(withSuccess("\"" + TASK_ID + "\"", MediaType.APPLICATION_JSON));

        assertThat(client.upload(file("foto.png"), MediaType.IMAGE_PNG)).isEqualTo(TASK_ID);
    }

    // ------------------------------------------------------------------- tasks

    @Test
    void findTask_parsesRealSuccessAnswer() {
        server.expect(requestTo(startsWith(BASE + "/api/tasks/")))
                .andExpect(queryParam("task_id", TASK_ID))
                .andRespond(withSuccess(TASK_SUCCESS, MediaType.APPLICATION_JSON));

        Optional<PaperlessTask> task = client.findTask(TASK_ID);

        assertThat(task).contains(new PaperlessTask(TASK_ID, "SUCCESS", "Success. New document id 60 created", "60"));
    }

    @Test
    void findTask_parsesRunningTaskWithNulls() {
        server.expect(requestTo(startsWith(BASE + "/api/tasks/")))
                .andRespond(withSuccess(TASK_STARTED, MediaType.APPLICATION_JSON));

        PaperlessTask task = client.findTask("b08903ad-41bc-45a5-a700-2841503b4595").orElseThrow();

        assertThat(task.status()).isEqualTo("STARTED");
        assertThat(task.relatedDocument()).isNull();
        assertThat(task.result()).isNull();
    }

    @Test
    void findTask_emptyList_meansNotRegisteredYet() {
        server.expect(requestTo(startsWith(BASE + "/api/tasks/")))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(client.findTask(TASK_ID)).isEmpty();
    }

    // --------------------------------------------------------------- documents

    @Test
    void findDocumentIdByChecksum_returnsFirstResult() {
        server.expect(requestTo(startsWith(BASE + "/api/documents/")))
                .andExpect(queryParam("checksum__iexact", "d41d8cd98f00b204e9800998ecf8427e"))
                .andRespond(withSuccess(
                        "{\"count\":1,\"next\":null,\"previous\":null,\"all\":[7],\"results\":[{\"id\":7}]}",
                        MediaType.APPLICATION_JSON));

        assertThat(client.findDocumentIdByChecksum("d41d8cd98f00b204e9800998ecf8427e")).contains(7L);
    }

    @Test
    void findDocumentIdByChecksum_noResult_isEmpty() {
        server.expect(requestTo(startsWith(BASE + "/api/documents/")))
                .andRespond(withSuccess("{\"count\":0,\"next\":null,\"previous\":null,\"all\":[],\"results\":[]}",
                        MediaType.APPLICATION_JSON));

        assertThat(client.findDocumentIdByChecksum("abc")).isEmpty();
    }

    @Test
    void documentExists_distinguishesFoundNotFoundAndErrors() {
        server.expect(requestTo(startsWith(BASE + "/api/documents/7/")))
                .andRespond(withSuccess("{\"id\":7}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(startsWith(BASE + "/api/documents/8/")))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(startsWith(BASE + "/api/documents/9/")))
                .andRespond(withServerError());

        assertThat(client.documentExists(7)).isTrue();
        assertThat(client.documentExists(8)).isFalse();
        assertThatThrownBy(() -> client.documentExists(9)).isInstanceOf(PaperlessUnavailableException.class);
    }

    @Test
    void download_returnsBytesContentTypeAndFilename() {
        server.expect(requestTo(BASE + "/api/documents/7/download/"))
                .andRespond(withSuccess("PDFDATA".getBytes(), MediaType.APPLICATION_PDF)
                        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Beleg.pdf\""));

        PaperlessFile file = client.download(7);

        assertThat(file.content()).isEqualTo("PDFDATA".getBytes());
        assertThat(file.contentType()).isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(file.filename()).isEqualTo("Beleg.pdf");
    }

    @Test
    void thumbnail_usesThumbEndpoint() {
        server.expect(requestTo(BASE + "/api/documents/7/thumb/"))
                .andRespond(withSuccess(new byte[] { 1, 2, 3 }, MediaType.parseMediaType("image/webp")));

        PaperlessFile file = client.thumbnail(7);

        assertThat(file.contentType()).isEqualTo(MediaType.parseMediaType("image/webp"));
        assertThat(file.filename()).isNull();
    }

    @Test
    void download_missingDocument_isNotFound() {
        server.expect(requestTo(BASE + "/api/documents/7/download/"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> client.download(7)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void extractMessages_handlesNonJsonAndEmptyBodies() {
        assertThat(PaperlessClient.extractMessages("plain text")).isEqualTo("plain text");
        assertThat(PaperlessClient.extractMessages("")).isNotBlank();
        assertThat(PaperlessClient.extractMessages("{\"detail\":\"Nope\"}")).isEqualTo("Nope");
    }
}
