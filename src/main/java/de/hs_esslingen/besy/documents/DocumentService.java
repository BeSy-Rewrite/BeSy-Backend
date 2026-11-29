package de.hs_esslingen.besy.documents;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.DigestUtils;
import org.springframework.web.multipart.MultipartFile;

import de.hs_esslingen.besy.documents.paperless.PaperlessClient;
import de.hs_esslingen.besy.documents.paperless.PaperlessFile;
import de.hs_esslingen.besy.exceptions.BadRequestException;
import de.hs_esslingen.besy.exceptions.NotFoundException;
import de.hs_esslingen.besy.repositories.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Facade used by the controller. Deliberately NOT transactional: it talks to
 * Paperless, and no database transaction may be open during those HTTP calls.
 * All writes go through {@link DocumentStateService}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentService {
    private final DocumentRepository documentRepository;
    private final OrderRepository orderRepository;
    private final DocumentStateService states;
    private final PaperlessClient paperless;

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public List<Document> getAllDocuments(Long orderId) {
        requireOrder(orderId);
        return documentRepository.findActiveByOrderId(orderId);
    }

    @Transactional(readOnly = true)
    public Document getDocument(Long orderId, Long documentId) {
        return findActive(orderId, documentId);
    }

    // ----------------------------------------------------------------- writes

    public Document createDocument(DocumentRequestDTO dto, Long orderId) {
        Long linked = dto.getPaperlessId();
        if (linked != null) {
            requireExistingInPaperless(linked);
        }
        return states.create(orderId, dto, linked);
    }

    public Document updateDocument(Long orderId, Long documentId, DocumentUpdateDTO dto) {
        if (dto.getPaperlessId() != null) {
            requireExistingInPaperless(dto.getPaperlessId());
        }
        return states.patch(orderId, documentId, dto);
    }

    public Document unlinkFile(Long orderId, Long documentId) {
        return states.unlink(orderId, documentId);
    }

    public void deleteDocument(Long orderId, Long documentId) {
        states.delete(orderId, documentId);
    }

    /**
     * Reserve -> (checksum check) -> upload -> store task id. Returns right after
     * Paperless accepted the file; the result arrives later via the poller.
     */
    public Document uploadFile(Long orderId, Long documentId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Die Datei ist leer.");
        }
        if (file.getOriginalFilename() == null || file.getOriginalFilename().isBlank()) {
            throw new BadRequestException("Der Datei fehlt ein Dateiname.");
        }

        states.reserve(orderId, documentId);
        boolean done = false;
        try {
            Optional<Long> existing = paperless.findDocumentIdByChecksum(md5(file));
            Document result = existing.isPresent()
                    ? states.linkExisting(orderId, documentId, existing.get())
                    : states.attachTask(orderId, documentId,
                            paperless.upload(file.getResource(), contentTypeOf(file)));
            done = true;
            return result;
        } finally {
            if (!done) {
                revertQuietly(orderId, documentId);
            }
        }
    }

    // ------------------------------------------------------------------ files

    public PaperlessFile getFile(Long orderId, Long documentId) {
        return paperless.download(requireLinked(orderId, documentId));
    }

    public PaperlessFile getPreview(Long orderId, Long documentId) {
        return paperless.thumbnail(requireLinked(orderId, documentId));
    }

    // ---------------------------------------------------------------- helpers

    private Document findActive(Long orderId, Long documentId) {
        return documentRepository.findActive(orderId, documentId)
                .orElseThrow(() -> new NotFoundException("Dokument nicht gefunden."));
    }

    private long requireLinked(Long orderId, Long documentId) {
        Long paperlessId = findActive(orderId, documentId).getPaperlessId();
        if (paperlessId == null) {
            throw new NotFoundException("Zu diesem Dokument ist keine Datei hinterlegt.");
        }
        return paperlessId;
    }

    private void requireExistingInPaperless(long paperlessId) {
        if (!paperless.documentExists(paperlessId)) {
            throw new BadRequestException("Das Dokument mit der ID " + paperlessId + " existiert in Paperless nicht.");
        }
    }

    private static String md5(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return DigestUtils.md5DigestAsHex(in); // NOSONAR: MD5 is used for deduplication, not security
        } catch (IOException e) {
            throw new UncheckedIOException("Die hochgeladene Datei konnte nicht gelesen werden.", e);
        }
    }

    private static ByteArrayResource namedResource(MultipartFile file) {
        try {
            byte[] content = file.getBytes();
            return new ByteArrayResource(content) {
                @Override
                public String getFilename() {
                    return file.getOriginalFilename();
                }
            };
        } catch (IOException e) {
            throw new UncheckedIOException("Die hochgeladene Datei konnte nicht gelesen werden.", e);
        }
    }

    /** A failing revert must never hide the original error. */
    private void revertQuietly(Long orderId, Long documentId) {
        try {
            states.revertReservation(orderId, documentId);
        } catch (RuntimeException e) {
            log.error("Could not revert upload reservation of document {}/{}", orderId, documentId, e);
        }
    }

    @Transactional(readOnly = true)
    public void requireOrder(Long orderId) {
        if (!orderRepository.existsById(orderId)) {
            throw new NotFoundException("Bestellung nicht gefunden.");
        }
    }

    private static MediaType contentTypeOf(MultipartFile file) {
        String type = file.getContentType();
        if (type == null) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        try {
            return MediaType.parseMediaType(type);
        } catch (InvalidMediaTypeException e) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }
}
