package de.hs_esslingen.besy.dtos.request;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.Size;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.SuperBuilder;

@Getter
@SuperBuilder
@ToString
@EqualsAndHashCode
public abstract class OrderBaseDTO implements Serializable {
    private final String primaryCostCenterId;
    @Size(min = 2, max = 2)
    private final String bookingYear;
    private final String legacyAlias;
    private final Long ownerId;
    private final String currencyShort;
    private final String comment;
    private final String commentForSupplier;
    private final String quoteSign;
    private final LocalDate quoteDate;
    private final BigDecimal quotePrice;
    private final Long deliveryPersonId;
    private final Long invoicePersonId;
    private final Long queriesPersonId;
    private final String customerId;
    private final Integer supplierId;
    private final String secondaryCostCenterId;
    private final BigDecimal fixedDiscount;
    private final BigDecimal percentageDiscount;
    private final BigDecimal cashbackPercentage;
    private final Short cashbackDays;
    private final Boolean flagDecisionCheapestOffer;
    private final Boolean flagDecisionMostEconomicalOffer;
    private final Boolean flagDecisionSoleSupplier;
    private final Boolean flagDecisionContractPartner;
    private final Boolean flagDecisionPreferredSupplierList;
    private final Boolean flagDecisionOtherReasons;
    private final String decisionOtherReasonsDescription;
    private final String dfgKey;
    private final Integer deliveryAddressId;
    private final Integer invoiceAddressId;
}
