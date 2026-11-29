package de.hs_esslingen.besy.documents;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;

/**
 * Event stream of one order. Hidden from the OpenAPI spec: the Angular client
 * cannot be generated for SSE.
 */
@Hidden
@RestController
@RequiredArgsConstructor
@RequestMapping("${api.prefix}/orders/{orderId}/documents")
public class DocumentEventsController {

    private final DocumentService documentService;
    private final DocumentEventHub hub;

    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> events(@PathVariable Long orderId) {
        documentService.requireOrder(orderId);
        return ResponseEntity.ok()
                .header("Cache-Control", "no-cache")
                .header("X-Accel-Buffering", "no") // nginx-style proxies; harmless elsewhere
                .body(hub.subscribe(orderId));
    }
}
