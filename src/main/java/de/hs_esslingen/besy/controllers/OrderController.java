package de.hs_esslingen.besy.controllers;

import java.beans.PropertyDescriptor;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.hc.core5.http.ParseException;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import de.hs_esslingen.besy.dtos.request.ApprovalRequestDTO;
import de.hs_esslingen.besy.dtos.request.InvoiceRequestDTO;
import de.hs_esslingen.besy.dtos.request.ItemRequestDTO;
import de.hs_esslingen.besy.dtos.request.OrderRequestDTO;
import de.hs_esslingen.besy.dtos.request.QuotationRequestDTO;
import de.hs_esslingen.besy.dtos.response.ApprovalResponseDTO;
import de.hs_esslingen.besy.dtos.response.InvoiceResponseDTO;
import de.hs_esslingen.besy.dtos.response.ItemResponseDTO;
import de.hs_esslingen.besy.dtos.response.OrderResponseDTO;
import de.hs_esslingen.besy.dtos.response.OrderStatusHistoryResponseDTO;
import de.hs_esslingen.besy.dtos.response.QuotationResponseDTO;
import de.hs_esslingen.besy.enums.OrderStatus;
import de.hs_esslingen.besy.exceptions.BadRequestException;
import de.hs_esslingen.besy.exceptions.EntityAlreadyExistsException;
import de.hs_esslingen.besy.exceptions.NotFoundException;
import de.hs_esslingen.besy.mappers.response.OrderResponseMapper;
import de.hs_esslingen.besy.models.Order;
import de.hs_esslingen.besy.pdf.OrderPDFService;
import de.hs_esslingen.besy.services.ApprovalService;
import de.hs_esslingen.besy.services.CostCenterService;
import de.hs_esslingen.besy.services.InvoiceService;
import de.hs_esslingen.besy.services.ItemService;
import de.hs_esslingen.besy.services.OrderService;
import de.hs_esslingen.besy.services.PaperlessService;
import de.hs_esslingen.besy.services.QuotationService;
import lombok.AllArgsConstructor;

@RestController
@AllArgsConstructor
@RequestMapping("${api.prefix}/orders")
public class OrderController {
    private final OrderService orderService;
    private final ItemService itemService;
    private final QuotationService quotationService;
    private final OrderPDFService orderPDFService;
    private final PaperlessService paperlessService;
    private final InvoiceService invoiceService;
    private final ApprovalService approvalService;
    private final CostCenterService costCenterService;
    private final OrderResponseMapper orderResponseMapper;

    @GetMapping
    public Page<OrderResponseDTO> getAllOrders(
            @RequestParam(name = "primaryCostCenters", required = false) List<String> primaryCostCenterIds,
            @RequestParam(name = "bookingYears", required = false) List<String> bookingYears,
            @RequestParam(name = "createdAfter", required = false) OffsetDateTime createdAfter,
            @RequestParam(name = "createdBefore", required = false) OffsetDateTime createdBefore,
            @RequestParam(name = "ownerIds", required = false) List<Integer> ownerIds,
            @RequestParam(name = "statuses", required = false) List<OrderStatus> statuses,
            @RequestParam(name = "quotePriceMin", required = false) BigDecimal quotePriceMin,
            @RequestParam(name = "quotePriceMax", required = false) BigDecimal quotePriceMax,
            @RequestParam(name = "deliveryPersonIds", required = false) List<Long> deliveryPersonIds,
            @RequestParam(name = "invoicePersonIds", required = false) List<Long> invoicePersonIds,
            @RequestParam(name = "queriesPersonIds", required = false) List<Long> queriesPersonIds,
            @RequestParam(name = "customerIds", required = false) List<String> customerIds,
            @RequestParam(name = "supplierIds", required = false) List<Integer> supplierIds,
            @RequestParam(name = "secondaryCostCenters", required = false) List<String> secondaryCostCenterIds,
            @RequestParam(name = "lastUpdatedTimeAfter", required = false) OffsetDateTime lastUpdatedTimeAfter,
            @RequestParam(name = "lastUpdatedTimeBefore", required = false) OffsetDateTime lastUpdatedTimeBefore,
            @RequestParam(name = "autoIndexGTE", required = false) Short autoIndexGTE,
            @RequestParam(name = "autoIndexLTE", required = false) Short autoIndexLTE,
            @RequestParam(name = "searchTerm", required = false) String searchTerm,
            @PageableDefault(size = 10, sort = "createdDate", direction = Sort.Direction.DESC) Pageable pageable,
            @AuthenticationPrincipal Jwt jwt) {
        return orderService.getAllOrders(
                primaryCostCenterIds,
                bookingYears,
                createdAfter,
                createdBefore,
                ownerIds,
                statuses,
                quotePriceMin,
                quotePriceMax,
                deliveryPersonIds,
                invoicePersonIds,
                queriesPersonIds,
                customerIds,
                supplierIds,
                secondaryCostCenterIds,
                lastUpdatedTimeAfter,
                lastUpdatedTimeBefore,
                autoIndexGTE,
                autoIndexLTE,
                searchTerm,
                pageable,
                jwt);
    }

    @PostMapping
    public ResponseEntity<OrderResponseDTO> createOrder(@RequestBody OrderRequestDTO orderRequestDTO,
            @AuthenticationPrincipal Jwt jwt) {
        Order createdOrder = orderService.createOrder(orderRequestDTO, jwt);
        OrderResponseDTO dto = orderResponseMapper.toDto(createdOrder);
        return ResponseEntity.ok(dto);
    }

    @GetMapping("{order-id}")
    public ResponseEntity<OrderResponseDTO> getOrder(@PathVariable("order-id") Long id) {
        if (!orderService.existsOrderById(id))
            throw new NotFoundException("Bestellung nicht gefunden.");

        Order order = orderService.getOrderById(id)
                .orElseThrow(() -> new NotFoundException("Bestellung mit id " + id + " nicht gefunden."));
        OrderResponseDTO dto = orderResponseMapper.toDto(order);
        return ResponseEntity.ok(dto);
    }

    @PatchMapping("{order-id}")
    public ResponseEntity<OrderResponseDTO> updateOrder(
            @PathVariable("order-id") Long id,
            @RequestBody OrderRequestDTO dto) {
        if (!orderService.existsOrderById(id))
            throw new NotFoundException("Bestellung nicht gefunden.");
        if (!orderService.isOrderStatusEqual(id, OrderStatus.IN_PROGRESS) && hasNonCommentUpdates(dto))
            throw new BadRequestException("Bestellstatus befindet sich nicht in Bearbeitung!");
        return ResponseEntity.ok(orderResponseMapper.toDto(orderService.updateOrder(dto, id)));
    }

    private boolean hasNonCommentUpdates(OrderRequestDTO dto) {
        if (dto == null)
            return false;

        BeanWrapper beanWrapper = new BeanWrapperImpl(dto);
        for (PropertyDescriptor propertyDescriptor : beanWrapper.getPropertyDescriptors()) {
            String propertyName = propertyDescriptor.getName();
            if ("class".equals(propertyName) || "comment".equals(propertyName))
                continue;

            if (beanWrapper.getPropertyValue(propertyName) != null)
                return true;
        }

        return false;
    }

    @DeleteMapping("{order-id}")
    public ResponseEntity<String> deleteOrder(@PathVariable("order-id") Long id) {
        if (!orderService.existsOrderById(id))
            throw new NotFoundException("Bestellung nicht gefunden.");
        if (!orderService.isOrderStatusEqual(id, orderService.getStatusesAllowingTransitionTo(OrderStatus.DELETED)))
            throw new BadRequestException("Bestellstatus befindet sich nicht in gültigem Bestellstatus!");
        return orderService.deleteOrderById(id);
    }

    @GetMapping("{order-id}/items")
    public ResponseEntity<List<ItemResponseDTO>> getItemsOfOrder(@PathVariable("order-id") Long id) {
        if (!orderService.existsOrderById(id))
            throw new NotFoundException("Bestellung nicht gefunden.");
        return itemService.getItemsOfOrder(id);
    }

    @PostMapping("{order-id}/items")
    public ResponseEntity<List<ItemResponseDTO>> createItemsOfOrder(
            @PathVariable("order-id") Long id,
            @RequestBody List<ItemRequestDTO> dtos) {
        if (!orderService.existsOrderById(id))
            throw new NotFoundException("Bestellung nicht gefunden.");
        if (!orderService.isOrderStatusEqual(id, OrderStatus.IN_PROGRESS))
            throw new BadRequestException("Bestellstatus befindet sich nicht in Bearbeitung!");
        return itemService.createItemsOfOrder(id, dtos);
    }

    @PatchMapping("{order-id}/items/{item-id}")
    public ResponseEntity<ItemResponseDTO> updateItemOfOrder(
            @PathVariable("order-id") Long orderId,
            @PathVariable("item-id") Integer itemId,
            @RequestBody ItemRequestDTO dto) {
        if (!orderService.existsOrderById(orderId))
            throw new NotFoundException("Bestellung nicht gefunden.");
        if (!itemService.existsItemOfOrder(orderId, itemId))
            throw new NotFoundException("Artikel nicht gefunden.");
        if (!orderService.isOrderStatusEqual(orderId, OrderStatus.IN_PROGRESS))
            throw new BadRequestException("Bestellstatus befindet sich nicht in Bearbeitung!");
        return itemService.updateItemOfOrder(orderId, itemId, dto);
    }

    @DeleteMapping("{order-id}/items/{item-id}")
    public ResponseEntity<String> deleteItemOfOrder(
            @PathVariable("order-id") Long orderId,
            @PathVariable("item-id") Integer itemId) {
        if (!orderService.existsOrderById(orderId))
            throw new NotFoundException("Bestellung nicht gefunden.");
        if (!itemService.existsItemOfOrder(orderId, itemId))
            return ResponseEntity.noContent().build();
        if (!orderService.isOrderStatusEqual(orderId, OrderStatus.IN_PROGRESS))
            throw new BadRequestException("Bestellstatus befindet sich nicht in Bearbeitung!");
        return itemService.deleteItemOfOrder(orderId, itemId);
    }

    @GetMapping("{order-id}/invoices")
    public ResponseEntity<List<InvoiceResponseDTO>> getInvoicesOfOrder(@PathVariable("order-id") Long orderId) {
        if (!orderService.existsOrderById(orderId))
            throw new NotFoundException("Bestellung nicht gefunden.");
        return invoiceService.getAllInvoices(orderId);
    }

    @PostMapping("{order-id}/invoices")
    public ResponseEntity<InvoiceResponseDTO> createInvoice(
            @PathVariable("order-id") Long orderId,
            @RequestBody InvoiceRequestDTO dto) {
        if (!orderService.existsOrderById(orderId))
            throw new NotFoundException("Bestellung nicht gefunden.");
        if (invoiceService.existsInvoiceById(dto.getId()))
            throw new EntityAlreadyExistsException("Rechnung existiert bereits.");
        if (!costCenterService.existsById(dto.getCostCenterId()))
            throw new NotFoundException("Kostenstelle nicht gefunden.");
        return this.invoiceService.createInvoice(dto, orderId);
    }

    @DeleteMapping("{order-id}/invoices/{invoice-id}")
    public ResponseEntity<String> deleteInvoice(
            @PathVariable("order-id") Long orderId,
            @PathVariable("invoice-id") String invoiceId) {
        if (!orderService.existsOrderById(orderId))
            throw new NotFoundException("Bestellung nicht gefunden.");
        if (!invoiceService.existsInvoiceById(invoiceId))
            return ResponseEntity.noContent().build();
        this.invoiceService.deleteInvoice(invoiceId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("{order-id}/quotations")
    public ResponseEntity<List<QuotationResponseDTO>> getQuotationsOfOrder(@PathVariable("order-id") Long id) {
        if (!orderService.existsOrderById(id))
            throw new NotFoundException("Bestellung nicht gefunden.");
        return quotationService.getQuotationsOfOrder(id);
    }

    @DeleteMapping("{order-id}/quotations/{quotation-id}")
    public ResponseEntity<String> deleteQuotationsOfOrder(
            @PathVariable("order-id") Long orderId,
            @PathVariable("quotation-id") Short quotationId) {
        if (!orderService.existsOrderById(orderId))
            throw new NotFoundException("Bestellung nicht gefunden.");
        if (!quotationService.existsQuotation(orderId, quotationId))
            return ResponseEntity.noContent().build();
        if (!orderService.isOrderStatusEqual(orderId, OrderStatus.IN_PROGRESS))
            throw new BadRequestException("Bestellstatus befindet sich nicht in Bearbeitung!");
        return quotationService.deleteQuotation(orderId, quotationId);
    }

    @PostMapping("{order-id}/quotations")
    public ResponseEntity<List<QuotationResponseDTO>> createQuotationsOfOrder(
            @PathVariable("order-id") Long id,
            @RequestBody List<QuotationRequestDTO> dtos) {
        if (!orderService.existsOrderById(id))
            throw new NotFoundException("Bestellung nicht gefunden.");
        if (!orderService.isOrderStatusEqual(id, OrderStatus.IN_PROGRESS))
            throw new BadRequestException("Bestellstatus befindet sich nicht in Bearbeitung!");
        return quotationService.createQuotation(id, dtos);
    }

    @GetMapping("invoice/{invoice-id}/document")
    public ResponseEntity<byte[]> getPdfOfInvoice(@PathVariable("invoice-id") String invoiceId) throws IOException {
        if (!invoiceService.existsInvoiceById(invoiceId))
            throw new NotFoundException("Rechnung nicht gefunden.");
        return paperlessService.getPdfOfInvoice(invoiceId);
    }

    @PostMapping("invoice/{invoice-id}/document")
    public ResponseEntity<InvoiceResponseDTO> createInvoiceOfOrder(
            @RequestParam("file") MultipartFile file,
            @PathVariable("invoice-id") String invoiceId) throws IOException, ParseException {
        if (!invoiceService.existsInvoiceById(invoiceId))
            throw new NotFoundException("Rechnung nicht gefunden.");
        return paperlessService.uploadPdfToPaperless(file, invoiceId);
    }

    @GetMapping("invoice/{invoice-id}/document/preview")
    public ResponseEntity<byte[]> getPreviewOfPdfOfInvoice(@PathVariable("invoice-id") String invoiceId)
            throws IOException {
        if (!invoiceService.existsInvoiceById(invoiceId))
            throw new NotFoundException("Rechnung nicht gefunden.");
        return paperlessService.getPreviewOfPdfOfInvoice(invoiceId);
    }

    @GetMapping("{order-id}/approvals")
    public ResponseEntity<ApprovalResponseDTO> getApprovalOfOrder(@PathVariable("order-id") Long orderId) {
        if (!orderService.existsOrderById(orderId))
            throw new NotFoundException("Bestellung nicht gefunden.");
        return this.approvalService.getApprovalOfOrder(orderId);
    }

    @PatchMapping("{order-id}/approvals")
    public ResponseEntity<ApprovalResponseDTO> updateApprovalOfOrder(
            @PathVariable("order-id") Long orderId,
            @RequestBody ApprovalRequestDTO dto) {
        if (!orderService.existsOrderById(orderId))
            throw new NotFoundException("Bestellung nicht gefunden.");
        if (!orderService.isOrderStatusEqual(orderId, Set.of(OrderStatus.COMPLETED, OrderStatus.IN_PROGRESS)))
            throw new BadRequestException("Bestellstatus befindet sich nicht auf fertiggestellt!");
        return this.approvalService.updateApprovalOfOrder(orderId, dto);
    }

    @GetMapping("/statuses")
    public ResponseEntity<Map<OrderStatus, Set<OrderStatus>>> getOrderStatuses() {
        return ResponseEntity.ok(OrderService.getOrderStatusMatrix());
    }

    @PutMapping("{order-id}/status")
    public ResponseEntity<OrderStatus> updateOrderStatus(
            @PathVariable("order-id") Long orderId,
            @RequestBody OrderStatus targetOrderStatus,
            @AuthenticationPrincipal Jwt jwt) {
        if (targetOrderStatus.equals(OrderStatus.DELETED))
            throw new BadRequestException("Löschen nicht erlaubt, nutze DELETE endpoint!");
        return orderService.updateOrderStatus(orderId, targetOrderStatus, jwt);
    }

    @GetMapping("{order-id}/status/history")
    public ResponseEntity<List<OrderStatusHistoryResponseDTO>> getOrderStatusHistory(
            @PathVariable("order-id") Long orderId) {
        if (!orderService.existsOrderById(orderId))
            throw new NotFoundException("Bestellung nicht gefunden.");
        return orderService.getStatusHistory(orderId);

    }

    @GetMapping("{order-id}/export")
    public ResponseEntity<byte[]> exportOrder(@PathVariable("order-id") Long orderId) throws IOException {
        if (!orderService.existsOrderById(orderId))
            throw new NotFoundException("Bestellung nicht gefunden.");
        // if(!orderService.isOrderStatusEqual(orderId, List.of(OrderStatus.SETTLED,
        // OrderStatus.ARCHIVED))) throw new BadRequestException("Bestellstatus muss auf
        // 'abgerechnet' oder 'archiviert' stehen!");
        return ResponseEntity
                .ok()
                .contentType(MediaType.APPLICATION_PDF)
                .body(this.orderPDFService.generateOrderPDF(orderId));
    }

}
