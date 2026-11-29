package de.hs_esslingen.besy.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import de.hs_esslingen.besy.documents.paperless.PaperlessClient;
import de.hs_esslingen.besy.documents.paperless.PaperlessFile;
import de.hs_esslingen.besy.documents.paperless.PaperlessRejectedException;
import de.hs_esslingen.besy.documents.paperless.PaperlessUnavailableException;
import de.hs_esslingen.besy.exceptions.BadRequestException;
import de.hs_esslingen.besy.exceptions.NotFoundException;
import de.hs_esslingen.besy.repositories.OrderRepository;

@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private DocumentStateService states;
    @Mock
    private PaperlessClient paperless;

    @InjectMocks
    private DocumentService service;

    private static MockMultipartFile pdf() {
        return new MockMultipartFile("file", "rechnung.pdf", "application/pdf", "%PDF-1.4".getBytes());
    }

    // ------------------------------------------------------------------ upload

    @Test
    void upload_newFile_reservesThenUploadsThenAttachesTask() {
        Document attached = new Document();
        when(paperless.findDocumentIdByChecksum(anyString())).thenReturn(Optional.empty());
        when(paperless.upload(any(), any())).thenReturn("task-1");
        when(states.attachTask(7L, 1L, "task-1")).thenReturn(attached);

        assertThat(service.uploadFile(7L, 1L, pdf())).isSameAs(attached);

        InOrder order = inOrder(states, paperless);
        order.verify(states).reserve(7L, 1L);
        order.verify(paperless).findDocumentIdByChecksum(anyString());
        order.verify(paperless).upload(any(), any());
        order.verify(states).attachTask(7L, 1L, "task-1");
        verify(states, never()).revertReservation(7L, 1L);

        ArgumentCaptor<Resource> resource = ArgumentCaptor.forClass(Resource.class);
        verify(paperless).upload(resource.capture(), any());
        verify(paperless).upload(any(), eq(MediaType.APPLICATION_PDF));
        assertThat(resource.getValue().getFilename()).isEqualTo("rechnung.pdf");
        try {
            assertThat(resource.getValue().getInputStream().readAllBytes()).isEqualTo("%PDF-1.4".getBytes());
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void upload_fileAlreadyInPaperless_linksWithoutUploading() {
        Document linked = new Document();
        when(paperless.findDocumentIdByChecksum(anyString())).thenReturn(Optional.of(56L));
        when(states.linkExisting(7L, 1L, 56L)).thenReturn(linked);

        assertThat(service.uploadFile(7L, 1L, pdf())).isSameAs(linked);

        verify(paperless, never()).upload(any(), any());
        verify(states, never()).revertReservation(7L, 1L);
    }

    @Test
    void upload_rejectedByPaperless_revertsReservationAndRethrows() {
        when(paperless.findDocumentIdByChecksum(anyString())).thenReturn(Optional.empty());
        when(paperless.upload(any(), any()))
                .thenThrow(new PaperlessRejectedException(DocumentErrorCode.UNSUPPORTED_TYPE, "not supported"));

        assertThatThrownBy(() -> service.uploadFile(7L, 1L, pdf()))
                .isInstanceOf(PaperlessRejectedException.class);

        verify(states).revertReservation(7L, 1L);
    }

    @Test
    void upload_paperlessDown_revertsReservationAndRethrows() {
        when(paperless.findDocumentIdByChecksum(anyString())).thenThrow(new PaperlessUnavailableException());

        assertThatThrownBy(() -> service.uploadFile(7L, 1L, pdf()))
                .isInstanceOf(PaperlessUnavailableException.class);

        verify(states).revertReservation(7L, 1L);
    }

    @Test
    void upload_failingRevert_doesNotHideTheOriginalError() {
        when(paperless.findDocumentIdByChecksum(anyString())).thenThrow(new PaperlessUnavailableException());
        org.mockito.Mockito.doThrow(new IllegalStateException("db down")).when(states).revertReservation(7L, 1L);

        assertThatThrownBy(() -> service.uploadFile(7L, 1L, pdf()))
                .isInstanceOf(PaperlessUnavailableException.class);
    }

    @Test
    void upload_emptyFile_isRejectedBeforeAnythingHappens() {
        MockMultipartFile empty = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[0]);

        assertThatThrownBy(() -> service.uploadFile(7L, 1L, empty)).isInstanceOf(BadRequestException.class);

        verifyNoInteractions(states, paperless);
    }

    @Test
    void upload_withoutFilename_isRejectedBeforeAnythingHappens() {
        MockMultipartFile nameless = new MockMultipartFile("file", "", "application/pdf", "x".getBytes());

        assertThatThrownBy(() -> service.uploadFile(7L, 1L, nameless)).isInstanceOf(BadRequestException.class);

        verifyNoInteractions(states, paperless);
    }

    // ------------------------------------------------------------ create/update

    @Test
    void create_withoutPaperlessId_neverAsksPaperless() {
        DocumentRequestDTO dto = new DocumentRequestDTO(null, "c", null);

        service.createDocument(dto, 7L);

        verifyNoInteractions(paperless);
        verify(states).create(7L, dto, null);
    }

    @Test
    void create_withKnownPaperlessId_linksDocument() {
        DocumentRequestDTO dto = new DocumentRequestDTO(null, "c", 5L);
        when(paperless.documentExists(5L)).thenReturn(true);

        service.createDocument(dto, 7L);

        verify(states).create(7L, dto, 5L);
    }

    @Test
    void create_withUnknownPaperlessId_isBadRequest() {
        when(paperless.documentExists(5L)).thenReturn(false);

        assertThatThrownBy(() -> service.createDocument(new DocumentRequestDTO(null, "c", 5L), 7L))
                .isInstanceOf(BadRequestException.class);

        verifyNoInteractions(states);
    }

    @Test
    void update_withUnknownPaperlessId_isBadRequest() {
        when(paperless.documentExists(5L)).thenReturn(false);

        assertThatThrownBy(() -> service.updateDocument(7L, 1L, new DocumentUpdateDTO(null, null, 5L)))
                .isInstanceOf(BadRequestException.class);

        verifyNoInteractions(states);
    }

    // ------------------------------------------------------------------- files

    @Test
    void getFile_withoutLink_isNotFound() {
        when(documentRepository.findActive(7L, 1L)).thenReturn(Optional.of(linked(null)));

        assertThatThrownBy(() -> service.getFile(7L, 1L)).isInstanceOf(NotFoundException.class);

        verifyNoInteractions(paperless);
    }

    @Test
    void getFileAndPreview_useTheLinkedPaperlessDocument() {
        PaperlessFile file = new PaperlessFile(new byte[] { 1 }, MediaType.APPLICATION_PDF, "a.pdf");
        PaperlessFile thumb = new PaperlessFile(new byte[] { 2 }, MediaType.parseMediaType("image/webp"), null);
        when(documentRepository.findActive(7L, 1L)).thenReturn(Optional.of(linked(42L)));
        when(paperless.download(42L)).thenReturn(file);
        when(paperless.thumbnail(42L)).thenReturn(thumb);

        assertThat(service.getFile(7L, 1L)).isSameAs(file);
        assertThat(service.getPreview(7L, 1L)).isSameAs(thumb);
    }

    private static Document linked(Long paperlessId) {
        return Document.builder()
                .documentId(new DocumentId(7L, 1L))
                .comment("c")
                .createdAt(OffsetDateTime.now())
                .paperlessId(paperlessId)
                .build();
    }
}
