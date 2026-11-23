package de.hs_esslingen.besy.documents;

import java.util.List;

import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.mapstruct.ReportingPolicy;

@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE, componentModel = MappingConstants.ComponentModel.SPRING)
public interface DocumentMapper {

    @Mapping(source = "documentId.orderId", target = "orderId")
    @Mapping(source = "documentId.id", target = "id")
    DocumentResponseDTO toDto(Document document);

    List<DocumentResponseDTO> toDto(List<Document> documents);

    /**
     * Only maps date and comment. ID, state and paperlessId are set by the service.
     */
    @Mapping(target = "paperlessId", ignore = true)
    Document toEntity(DocumentRequestDTO dto);

    /**
     * {@code paperlessId} is intentionally not mapped, as linking runs through the
     * service (validation against Paperless).
     */
    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "paperlessId", ignore = true)
    void partialUpdate(@MappingTarget Document entity, DocumentUpdateDTO dto);
}
