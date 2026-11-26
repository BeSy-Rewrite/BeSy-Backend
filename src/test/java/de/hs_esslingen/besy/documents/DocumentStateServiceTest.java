package de.hs_esslingen.besy.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import de.hs_esslingen.besy.exceptions.ConflictException;
import de.hs_esslingen.besy.exceptions.NotFoundException;
import de.hs_esslingen.besy.models.Order;
import de.hs_esslingen.besy.repositories.OrderRepository;

@ExtendWith(MockitoExtension.class)
class DocumentStateServiceTest {

    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private OrderRepository orderRepository;
    @Spy
    private DocumentMapper documentMapper = new DocumentMapperImpl();
    @Mock
    private DocumentEventPublisher events;

    @InjectMocks
    private DocumentStateService service;

    private static Document document(DocumentState state, Long paperlessId, String taskId) {
        return Document.builder()
                .documentId(new DocumentId(7L, 1L))
                .comment("c")
                .createdAt(OffsetDateTime.now())
                .state(state)
                .paperlessId(paperlessId)
                .paperlessTaskId(taskId)
                .version(0L)
                .build();
    }

    private Document stubActive(Document document) {
        when(documentRepository.findActive(7L, 1L)).thenReturn(Optional.of(document));
        return document;
    }

    private void stubSave() {
        when(documentRepository.saveAndFlush(any(Document.class))).thenAnswer(i -> i.getArgument(0));
    }

    // ------------------------------------------------------------------ create

    @Test
    void create_assignsNextIdPerOrder_underOrderLock() {
        when(orderRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(new Order()));
        when(documentRepository.findMaxId(7L)).thenReturn(Optional.of(3L));
        stubSave();

        Document created = service.create(7L, new DocumentRequestDTO(LocalDate.of(2026, 1, 2), "c", null), null);

        assertThat(created.getDocumentId()).isEqualTo(new DocumentId(7L, 4L));
        assertThat(created.getState()).isEqualTo(DocumentState.NONE);
        assertThat(created.getCreatedAt()).isNotNull();
    }

    @Test
    void create_startsAtOne_andLinkedPaperlessIdMakesItCompleted() {
        when(orderRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(new Order()));
        when(documentRepository.findMaxId(7L)).thenReturn(Optional.empty());
        stubSave();

        Document created = service.create(7L, new DocumentRequestDTO(null, "c", 55L), 55L);

        assertThat(created.getDocumentId().getId()).isEqualTo(1L);
        assertThat(created.getPaperlessId()).isEqualTo(55L);
        assertThat(created.getState()).isEqualTo(DocumentState.COMPLETED);
    }

    @Test
    void create_throwsNotFound_whenOrderMissing() {
        when(orderRepository.findByIdForUpdate(7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(7L, new DocumentRequestDTO(null, "c", null), null))
                .isInstanceOf(NotFoundException.class);
        verify(documentRepository, never()).saveAndFlush(any(Document.class));
    }

    // ------------------------------------------------------------------- patch

    @Test
    void patch_withLink_setsPaperlessIdAndCompletes_andClearsError() {
        Document doc = stubActive(document(DocumentState.FAILED, null, null));
        doc.setErrorCode(DocumentErrorCode.UNKNOWN);
        stubSave();

        service.patch(7L, 1L, new DocumentUpdateDTO(null, "neu", 99L));

        assertThat(doc.getComment()).isEqualTo("neu");
        assertThat(doc.getPaperlessId()).isEqualTo(99L);
        assertThat(doc.getState()).isEqualTo(DocumentState.COMPLETED);
        assertThat(doc.getErrorCode()).isNull();
    }

    @Test
    void patch_withLink_whileProcessing_isConflict() {
        stubActive(document(DocumentState.PROCESSING, null, "t"));

        assertThatThrownBy(() -> service.patch(7L, 1L, new DocumentUpdateDTO(null, null, 99L)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void patch_metadataOnly_isAllowedWhileProcessing() {
        Document doc = stubActive(document(DocumentState.PROCESSING, null, "t"));
        stubSave();

        service.patch(7L, 1L, new DocumentUpdateDTO(null, "neu", null));

        assertThat(doc.getComment()).isEqualTo("neu");
        assertThat(doc.getState()).isEqualTo(DocumentState.PROCESSING);
    }

    // ------------------------------------------------------------ unlink/delete

    @Test
    void unlink_clearsLinkAndError() {
        Document doc = stubActive(document(DocumentState.FAILED, 5L, null));
        doc.setErrorCode(DocumentErrorCode.UNREADABLE);
        stubSave();

        service.unlink(7L, 1L);

        assertThat(doc.getPaperlessId()).isNull();
        assertThat(doc.getState()).isEqualTo(DocumentState.NONE);
        assertThat(doc.getErrorCode()).isNull();
    }

    @Test
    void unlink_whileProcessing_isConflict() {
        stubActive(document(DocumentState.PROCESSING, 5L, "t"));

        assertThatThrownBy(() -> service.unlink(7L, 1L)).isInstanceOf(ConflictException.class);
    }

    @Test
    void delete_setsDeletedAt() {
        Document doc = stubActive(document(DocumentState.NONE, null, null));
        stubSave();

        service.delete(7L, 1L);

        assertThat(doc.getDeletedAt()).isNotNull();
    }

    // ------------------------------------------------------------- upload flow

    @Test
    void reserve_setsProcessing_andResetsPreviousError() {
        Document doc = stubActive(document(DocumentState.FAILED, 5L, null));
        doc.setErrorCode(DocumentErrorCode.UNREADABLE);
        doc.setResultMessage("alt");
        stubSave();

        service.reserve(7L, 1L);

        assertThat(doc.getState()).isEqualTo(DocumentState.PROCESSING);
        assertThat(doc.getErrorCode()).isNull();
        assertThat(doc.getResultMessage()).isNull();
        assertThat(doc.getUploadStartedAt()).isNotNull();
        assertThat(doc.getPaperlessId()).isEqualTo(5L);
    }

    @Test
    void reserve_whileProcessing_isConflict() {
        stubActive(document(DocumentState.PROCESSING, null, null));

        assertThatThrownBy(() -> service.reserve(7L, 1L)).isInstanceOf(ConflictException.class);
    }

    @Test
    void attachTask_storesTaskAndSchedulesFirstPoll() {
        Document doc = stubActive(document(DocumentState.PROCESSING, null, null));
        stubSave();

        service.attachTask(7L, 1L, "task-1");

        assertThat(doc.getPaperlessTaskId()).isEqualTo("task-1");
        assertThat(doc.getNextPollAt()).isAfter(OffsetDateTime.now());
    }

    @Test
    void attachTask_whenNotReservedAnymore_isConflict() {
        stubActive(document(DocumentState.NONE, null, null));

        assertThatThrownBy(() -> service.attachTask(7L, 1L, "task-1")).isInstanceOf(ConflictException.class);
    }

    @Test
    void linkExisting_completesWithoutTask() {
        Document doc = stubActive(document(DocumentState.PROCESSING, null, null));
        stubSave();

        service.linkExisting(7L, 1L, 56L);

        assertThat(doc.getPaperlessId()).isEqualTo(56L);
        assertThat(doc.getState()).isEqualTo(DocumentState.COMPLETED);
    }

    @Test
    void revertReservation_restoresPreviousStateFromLink() {
        Document linked = stubActive(document(DocumentState.PROCESSING, 5L, null));
        stubSave();

        service.revertReservation(7L, 1L);

        assertThat(linked.getState()).isEqualTo(DocumentState.COMPLETED);
    }

    @Test
    void revertReservation_withoutLink_goesBackToNone() {
        Document doc = stubActive(document(DocumentState.PROCESSING, null, null));
        stubSave();

        service.revertReservation(7L, 1L);

        assertThat(doc.getState()).isEqualTo(DocumentState.NONE);
    }

    @Test
    void revertReservation_isNoOp_onceATaskIsAttached() {
        Document doc = stubActive(document(DocumentState.PROCESSING, null, "task-1"));

        service.revertReservation(7L, 1L);

        assertThat(doc.getState()).isEqualTo(DocumentState.PROCESSING);
        verify(documentRepository, never()).saveAndFlush(any(Document.class));
    }

    // ----------------------------------------------------------------- results

    @Test
    void complete_appliesOnlyForMatchingTask() {
        Document doc = stubActive(document(DocumentState.PROCESSING, null, "task-1"));
        stubSave();

        assertThat(service.complete(7L, 1L, "other-task", 60L)).isEmpty();
        assertThat(doc.getState()).isEqualTo(DocumentState.PROCESSING);

        assertThat(service.complete(7L, 1L, "task-1", 60L)).isPresent();
        assertThat(doc.getPaperlessId()).isEqualTo(60L);
        assertThat(doc.getState()).isEqualTo(DocumentState.COMPLETED);
        assertThat(doc.getPaperlessTaskId()).isNull();
    }

    @Test
    void complete_ignoresDeletedOrUnknownDocument() {
        when(documentRepository.findActive(7L, 1L)).thenReturn(Optional.empty());

        assertThat(service.complete(7L, 1L, "task-1", 60L)).isEmpty();
    }

    @Test
    void fail_keepsExistingLink_andStoresErrorWithRawMessage() {
        Document doc = stubActive(document(DocumentState.PROCESSING, 5L, "task-1"));
        stubSave();

        service.fail(7L, 1L, "task-1", DocumentErrorCode.UNREADABLE, "InputFileError:");

        assertThat(doc.getState()).isEqualTo(DocumentState.FAILED);
        assertThat(doc.getErrorCode()).isEqualTo(DocumentErrorCode.UNREADABLE);
        assertThat(doc.getResultMessage()).isEqualTo("InputFileError:");
        assertThat(doc.getPaperlessId()).isEqualTo(5L);
        assertThat(doc.getPaperlessTaskId()).isNull();
    }

    @Test
    void reserve_publishesChange() {
        Document doc = stubActive(document(DocumentState.NONE, null, null));
        stubSave();

        service.reserve(7L, 1L);

        verify(events).changed(doc);
    }

    @Test
    void delete_publishesDeletion_notChange() {
        Document doc = stubActive(document(DocumentState.NONE, null, null));
        stubSave();

        service.delete(7L, 1L);

        verify(events).deleted(doc);
        verify(events, never()).changed(any(Document.class));
    }
}
