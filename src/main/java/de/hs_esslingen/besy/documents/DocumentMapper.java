package de.hs_esslingen.besy.documents;

import java.util.List;

import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.mapstruct.ReportingPolicy;

@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE, componentModel = MappingConstants.ComponentModel.SPRING)
public interface DocumentMapper {

    @Mapping(source = "documentId.orderId", target = "orderId")
    @Mapping(source = "documentId.id", target = "id")
    DocumentResponseDTO toDto(Document document);

    @Mapping(source = "documentId.orderId", target = "orderId")
    @Mapping(source = "documentId.id", target = "id")
    List<DocumentResponseDTO> toDto(List<Document> documents);

    @Mapping(target = "paperlessId", ignore = true)
    Document toEntity(DocumentRequestDTO documentRequestDTO);

    @Mapping(target = "paperlessId", ignore = true)
    List<Document> toEntity(List<DocumentRequestDTO> documentRequestDTOs);

    @Named("partialUpdate")
    @Mapping(target = "paperlessId", ignore = true)
    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    void partialUpdate(@MappingTarget Document entity, DocumentUpdateDTO dto);
}
