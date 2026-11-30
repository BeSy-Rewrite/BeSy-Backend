package de.hs_esslingen.besy.wrap;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Year in review of one user.
 *
 * @param inProgress the year is not over yet, {@code previous} then covers the same days of the previous year
 * @param previous   {@code null} without orders in the previous year
 * @param rankings   {@code null} if there are too few participants, see {@link WrapRepository}
 */
public record WrapResponseDTO(int year, boolean inProgress, Own own, Previous previous, Rankings rankings) {

    /** Lists have a fixed length: 12 months (January first), 7 weekdays (Monday first). */
    public record Own(
            long orderCount,
            long draftCount,
            long placedCount,
            long positionCount,
            long itemQuantity,
            List<Long> ordersPerMonth,
            List<Long> ordersPerWeekday,
            List<Money> volume,
            FirstOrder firstOrder,
            List<Ranked> topSuppliers,
            long supplierCount,
            List<String> newSuppliers,
            List<Ranked> topCostCenters,
            List<Ranked> topItems,
            BiggestOrder biggestOrder,
            TimedOrder fastestOrder,
            TimedOrder slowestOrder,
            Double averageDays,
            long quotationCount,
            BigDecimal savings,
            long documentCount,
            long mailCount) {
    }

    public record Previous(long orderCount, long itemQuantity, List<Money> volume) {
    }

    /**
     * Rankings never name other users: {@code orders}, {@code quantity}, {@code volume} and {@code speed} only hold
     * the place of the requesting user and are {@code null} if they did not take part.
     */
    public record Rankings(
            Place orders,
            Place quantity,
            Place volume,
            Place speed,
            long participantCount,
            long orderCount,
            List<Long> ordersPerMonth,
            List<Ranked> suppliers,
            List<Ranked> costCenters,
            List<Ranked> items) {
    }

    public record Money(String currency, BigDecimal amount) {
    }

    public record Ranked(String name, long count) {
    }

    public record Place(long place, long participants) {
    }

    public record FirstOrder(long id, String label, LocalDate date) {
    }

    public record BiggestOrder(long id, String label, BigDecimal amount, String currency) {
    }

    public record TimedOrder(long id, String label, double days) {
    }
}
