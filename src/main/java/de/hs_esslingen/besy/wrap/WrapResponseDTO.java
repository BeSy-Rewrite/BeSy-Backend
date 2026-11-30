package de.hs_esslingen.besy.wrap;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Year in review of one user.
 *
 * @param inProgress the year is not over yet, {@code previous} then covers the same days of the previous year
 * @param previous   {@code null} without orders in the previous year
 * @param rankings   {@code null} if there is nobody to compare with
 */
public record WrapResponseDTO(int year, boolean inProgress, Own own, Open open, Usage usage, Activity activity,
        Previous previous, Rankings rankings) {

    /** Lists have a fixed length: 12 months (January first), 7 weekdays (Monday first), 24 hours. */
    public record Own(
            long orderCount,
            long draftCount,
            long placedCount,
            long positionCount,
            long itemQuantity,
            List<Long> ordersPerMonth,
            List<Long> ordersPerWeekday,
            List<Long> ordersPerHour,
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

    /** The same figures for the previous year, so that every number can be compared. */
    public record Previous(Own own, Open open, Usage usage, Activity activity) {
    }

    /**
     * @param ordersPerWeekdayHour 7 rows (Monday first) of 24 hours
     * @param mostChangedOrders    orders with the most status changes
     * @param approvals            RZ/EDV, furniture, room for furniture, room for devices, construction, media
     * @param reasons              cheapest, most economical, sole supplier, contract partner, preferred list, other
     * @param statuses             current status: in progress, completed, approvals received, dean pending, approved,
     *                             rejected, sent, settled, archived
     * @param recipients           other persons the orders were delivered to
     */
    public record Activity(List<List<Long>> ordersPerWeekdayHour, long statusChangeCount,
            List<CountedOrder> mostChangedOrders, List<Long> approvals, List<Long> reasons, long insyOrderCount,
            List<Long> statuses, List<Ranked> recipients) {
    }

    /** One row of a matrix, {@code counts} is ordered like in {@link Activity}. */
    public record PersonCounts(String name, List<Long> counts, boolean me) {
    }

    /**
     * How long orders were open, from their creation until they were settled or archived.
     *
     * @param openCount   orders that are still open
     * @param oldestOrder the open order that has been waiting the longest
     */
    public record Open(Double averageDays, TimedOrder longestOrder, long openCount, TimedOrder oldestOrder) {
    }

    /**
     * What the user did in BeSy. Only ever shown to that user, unlike orders this is not visible to everyone.
     *
     * @param toolTimeMs   {@code null} if nothing was recorded or the user disabled tracking
     * @param requestCount see {@code toolTimeMs}
     */
    public record Usage(CountedOrder mostMailedOrder, long searchCount, Ranked topSearch, Long toolTimeMs,
            Long requestCount, long savedFilterCount) {
    }

    /** Complete lists, best first. They only contain figures every user can look up in the orders anyway. */
    public record Rankings(
            List<RankedPerson> orders,
            List<RankedPerson> quantity,
            List<RankedPerson> volume,
            List<RankedPerson> savings,
            List<RankedPerson> speed,
            List<RankedPerson> pairs,
            List<RankedPerson> statusChanges,
            List<RankedPerson> insy,
            List<PersonCounts> approvals,
            List<PersonCounts> reasons,
            List<PersonCounts> statuses,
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

    /** @param me whether this is the requesting user */
    public record RankedPerson(long place, String name, BigDecimal value, boolean me) {
    }

    public record CountedOrder(long id, String label, long count) {
    }

    public record FirstOrder(long id, String label, LocalDate date) {
    }

    public record BiggestOrder(long id, String label, BigDecimal amount, String currency) {
    }

    public record TimedOrder(long id, String label, double days) {
    }
}
