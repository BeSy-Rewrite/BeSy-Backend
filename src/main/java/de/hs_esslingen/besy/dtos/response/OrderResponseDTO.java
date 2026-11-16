package de.hs_esslingen.besy.dtos.response;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import de.hs_esslingen.besy.enums.OrderStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Value;

/**
 * DTO for {@link de.hs_esslingen.besy.models.Order}
 */
@Value
public class OrderResponseDTO implements Serializable {
    @NotNull
    Long id;
    String primaryCostCenterId;
    @Size(min = 2, max = 2)
    String bookingYear;
    Short autoIndex;
    @NotNull
    LocalDateTime createdDate;
    String legacyAlias;
    Long ownerId;
    @NotNull
    String contentDescription;
    @NotNull
    OrderStatus status;
    CurrencyResponseDTO currency;
    String comment;
    String commentForSupplier;
    String quoteNumber;
    String quoteSign;
    LocalDate quoteDate;
    BigDecimal quotePrice;
    Long deliveryPersonId;
    Long invoicePersonId;
    Long queriesPersonId;
    String customerId;
    Integer supplierId;
    String secondaryCostCenterId;
    BigDecimal fixedDiscount;
    BigDecimal percentageDiscount;
    BigDecimal cashbackPercentage;
    Short cashbackDays;
    LocalDateTime lastUpdatedTime;
    Boolean flagDecisionCheapestOffer;
    Boolean flagDecisionMostEconomicalOffer;
    Boolean flagDecisionSoleSupplier;
    Boolean flagDecisionContractPartner;
    Boolean flagDecisionPreferredSupplierList;
    Boolean flagDecisionOtherReasons;
    String decisionOtherReasonsDescription;
    String dfgKey;
    Integer deliveryAddressId;
    Integer invoiceAddressId;
}
