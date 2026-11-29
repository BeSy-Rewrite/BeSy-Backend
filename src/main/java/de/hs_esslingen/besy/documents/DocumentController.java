package de.hs_esslingen.besy.documents;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import de.hs_esslingen.besy.documents.paperless.PaperlessFile;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("${api.prefix}/orders/{orderId}/documents")
public class DocumentController {
    private final DocumentService documentService;
    private final DocumentMapper documentMapper;

    @PostMapping
    public ResponseEntity<DocumentResponseDTO> createDocument(@PathVariable Long orderId,
            @Valid @RequestBody DocumentRequestDTO documentDto) {
        Document document = documentService.createDocument(documentDto, orderId);
        return ResponseEntity.status(HttpStatus.CREATED).body(documentMapper.toDto(document));
    }

    @GetMapping
    public ResponseEntity<List<DocumentResponseDTO>> getAllDocuments(@PathVariable Long orderId) {
        return ResponseEntity.ok(documentMapper.toDto(documentService.getAllDocuments(orderId)));
    }

    @GetMapping("/{documentId}")
    public ResponseEntity<DocumentResponseDTO> getDocumentById(@PathVariable Long orderId,
            @PathVariable Long documentId) {
        return ResponseEntity.ok(documentMapper.toDto(documentService.getDocument(orderId, documentId)));
    }

    @PatchMapping("/{documentId}")
    public ResponseEntity<DocumentResponseDTO> updateDocument(@PathVariable Long orderId,
            @PathVariable Long documentId, @RequestBody DocumentUpdateDTO documentDto) {
        Document document = documentService.updateDocument(orderId, documentId, documentDto);
        return ResponseEntity.ok(documentMapper.toDto(document));
    }

    @DeleteMapping("/{documentId}")
    public ResponseEntity<Void> deleteDocument(@PathVariable Long orderId, @PathVariable Long documentId) {
        documentService.deleteDocument(orderId, documentId);
        return ResponseEntity.noContent().build();
    }

    /**
     * Uploads or replaces the file. 202: processing continues in the background,
     * result via GET/SSE.
     */
    @PutMapping(value = "/{documentId}/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentResponseDTO> uploadFile(@PathVariable Long orderId, @PathVariable Long documentId,
            @RequestPart("file") MultipartFile file) {
        Document document = documentService.uploadFile(orderId, documentId, file);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(documentMapper.toDto(document));
    }

    /**
     * Removes the link to the Paperless document (the Paperless document stays
     * untouched).
     */
    @DeleteMapping("/{documentId}/file")
    public ResponseEntity<DocumentResponseDTO> unlinkFile(@PathVariable Long orderId, @PathVariable Long documentId) {
        return ResponseEntity.ok(documentMapper.toDto(documentService.unlinkFile(orderId, documentId)));
    }

    @GetMapping("/{documentId}/file")
    @ApiResponse(responseCode = "200", content = @Content(mediaType = "application/octet-stream", schema = @Schema(type = "string", format = "binary")))
    public ResponseEntity<byte[]> getFile(@PathVariable Long orderId, @PathVariable Long documentId) {
        PaperlessFile file = documentService.getFile(orderId, documentId);
        String filename = file.filename() != null ? file.filename()
                : "dokument-%d-%d".formatted(orderId, documentId);
        return ResponseEntity.ok()
                .contentType(file.contentType())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(file.content());
    }

    @GetMapping("/{documentId}/preview")
    @ApiResponse(responseCode = "200", content = @Content(mediaType = "image/webp", schema = @Schema(type = "string", format = "binary")))
    public ResponseEntity<byte[]> getPreview(@PathVariable Long orderId, @PathVariable Long documentId) {
        PaperlessFile preview = documentService.getPreview(orderId, documentId);
        return ResponseEntity.ok().contentType(preview.contentType()).body(preview.content());
    }
}
