package de.hs_esslingen.besy.documents;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import de.hs_esslingen.besy.exceptions.BadRequestException;
import de.hs_esslingen.besy.exceptions.NotFoundException;
import de.hs_esslingen.besy.repositories.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentService {
    private final DocumentRepository documentRepository;
    private final OrderRepository orderRepository;
    private final DocumentMapper documentMapper;

    @Transactional(readOnly = true)
    public List<Document> getAllDocuments(Long orderId) {
        requireOrder(orderId);
        return documentRepository.findActiveByOrderId(orderId);
    }

    @Transactional(readOnly = true)
    public Document getDocument(Long orderId, Long documentId) {
        return findActive(orderId, documentId);
    }

    @Transactional
    public Document createDocument(DocumentRequestDTO dto, Long orderId) {
        if (dto.getPaperlessId() != null) {
            // TODO: Validate Paperless ID against Paperless and create document as
            // COMPLETED
            throw new BadRequestException("Verknüpfung mit einer Paperless-ID wird noch nicht unterstützt.");
        }

        // Locking the order row: serializes the ID assignment per order (like
        // ItemService)
        orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new NotFoundException("Bestellung nicht gefunden."));

        long nextId = documentRepository.findMaxId(orderId).orElse(0L) + 1;

        Document document = documentMapper.toEntity(dto);
        document.setDocumentId(new DocumentId(orderId, nextId));
        document.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        document.setState(DocumentState.NONE);
        return documentRepository.save(document);
    }

    @Transactional
    public Document updateDocument(Long orderId, Long documentId, DocumentUpdateDTO dto) {
        if (dto.getPaperlessId() != null) {
            // TODO(Schritt 3): assign with validation against Paperless
            throw new BadRequestException("Verknüpfung mit einer Paperless-ID wird noch nicht unterstützt.");
        }
        Document document = findActive(orderId, documentId);
        documentMapper.partialUpdate(document, dto);
        return documentRepository.save(document);
    }

    @Transactional
    public void deleteDocument(Long orderId, Long documentId) {
        Document document = findActive(orderId, documentId);
        document.setDeletedAt(OffsetDateTime.now(ZoneOffset.UTC));
        documentRepository.save(document);
    }

    public Document uploadFile(Long orderId, Long documentId, MultipartFile file) {
        // TODO(Schritt 3): reservieren -> Paperless-Upload -> Task-ID speichern
        throw new UnsupportedOperationException("Datei-Upload ist noch nicht implementiert.");
    }

    public byte[] getFile(Long orderId, Long documentId) {
        // TODO(Schritt 2/3)
        throw new UnsupportedOperationException("Download ist noch nicht implementiert.");
    }

    public byte[] getPreview(Long orderId, Long documentId) {
        // TODO(Schritt 2/3)
        throw new UnsupportedOperationException("Vorschau ist noch nicht implementiert.");
    }

    private Document findActive(Long orderId, Long documentId) {
        return documentRepository.findActive(orderId, documentId)
                .orElseThrow(() -> new NotFoundException("Dokument nicht gefunden."));
    }

    private void requireOrder(Long orderId) {
        if (!orderRepository.existsById(orderId)) {
            throw new NotFoundException("Bestellung nicht gefunden.");
        }
    }
}
