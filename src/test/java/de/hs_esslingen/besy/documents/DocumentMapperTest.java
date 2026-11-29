package de.hs_esslingen.besy.documents;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;

class DocumentMapperTest {

    private final DocumentMapper mapper = new DocumentMapperImpl();

    @Test
    void toDto_mapsCompositeKeyAndStatusFields() {
        Document document = Document.builder()
                .documentId(new DocumentId(7L, 3L))
                .documentDate(LocalDate.of(2026, 1, 2))
                .comment("Rechnung")
                .createdAt(OffsetDateTime.now())
                .paperlessId(42L)
                .state(DocumentState.FAILED)
                .errorCode(DocumentErrorCode.ENCRYPTED)
                .resultMessage("password")
                .version(5L)
                .build();

        DocumentResponseDTO dto = mapper.toDto(document);

        assertThat(dto.getOrderId()).isEqualTo(7L);
        assertThat(dto.getId()).isEqualTo(3L);
        assertThat(dto.getPaperlessId()).isEqualTo(42L);
        assertThat(dto.getState()).isEqualTo(DocumentState.FAILED);
        assertThat(dto.getErrorCode()).isEqualTo(DocumentErrorCode.ENCRYPTED);
        assertThat(dto.getResultMessage()).isEqualTo("password");
        assertThat(dto.getVersion()).isEqualTo(5L);
    }

    @Test
    void toEntity_ignoresPaperlessId_andDefaultsToStateNone() {
        Document entity = mapper.toEntity(new DocumentRequestDTO(LocalDate.of(2026, 1, 2), "c", 99L));

        assertThat(entity.getComment()).isEqualTo("c");
        assertThat(entity.getPaperlessId()).isNull();
        assertThat(entity.getState()).isEqualTo(DocumentState.NONE);
    }

    @Test
    void partialUpdate_ignoresNullsAndPaperlessId() {
        Document entity = Document.builder()
                .documentDate(LocalDate.of(2026, 1, 2))
                .comment("alt")
                .paperlessId(1L)
                .build();

        mapper.partialUpdate(entity, new DocumentUpdateDTO(null, "neu", 99L));

        assertThat(entity.getComment()).isEqualTo("neu");
        assertThat(entity.getDocumentDate()).isEqualTo(LocalDate.of(2026, 1, 2));
        assertThat(entity.getPaperlessId()).isEqualTo(1L);
    }
}
