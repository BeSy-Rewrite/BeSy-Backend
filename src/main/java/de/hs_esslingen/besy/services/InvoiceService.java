package de.hs_esslingen.besy.services;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import de.hs_esslingen.besy.dtos.request.InvoiceRequestDTO;
import de.hs_esslingen.besy.dtos.response.InvoiceResponseDTO;
import de.hs_esslingen.besy.exceptions.EntityAlreadyExistsException;
import de.hs_esslingen.besy.mappers.request.InvoiceRequestMapper;
import de.hs_esslingen.besy.mappers.response.InvoiceResponseMapper;
import de.hs_esslingen.besy.models.Invoice;
import de.hs_esslingen.besy.repositories.InvoiceRepository;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@AllArgsConstructor
public class InvoiceService {

    private final InvoiceRepository invoiceRepository;
    private final InvoiceResponseMapper invoiceResponseMapper;
    private final InvoiceRequestMapper invoiceRequestMapper;

    public ResponseEntity<List<InvoiceResponseDTO>> getAllInvoices(Long orderId) {
        List<Invoice> invoices = invoiceRepository.findAllByOrderIdAndDeletedAtIsNull(orderId);
        List<InvoiceResponseDTO> invoiceResponseDTOS = invoiceResponseMapper.toDto(invoices);
        return ResponseEntity.ok(invoiceResponseDTOS);
    }

    public ResponseEntity<InvoiceResponseDTO> createInvoice(InvoiceRequestDTO invoiceDTO, Long orderId) {
        if (invoiceRepository.existsByIdAndDeletedAtIsNull(invoiceDTO.getId())) {
            throw new EntityAlreadyExistsException("Invoice with id " + invoiceDTO.getId() + " already exists.");
        }
        Invoice invoice = invoiceRequestMapper.toEntity(invoiceDTO);
        invoice.setOrderId(orderId);
        invoice.setCreatedDate(OffsetDateTime.now());
        if (invoiceRepository.existsByIdAndDeletedAtIsNotNull(invoiceDTO.getId())) {
            log.warn("Deleted invoice with id {} already existed and will be overridden.", invoiceDTO.getId());
        }
        Invoice savedInvoice = invoiceRepository.save(invoice);
        return ResponseEntity.ok(invoiceResponseMapper.toDto(savedInvoice));
    }

    public boolean existsInvoiceById(String id) {
        return invoiceRepository.existsByIdAndDeletedAtIsNull(id);
    }

    public void deleteInvoice(String id) {
        Invoice invoice = invoiceRepository.findById(id).orElseThrow();
        invoice.setDeletedAt(OffsetDateTime.now());
        invoiceRepository.save(invoice);
    }
}
