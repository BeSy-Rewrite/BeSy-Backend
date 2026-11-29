package de.hs_esslingen.besy.documents.paperless;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;

import com.sun.net.httpserver.HttpServer;

/**
 * MockRestServiceServer bypasses the transport, so it cannot see how the body
 * is
 * framed. This test talks to a real server socket.
 */
class PaperlessClientTransportTest {

    private static final String TASK_ID = "82ad5acd-7392-4374-a712-12a6be2a21c0";

    private HttpServer server;
    private final AtomicReference<String> contentLength = new AtomicReference<>();
    private final AtomicReference<String> transferEncoding = new AtomicReference<>();
    private final AtomicReference<byte[]> body = new AtomicReference<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/documents/post_document/", exchange -> {
            contentLength.set(exchange.getRequestHeaders().getFirst("Content-Length"));
            transferEncoding.set(exchange.getRequestHeaders().getFirst("Transfer-Encoding"));
            body.set(exchange.getRequestBody().readAllBytes());
            byte[] response = ("\"" + TASK_ID + "\"").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void upload_isSentWithContentLength_notChunked() {
        PaperlessProperties properties = new PaperlessProperties();
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setToken("secret");
        PaperlessClient client = new PaperlessClient(properties);

        byte[] pdf = new byte[200_000]; // large enough to be written in several chunks if streamed
        String taskId = client.upload(new ByteArrayResource(pdf) {
            @Override
            public String getFilename() {
                return "luna.pdf";
            }
        }, MediaType.APPLICATION_PDF);

        assertThat(taskId).isEqualTo(TASK_ID);
        assertThat(transferEncoding.get()).isNull();
        assertThat(contentLength.get()).isNotNull();
        assertThat(Long.parseLong(contentLength.get())).isGreaterThan(pdf.length);
        assertThat(new String(body.get(), StandardCharsets.ISO_8859_1))
                .contains("name=\"document\"")
                .contains("filename=\"luna.pdf\"");
    }
}
