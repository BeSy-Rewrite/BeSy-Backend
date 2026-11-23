package de.hs_esslingen.besy.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import de.hs_esslingen.besy.exceptions.BadRequestException;
import de.hs_esslingen.besy.exceptions.NotFoundException;
import de.hs_esslingen.besy.models.Order;
import de.hs_esslingen.besy.repositories.OrderRepository;

@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private OrderRepository orderRepository;
    @Spy
    private DocumentMapper documentMapper = new DocumentMapperImpl();

    @InjectMocks
    private DocumentService service;

    @Test
    void create_assignsNextIdPerOrder_underOrderLock() {
        when(orderRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(new Order()));
        when(documentRepository.findMaxId(7L)).thenReturn(Optional.of(3L));
        when(documentRepository.save(any(Document.class))).thenAnswer(i -> i.getArgument(0));

        Document created = service.createDocument(new DocumentRequestDTO(LocalDate.of(2026, 1, 2), "c", null), 7L);

        assertThat(created.getDocumentId()).isEqualTo(new DocumentId(7L, 4L));
        assertThat(created.getState()).isEqualTo(DocumentState.NONE);
        assertThat(created.getCreatedAt()).isNotNull();
    }

    @Test
    void create_startsAtOneForFirstDocument() {
        when(orderRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(new Order()));
        when(documentRepository.findMaxId(7L)).thenReturn(Optional.empty());
        when(documentRepository.save(any(Document.class))).thenAnswer(i -> i.getArgument(0));

        Document created = service.createDocument(new DocumentRequestDTO(null, "c", null), 7L);

        assertThat(created.getDocumentId().getId()).isEqualTo(1L);
    }

    @Test
    void create_throwsNotFound_whenOrderMissing() {
        when(orderRepository.findByIdForUpdate(7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createDocument(new DocumentRequestDTO(null, "c", null), 7L))
                .isInstanceOf(NotFoundException.class);
        verify(documentRepository, never()).save(any(Document.class));
    }

    @Test
    void create_rejectsPaperlessIdUntilPaperlessIsWired() {
        assertThatThrownBy(() -> service.createDocument(new DocumentRequestDTO(null, "c", 5L), 7L))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void delete_setsDeletedAt() {
        Document document = Document.builder().documentId(new DocumentId(7L, 1L)).comment("c").build();
        when(documentRepository.findActive(7L, 1L)).thenReturn(Optional.of(document));

        service.deleteDocument(7L, 1L);

        assertThat(document.getDeletedAt()).isNotNull();
        verify(documentRepository).save(document);
    }

    @Test
    void get_throwsNotFound_forDeletedOrUnknownDocument() {
        when(documentRepository.findActive(7L, 9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getDocument(7L, 9L)).isInstanceOf(NotFoundException.class);
    }
}
