package de.hs_esslingen.besy.services;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.hs_esslingen.besy.configurations.SpecificationHelper;
import de.hs_esslingen.besy.configurations.ValidationHelper;
import de.hs_esslingen.besy.dtos.request.OrderBaseDTO;
import de.hs_esslingen.besy.dtos.request.OrderPatchDTO;
import de.hs_esslingen.besy.dtos.request.OrderRequestDTO;
import de.hs_esslingen.besy.dtos.response.OrderResponseDTO;
import de.hs_esslingen.besy.dtos.response.OrderStatusHistoryResponseDTO;
import de.hs_esslingen.besy.enums.OrderStatus;
import de.hs_esslingen.besy.exceptions.BadRequestException;
import de.hs_esslingen.besy.exceptions.NotAuthorizedException;
import de.hs_esslingen.besy.interfaces.OrderCompletedValidationDAO;
import de.hs_esslingen.besy.mail.OrderStatusChangedEvent;
import de.hs_esslingen.besy.mappers.OrderCompletedValidationMapper;
import de.hs_esslingen.besy.mappers.request.OrderRequestMapper;
import de.hs_esslingen.besy.mappers.response.OrderResponseMapper;
import de.hs_esslingen.besy.mappers.response.OrderStatusHistoryResponseMapper;
import de.hs_esslingen.besy.models.Address;
import de.hs_esslingen.besy.models.CostCenter;
import de.hs_esslingen.besy.models.Currency;
import de.hs_esslingen.besy.models.CustomerIdId;
import de.hs_esslingen.besy.models.Order;
import de.hs_esslingen.besy.models.OrderStatusHistory;
import de.hs_esslingen.besy.models.Person;
import de.hs_esslingen.besy.models.Supplier;
import de.hs_esslingen.besy.models.User;
import de.hs_esslingen.besy.repositories.AddressRepository;
import de.hs_esslingen.besy.repositories.CostCenterRepository;
import de.hs_esslingen.besy.repositories.CurrencyRepository;
import de.hs_esslingen.besy.repositories.CustomerIdRepository;
import de.hs_esslingen.besy.repositories.OrderPageableRepository;
import de.hs_esslingen.besy.repositories.OrderRepository;
import de.hs_esslingen.besy.repositories.OrderStatusHistoryRepository;
import de.hs_esslingen.besy.repositories.PersonRepository;
import de.hs_esslingen.besy.repositories.SupplierRepository;
import de.hs_esslingen.besy.repositories.UserRepository;
import de.hs_esslingen.besy.searchlog.SearchLogService;
import de.hs_esslingen.besy.security.KeycloakAuthenticationConverter;
import jakarta.persistence.EntityManager;
import jakarta.validation.ConstraintViolationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderPageableRepository orderPageableRepository;
    private final UserRepository userRepository;
    private final CurrencyRepository currencyRepository;
    private final PersonRepository personRepository;
    private final CostCenterRepository costCenterRepository;
    private final AddressRepository addressRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final SupplierRepository supplierRepository;
    private final CustomerIdRepository customerIdRepository;
    private final ApplicationEventPublisher applicationEventPublisher;

    private final UserService userService;
    private final EntityManager entityManager;
    private final SearchLogService searchLogService;

    private final OrderResponseMapper orderResponseMapper;
    private final OrderRequestMapper orderRequestMapper;
    private final OrderCompletedValidationMapper orderCompletedValidationMapper;
    private final OrderStatusHistoryResponseMapper orderStatusHistoryResponseMapper;

    private final ValidationHelper validator;

    @Value("${dekan-role-name}")
    private String dekanRoleName;

    @Value("${order-number.prefix}")
    private String orderNumberPrefix;

    @Value("${order-number.separator}")
    private String orderNumberSeparator;

    /**
     * Defines valid status transitions for orders.
     * Each entry maps a current {@link OrderStatus} to a set of allowed next
     * statuses.
     */
    private static final Map<OrderStatus, Set<OrderStatus>> ORDER_STATUS_MATRIX = Map.ofEntries(
            Map.entry(OrderStatus.IN_PROGRESS, Set.of(OrderStatus.COMPLETED, OrderStatus.DELETED)),
            Map.entry(OrderStatus.COMPLETED,
                    Set.of(OrderStatus.DEKAN_PENDING, OrderStatus.IN_PROGRESS, OrderStatus.DELETED,
                            OrderStatus.APPROVED)),
            Map.entry(OrderStatus.DEKAN_PENDING,
                    Set.of(OrderStatus.APPROVED, OrderStatus.COMPLETED, OrderStatus.IN_PROGRESS)),
            Map.entry(OrderStatus.APPROVED, Set.of(OrderStatus.SENT, OrderStatus.IN_PROGRESS)),
            Map.entry(OrderStatus.REJECTED, Set.of()),
            Map.entry(OrderStatus.SENT, Set.of(OrderStatus.SETTLED)),
            Map.entry(OrderStatus.SETTLED, Set.of(OrderStatus.ARCHIVED)),
            Map.entry(OrderStatus.ARCHIVED, Set.of()),
            Map.entry(OrderStatus.DELETED, Set.of(OrderStatus.IN_PROGRESS)));

    public Page<OrderResponseDTO> getAllOrders(
            List<String> primaryCostCentersIds,
            List<String> bookingYears,
            OffsetDateTime createdAfter,
            OffsetDateTime createdBefore,
            List<Integer> ownerIds,
            List<OrderStatus> statuses,
            BigDecimal quotePriceMin,
            BigDecimal quotePriceMax,
            List<Long> deliveryPersonIds,
            List<Long> invoicePersonIds,
            List<Long> queriesPersonIds,
            List<String> customerIds,
            List<Integer> supplierIds,
            List<String> secondaryCostCenterIds,
            OffsetDateTime lastUpdatedTimeAfter,
            OffsetDateTime lastUpdatedTimeBefore,
            Short autoIndexGTE,
            Short autoIndexLTE,
            String search,
            Pageable pageable,
            Jwt jwt) {
        org.springframework.data.jpa.domain.Specification<Order> spec = SpecificationHelper
                .contains(primaryCostCentersIds, "primaryCostCenterId")
                .and(SpecificationHelper.contains(bookingYears, "bookingYear"))
                .and(SpecificationHelper.isBetween(createdAfter, createdBefore, "createdDate"))
                .and(SpecificationHelper.contains(ownerIds, "ownerId"))
                .and(SpecificationHelper.contains(statuses, "status"))
                .and(SpecificationHelper.isBetween(quotePriceMin, quotePriceMax, "quotePrice"))
                .and(SpecificationHelper.contains(deliveryPersonIds, "deliveryPersonId"))
                .and(SpecificationHelper.contains(invoicePersonIds, "invoicePersonId"))
                .and(SpecificationHelper.contains(queriesPersonIds, "queriesPersonId"))
                .and(SpecificationHelper.contains(customerIds, "customerId"))
                .and(SpecificationHelper.contains(supplierIds, "supplierId"))
                .and(SpecificationHelper.contains(secondaryCostCenterIds, "secondaryCostCenterId"))
                .and(SpecificationHelper.isBetween(lastUpdatedTimeAfter, lastUpdatedTimeBefore,
                        "lastUpdatedTime"))
                .and(SpecificationHelper.isBetween(autoIndexGTE, autoIndexLTE, "autoIndex"))
                .and(SpecificationHelper.fullTextSearch(search));

        Page<Order> orders = orderPageableRepository.findAll(spec, pageable);

        // Log only actual searches (not plain grid browsing / filter-only calls)
        if (search != null && !search.isBlank()) {
            String filtersJsonString = "{"
                    + "\"primaryCostCentersIds\":" + primaryCostCentersIds + ","
                    + "\"bookingYears\":\"" + bookingYears + "\","
                    + "\"createdAfter\": \"" + createdAfter + "\","
                    + "\"createdBefore\": \"" + createdBefore + "\","
                    + "\"ownerIds\":" + ownerIds + ","
                    + "\"statuses\":\"" + statuses + "\","
                    + "\"quotePriceMin\":" + quotePriceMin + ","
                    + "\"quotePriceMax\":" + quotePriceMax + ","
                    + "\"deliveryPersonIds\":" + deliveryPersonIds + ","
                    + "\"invoicePersonIds\":" + invoicePersonIds + ","
                    + "\"queriesPersonIds\":" + queriesPersonIds + ","
                    + "\"customerIds\":" + customerIds + ","
                    + "\"supplierIds\":" + supplierIds + ","
                    + "\"secondaryCostCenterIds\":" + secondaryCostCenterIds + ","
                    + "\"lastUpdatedTimeAfter\": \"" + lastUpdatedTimeAfter + "\","
                    + "\"lastUpdatedTimeBefore\": \"" + lastUpdatedTimeBefore + "\","
                    + "\"autoIndexGTE\":" + autoIndexGTE + ","
                    + "\"autoIndexLTE\":" + autoIndexLTE + ","
                    + "\"sorting\":" + pageable.getSort().toString()
                    + "}";
            Long userId = (jwt != null) ? userService.resolveUserFromJwt(jwt).getId() : null;
            searchLogService.log(search, filtersJsonString, orders.getTotalElements(), userId);
        }

        return orders.map(orderResponseMapper::toDto);
    }

    public Page<OrderResponseDTO> searchOrdersByRelevance(String q, Pageable pageable) {
        Pageable unsorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        return orderPageableRepository.searchByRelevance(q, unsorted)
                .map(orderResponseMapper::toDto);
    }

    public Optional<Order> getOrderById(Long id) throws IllegalArgumentException {
        return orderRepository.findById(id);
    }

    public Order createOrder(OrderRequestDTO dto, Jwt jwt) {
        Order order = orderRequestMapper.toEntity(dto);

        this.mapForeignRelationships(order, dto, jwt);

        Order latestAutoIndexOrder = orderRepository.findTopByPrimaryCostCenterIdAndBookingYearOrderByAutoIndexDesc(
                dto.getPrimaryCostCenterId(), dto.getBookingYear());

        if (latestAutoIndexOrder != null) {
            Short latestAutoIndex = latestAutoIndexOrder.getAutoIndex();
            order.setAutoIndex(++latestAutoIndex);
        } else {
            order.setAutoIndex((short) 1);
        }

        // Override OrderStatus of DTO
        order.setStatus(OrderStatus.IN_PROGRESS);

        Order savedOrder = orderRepository.save(order);

        // Create first OrderStatusHistory entry
        OrderStatusHistory orderStatusHistory = OrderStatusHistory.builder()
                .order(savedOrder)
                .status(OrderStatus.IN_PROGRESS)
                .build();
        orderStatusHistoryRepository.save(orderStatusHistory);

        try {
            refreshSearchIndex(savedOrder.getId());
        } catch (Exception e) {
            // Log the error but do not prevent the order from being created
            log.error("Failed to refresh search index for order ID " + savedOrder.getId() + ": " + e.getMessage());
        }

        return savedOrder;

    }

    public Order updateOrder(OrderPatchDTO dto, Long id) {
        Order order = orderRepository.findById(id).get();
        orderRequestMapper.partialUpdate(order, dto);
        this.mapForeignRelationships(order, dto, null);
        Order updatedOrder = orderRepository.save(order);
        try {
            refreshSearchIndex(updatedOrder.getId());
        } catch (Exception e) {
            // Log the error but do not prevent the order from being updated
            log.error(
                    "Failed to refresh search index for order ID " + updatedOrder.getId() + ": " + e.getMessage());
        }
        return updatedOrder;
    }

    public void deleteOrderById(Long id) {
        Optional<Order> orderOpt = orderRepository.findById(id);
        if (orderOpt.isPresent()) {
            Order order = orderOpt.get();
            order.setStatus(OrderStatus.DELETED);
            orderRepository.save(order);
        }
    }

    /**
     * Updates the status of an existing order after validating the status
     * transition.
     * Performs any necessary validation before persisting the updated order.
     *
     * @param id        the ID of the order to update
     * @param newStatus the new {@link OrderStatus} to assign to the order
     * @return a {@link ResponseEntity} containing the updated order status
     *
     * @throws NoSuchElementException       if no order with the given ID is found
     * @throws BadRequestException          if the transition from the current to
     *                                      the new status is not allowed
     * @throws ConstraintViolationException if the updated order violates validation
     *                                      constraints
     */
    @Transactional
    public ResponseEntity<OrderStatus> updateOrderStatus(Long id, OrderStatus newStatus, Jwt jwt) {
        Order order = orderRepository.findById(id).get();
        OrderStatus currentStatus = order.getStatus();

        this.validateStatusTransition(order, newStatus, jwt);

        if (newStatus == OrderStatus.COMPLETED && order.getAutoIndex() == null) {
            // Order got validated and is completed: set autoIndex
            short index = generateOrderAutoIndex(order);
            order.setAutoIndex(index);
        }

        order.setStatus(newStatus);
        Order savedOrder = orderRepository.save(order);

        OrderStatusHistory orderStatusHistory = new OrderStatusHistory();
        orderStatusHistory.setOrder(savedOrder);
        orderStatusHistory.setStatus(savedOrder.getStatus());

        orderStatusHistoryRepository.save(orderStatusHistory);
        applicationEventPublisher.publishEvent(
                new OrderStatusChangedEvent(savedOrder.getId(), currentStatus, savedOrder.getStatus(),
                        userService.resolveUserFromJwt(jwt).getId()));

        return ResponseEntity.ok(savedOrder.getStatus());
    }

    public ResponseEntity<List<OrderStatusHistoryResponseDTO>> getStatusHistory(Long orderId) {
        List<OrderStatusHistory> statusHistory = orderStatusHistoryRepository.findAllByOrderId(orderId);
        return ResponseEntity.ok(orderStatusHistoryResponseMapper.toDto(statusHistory));
    }

    /**
     * Checks if an order with the given ID exists
     *
     * @param id the ID of the order to check
     * @return true if such an order exists
     */
    public boolean existsOrderById(Long id) {
        return orderRepository.existsById(id);
    }

    /**
     * Checks if the status of the order with the given ID matches the provided
     * status.
     *
     * This method retrieves the order from the repository using the provided order
     * ID and
     * compares the order's status with the given status. If the order is found and
     * its status
     * matches the provided status, it returns true. Otherwise, it returns false.
     *
     * Note: This method assumes that the order with the given ID exists in the
     * database. If
     * the order is not found, it will throw a {@link NoSuchElementException} when
     * trying to access
     * the status.
     *
     * @param orderId The ID of the order to be checked.
     * @param status  The status to compare the order's status against.
     * @return {@code true} if the order's status matches the given status,
     *         {@code false} otherwise.
     */
    public boolean isOrderStatusEqual(Long orderId, OrderStatus status) {
        return orderRepository.findById(orderId).get().getStatus().equals(status);
    }

    public boolean isOrderStatusEqual(Long orderId, List<OrderStatus> statusList) {
        OrderStatus orderStatus = orderRepository.findById(orderId).get().getStatus();
        return statusList.contains(orderStatus);
    }

    /**
     * Checks if the status of the order with the given ID is contained within the
     * provided list of statuses.
     *
     * @param orderId  the ID of the order to check
     * @param statuses the list of OrderStatus values to check against
     * @return true if the order exists and its status is in the list, false
     *         otherwise
     */
    public boolean isOrderStatusEqual(Long orderId, Set<OrderStatus> statuses) {
        return orderRepository.findById(orderId).map(order -> statuses.contains(order.getStatus())).orElse(false);
    }

    public Set<OrderStatus> getStatusesAllowingTransitionTo(OrderStatus status) {
        return ORDER_STATUS_MATRIX.entrySet().stream()
                .filter(entry -> entry.getValue().contains(status))
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    public Optional<String> getOrderNumber(Order order) {
        if (order.getPrimaryCostCenterId() == null || order.getBookingYear() == null || order.getAutoIndex() == null) {
            return Optional.empty();
        }

        String[] orderNumberParts = { orderNumberPrefix + order.getPrimaryCostCenterId(), order.getBookingYear(),
                String.format("%03d", order.getAutoIndex()) };

        return Optional.of(String.join(orderNumberSeparator, orderNumberParts));

    }

    /**
     * Checks whether a transition from the current order status to the target
     * status is valid,
     * based on the defined {@code ORDER_STATUS_MATRIX}.
     *
     * @param current the current status of the order
     * @param target  the desired target status
     * @return {@code true} if the transition is allowed; {@code false} otherwise
     */
    private boolean isValidStatusTransition(OrderStatus current, OrderStatus target) {
        return ORDER_STATUS_MATRIX.getOrDefault(current, Set.of()).contains(target);
    }

    private void validateStatusTransition(Order currentOrder, OrderStatus targetStatus, Jwt jwt) {
        OrderStatus currentStatus = currentOrder.getStatus();

        if (!isValidStatusTransition(currentStatus, targetStatus)) {
            throw new BadRequestException(String.format(
                    "Ungültiger Statusübergang von %s zu %s", currentStatus, targetStatus));
        }

        // Validate all non-null fields are set when moving from IN_PROGRESS to
        // COMPLETED
        if (currentStatus.equals(OrderStatus.IN_PROGRESS) && targetStatus.equals(OrderStatus.COMPLETED)) {
            OrderCompletedValidationDAO orderToBeValidated = orderCompletedValidationMapper.toEntity(currentOrder);
            validator.validateOrThrow(orderToBeValidated);
        }

        if (currentStatus.equals(OrderStatus.DEKAN_PENDING)
                && (targetStatus.equals(OrderStatus.APPROVED) || targetStatus.equals(OrderStatus.COMPLETED))) {
            if (!KeycloakAuthenticationConverter.hasRole(jwt, dekanRoleName))
                throw new NotAuthorizedException("Not authorized to modify this order!");
        }

    }

    private Order mapForeignRelationships(Order order, OrderBaseDTO dto, Jwt jwt) {
        if (dto.getCurrencyShort() != null) {
            Currency currency = currencyRepository.getReferenceById(dto.getCurrencyShort());
            order.setCurrency(currency);
        }
        if (dto.getDeliveryPersonId() != null) {
            Person deliveryPerson = personRepository.getReferenceById(dto.getDeliveryPersonId());
            order.setDeliveryPerson(deliveryPerson);
        }
        if (dto.getInvoicePersonId() != null) {
            Person invoicePerson = personRepository.getReferenceById(dto.getInvoicePersonId());
            order.setInvoicePerson(invoicePerson);
        }
        if (dto.getQueriesPersonId() != null) {
            Person queriesPerson = personRepository.getReferenceById(dto.getQueriesPersonId());
            order.setQueriesPerson(queriesPerson);
        }
        if (dto.getSecondaryCostCenterId() != null) {
            CostCenter costCenter = costCenterRepository.getReferenceById(dto.getSecondaryCostCenterId());
            order.setSecondaryCostCenter(costCenter);
        }
        if (dto.getOwnerId() != null) {
            User user = userRepository.getReferenceById(dto.getOwnerId());
            order.setOwner(user);
        } else if (jwt != null) {
            User user = userService.resolveUserFromJwt(jwt);
            if (user != null)
                order.setOwner(user);
        }

        if (dto.getSupplierId() != null) {
            Supplier supplier = supplierRepository.getReferenceById(dto.getSupplierId());
            order.setCustomerId(null);
            order.setSupplier(supplier);
        }

        if (dto.getCustomerId() != null) {
            Integer supplierId = dto.getSupplierId() != null ? dto.getSupplierId() : order.getSupplier().getId();

            if (supplierId == null) {
                throw new BadRequestException("Supplier muss gesetzt sein um eine Customer ID zu setzen");
            }
            if (!customerIdRepository.existsById(new CustomerIdId(dto.getCustomerId(), supplierId))) {
                throw new BadRequestException(
                        "Customer ID '" + dto.getCustomerId() + "' ist nicht valide für Supplier ID " + supplierId);
            }

            order.setCustomerId(dto.getCustomerId());
        }

        if (dto.getDeliveryAddressId() != null) {
            Address deliveryAddress = addressRepository.getReferenceById(dto.getDeliveryAddressId());
            order.setDeliveryAddress(deliveryAddress);
        }
        if (dto.getInvoiceAddressId() != null) {
            Address invoiceAddress = addressRepository.getReferenceById(dto.getInvoiceAddressId());
            order.setInvoiceAddress(invoiceAddress);
        }
        if (dto.getPrimaryCostCenterId() != null) {
            CostCenter costCenter = costCenterRepository.getReferenceById(dto.getPrimaryCostCenterId());
            order.setPrimaryCostCenter(costCenter);
        }
        return order;
    }

    public static Map<OrderStatus, Set<OrderStatus>> getOrderStatusMatrix() {
        return ORDER_STATUS_MATRIX;
    }

    private short generateOrderAutoIndex(Order order) {
        Order latestAutoIndexOrder = orderRepository.findTopByPrimaryCostCenterIdAndBookingYearOrderByAutoIndexDesc(
                order.getPrimaryCostCenterId(), order.getBookingYear());
        if (latestAutoIndexOrder == null) {
            return 1;
        } else {
            Short latestAutoIndex = latestAutoIndexOrder.getAutoIndex();
            return (short) (latestAutoIndex + 1);
        }
    }

    private static final String SEARCH_INDEX_UPDATE = """
            UPDATE migrated_data."order" o
            SET search_vector =
                    setweight(to_tsvector('simple', coalesce(src.order_number, '')),         'A') ||
                    setweight(to_tsvector('simple', coalesce(src.quote_number, '')),         'A') ||
                    setweight(to_tsvector('simple', coalesce(src.quote_sign, '')),           'A') ||
                    setweight(to_tsvector('german', coalesce(src.content_description, '')),  'B') ||
                    setweight(to_tsvector('simple', coalesce(src.supplier_name, '')),        'B') ||
                    setweight(to_tsvector('simple', coalesce(src.customer_id, '')),          'B') ||
                    setweight(to_tsvector('simple', coalesce(src.dfg_key, '')),              'B') ||
                    setweight(to_tsvector('german', coalesce(src.primary_cc_name, '') || ' ' ||
                                                    coalesce(src.secondary_cc_name, '')),    'B') ||
                    setweight(to_tsvector('simple', coalesce(src.owner_name, '')),           'B') ||
                    setweight(to_tsvector('german', coalesce(src.comment, '') || ' ' ||
                                                    coalesce(src.comment_for_supplier, '')), 'C') ||
                    setweight(to_tsvector('german', coalesce(src.items, '')),                'C'),
                search_text = concat_ws(' ',
                    src.order_number, src.quote_number, src.quote_sign,
                    src.content_description, src.supplier_name, src.customer_id,
                    src.dfg_key, src.primary_cc_name, src.secondary_cc_name,
                    src.owner_name, src.comment, src.comment_for_supplier, src.items)
            FROM (
                SELECT ord.id,
                       CASE
                           WHEN ord.primary_cost_center_id IS NOT NULL
                            AND ord.booking_year IS NOT NULL
                            AND ord.auto_index IS NOT NULL
                           THEN concat(
                                    :orderPrefix, ord.primary_cost_center_id, :orderSeparator,
                                    ord.booking_year, :orderSeparator,
                                    lpad(ord.auto_index::text, 3, '0'))
                           ELSE NULL
                       END                                   AS order_number,
                       ord.quote_number,
                       ord.quote_sign,
                       ord.content_description,
                       ord.customer_id,
                       ord.dfg_key,
                       ord.comment,
                       ord.comment_for_supplier,
                       s.name                                AS supplier_name,
                       pcc.name                              AS primary_cc_name,
                       scc.name                              AS secondary_cc_name,
                       concat_ws(' ', u.name, u.surname)     AS owner_name,
                       it.items
                FROM migrated_data."order" ord
                LEFT JOIN migrated_data.supplier    s   ON s.id   = ord.supplier_id
                LEFT JOIN migrated_data.cost_center pcc ON pcc.id = ord.primary_cost_center_id
                LEFT JOIN migrated_data.cost_center scc ON scc.id = ord.secondary_cost_center_id
                LEFT JOIN migrated_data."user"      u   ON u.id   = ord.owner_user_id
                LEFT JOIN (
                    SELECT i.order_id,
                           string_agg(
                               concat_ws(' ', i.name, i.comment, i.article_id), ' '
                           ) AS items
                    FROM migrated_data.item i
                    GROUP BY i.order_id
                ) it ON it.order_id = ord.id
            ) src
            WHERE o.id = src.id
            """;

    @Transactional
    public void refreshSearchIndex(Long orderId) {
        entityManager.createNativeQuery(SEARCH_INDEX_UPDATE + " AND o.id = :id")
                .setParameter("orderPrefix", orderNumberPrefix)
                .setParameter("orderSeparator", orderNumberSeparator)
                .setParameter("id", orderId)
                .executeUpdate();
    }

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void refreshAllSearchIndexes() {
        entityManager.createNativeQuery(SEARCH_INDEX_UPDATE)
                .setParameter("orderPrefix", orderNumberPrefix)
                .setParameter("orderSeparator", orderNumberSeparator)
                .executeUpdate();
    }
}
