package de.hs_esslingen.besy.services;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.hs_esslingen.besy.dtos.request.QuotationRequestDTO;
import de.hs_esslingen.besy.dtos.response.QuotationResponseDTO;
import de.hs_esslingen.besy.exceptions.NotFoundException;
import de.hs_esslingen.besy.mappers.request.QuotationRequestMapper;
import de.hs_esslingen.besy.mappers.response.QuotationResponseMapper;
import de.hs_esslingen.besy.models.Order;
import de.hs_esslingen.besy.models.Quotation;
import de.hs_esslingen.besy.models.QuotationId;
import de.hs_esslingen.besy.repositories.OrderRepository;
import de.hs_esslingen.besy.repositories.QuotationRepository;
import lombok.AllArgsConstructor;

@Service
@AllArgsConstructor
@Transactional
public class QuotationService {

    private final QuotationRepository quotationRepository;
    private final OrderRepository orderRepository;
    private final QuotationRequestMapper quotationRequestMapper;
    private final QuotationResponseMapper quotationResponseMapper;

    public ResponseEntity<List<QuotationResponseDTO>> getQuotationsOfOrder(Long orderId) {
        List<Quotation> quotations = quotationRepository.findByOrderId(orderId);
        List<QuotationResponseDTO> quotationResponseDTOS = quotationResponseMapper.toDto(quotations);
        return ResponseEntity.ok(quotationResponseDTOS);
    }

    public List<Quotation> createQuotations(Long orderId, List<QuotationRequestDTO> dtos) {
        List<Quotation> quotations = quotationRequestMapper.toEntity(dtos);
        Order order = orderRepository.getReferenceById(orderId);

        // Server-side id generation
        int maxIndex = quotationRepository.findByOrderId(orderId).stream()
                .map(Quotation::getIndex)
                .filter(Objects::nonNull)
                .mapToInt(Short::intValue)
                .max()
                .orElse(0);
        AtomicInteger indexCounter = new AtomicInteger(maxIndex);

        quotations.forEach(quotation -> {
            QuotationId quotationId = new QuotationId(orderId, (short) indexCounter.incrementAndGet());

            quotation.setId(quotationId);
            quotation.setOrder(order);
        });
        return quotationRepository.saveAll(quotations);
    }

    public void deleteQuotation(Long orderId, Short index) {
        quotationRepository.deleteById(new QuotationId(orderId, index));
    }

    public boolean existsQuotation(Long orderId, Short index) {
        return quotationRepository.existsById(new QuotationId(orderId, index));
    }

    public Quotation updateQuotation(Long orderId, Short index, QuotationRequestDTO dto) {
        QuotationId quotationId = new QuotationId(orderId, index);
        Quotation quotation = quotationRepository.findById(quotationId)
                .orElseThrow(() -> new NotFoundException("Quotation not found"));

        quotationRequestMapper.partialUpdate(quotation, dto);
        if (!quotation.isHasQuote()) {
            quotation.setQuoteDate(null);
            quotation.setPrice(null);
        }
        return quotationRepository.save(quotation);
    }
}
