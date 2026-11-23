package de.hs_esslingen.besy.documents;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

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

        List<Document> documents = documentService.getAllDocuments(orderId);
        return ResponseEntity.ok(documentMapper.toDto(documents));
    }

    @GetMapping("/{documentId}")
    public ResponseEntity<DocumentResponseDTO> getDocumentById(@PathVariable Long orderId,
            @PathVariable Long documentId) {

        Document document = documentService.getDocument(orderId, documentId);
        return ResponseEntity.ok(documentMapper.toDto(document));
    }

    @PatchMapping("/{documentId}")
    public ResponseEntity<DocumentResponseDTO> updateDocument(@PathVariable Long orderId, @PathVariable Long documentId,
            @RequestBody DocumentUpdateDTO documentDto) {

        Document document = documentService.updateDocument(orderId, documentId, documentDto);
        return ResponseEntity.ok(documentMapper.toDto(document));
    }

    @PutMapping("/{documentId}/file")
    public ResponseEntity<DocumentResponseDTO> uploadFile(@PathVariable Long orderId, @PathVariable Long documentId,
            @RequestParam("file") MultipartFile file) {

        Document document = documentService.uploadFile(orderId, documentId, file);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(documentMapper.toDto(document));
    }

    @GetMapping("/{documentId}/file")
    public ResponseEntity<byte[]> getFile(@PathVariable Long orderId, @PathVariable Long documentId) {

        byte[] file = documentService.getFile(orderId, documentId);
        return ResponseEntity.ok(file);
    }

    @GetMapping("/{documentId}/preview")
    public ResponseEntity<byte[]> getPreview(@PathVariable Long orderId, @PathVariable Long documentId) {

        byte[] preview = documentService.getPreview(orderId, documentId);
        return ResponseEntity.ok(preview);
    }

    @DeleteMapping("/{documentId}")
    public ResponseEntity<Void> deleteDocument(@PathVariable Long orderId, @PathVariable Long documentId) {

        documentService.deleteDocument(orderId, documentId);
        return ResponseEntity.noContent().build();
    }
}
