package de.hs_esslingen.besy.documents;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import de.hs_esslingen.besy.exceptions.NotFoundException;
import jakarta.transaction.Transactional;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@AllArgsConstructor
public class DocumentService {
    private final DocumentRepository documentRepository;
    private final DocumentMapper documentMapper;

    public List<Document> getAllDocuments(Long orderId) {
        return documentRepository.findAllByDocumentId_OrderIdAndDeletedAtIsNull(orderId);
    }

    public Document getDocument(Long orderId, Long documentId) {
        return documentRepository.findByDocumentId_OrderIdAndDocumentId_IdAndDeletedAtIsNull(orderId, documentId)
                .orElseThrow(() -> new NotFoundException("Dokument nicht gefunden."));
    }

    @Transactional
    public Document createDocument(DocumentRequestDTO documentDto, Long orderId) {
        Document document = documentMapper.toEntity(documentDto);

        long newId = documentRepository.findMaxDocumentIdByDocumentId_OrderId(orderId)
                .orElse(1L);

        document.setDocumentId(new DocumentId(orderId, newId));
        document.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        document.setState(DocumentState.NONE);

        return documentRepository.save(document);
    }

    public Document updateDocument(Long orderId, Long documentId, DocumentUpdateDTO documentDto) {
        Document document = documentRepository
                .findByDocumentId_OrderIdAndDocumentId_IdAndDeletedAtIsNull(orderId, documentId)
                .orElseThrow(() -> new NotFoundException("Dokument nicht gefunden."));
        documentMapper.partialUpdate(document, documentDto);

        return documentRepository.save(document);
    }

    public Document uploadFile(Long orderId, Long documentId, MultipartFile file) {
        Document document = documentRepository
                .findByDocumentId_OrderIdAndDocumentId_IdAndDeletedAtIsNull(orderId, documentId)
                .orElseThrow(() -> new NotFoundException("Dokument nicht gefunden."));
        document.setState(DocumentState.PROCESSING);

        // TODO: Implement file upload logic here

        return documentRepository.save(document);
    }

    public void deleteDocument(Long orderId, Long documentId) {
        Document document = documentRepository
                .findByDocumentId_OrderIdAndDocumentId_IdAndDeletedAtIsNull(orderId, documentId)
                .orElseThrow(() -> new NotFoundException("Dokument nicht gefunden."));
        document.setDeletedAt(OffsetDateTime.now(ZoneOffset.UTC));
        documentRepository.save(document);
    }

    public byte[] getFile(Long orderId, Long documentId) {
        // TODO Auto-generated method stub
        throw new UnsupportedOperationException("Unimplemented method 'getFile'");
    }

    public byte[] getPreview(Long orderId, Long documentId) {
        // TODO Auto-generated method stub
        throw new UnsupportedOperationException("Unimplemented method 'getPreview'");
    }
}
