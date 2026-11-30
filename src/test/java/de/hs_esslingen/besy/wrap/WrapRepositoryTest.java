package de.hs_esslingen.besy.wrap;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import de.hs_esslingen.besy.PostgresTestContainerConfig;
import de.hs_esslingen.besy.enums.OrderStatus;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Activity;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.CountedOrder;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Money;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Open;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Own;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.PersonCounts;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Ranked;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.RankedPerson;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Rankings;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Usage;

@DataJpaTest
@Import({ PostgresTestContainerConfig.class, WrapRepository.class })
@AutoConfigureTestDatabase(replace = Replace.NONE)
@ActiveProfiles("test")
class WrapRepositoryTest {

    private static final WrapPeriod YEAR = new WrapPeriod(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1));

    @Autowired
    private WrapRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    private long me;
    private int acme;
    private int bolt;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT INTO migrated_data.currency(code, name) VALUES ('EUR', 'Euro'), ('USD', 'Dollar') ON CONFLICT DO NOTHING");
        jdbc.update("INSERT INTO migrated_data.cost_center(id, name) VALUES ('T1', 'Labor'), ('T2', 'Werkstatt')");
        jdbc.update("INSERT INTO migrated_data.vat(value, description) VALUES (19, 'x') ON CONFLICT DO NOTHING");
        acme = insertSupplier("Acme");
        bolt = insertSupplier("Bolt");
        me = insertUser("me");
    }

    @Test
    void should_count_only_own_orders_of_the_period_that_are_not_deleted() {
        insertOrder(me, "2026-03-02", "SENT", 100, "EUR", acme, "T1");
        insertOrder(me, "2026-03-09", "IN_PROGRESS", null, null, null, "T1");
        insertOrder(me, "2026-03-10", "DELETED", 9999, "EUR", acme, "T1");
        insertOrder(me, "2025-12-31", "SENT", 500, "EUR", acme, "T1");
        insertOrder(me, "2027-01-01", "SENT", 500, "EUR", acme, "T1");
        insertOrder(insertUser("other"), "2026-03-02", "SENT", 500, "EUR", acme, "T1");

        Own own = repository.loadOwn(me, YEAR);

        assertThat(own.orderCount()).isEqualTo(2);
        assertThat(own.placedCount()).isEqualTo(1);
        assertThat(own.draftCount()).isEqualTo(1);
        assertThat(own.ordersPerMonth()).containsExactly(0L, 0L, 2L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L);
        // both dates are Mondays
        assertThat(own.ordersPerWeekday()).containsExactly(2L, 0L, 0L, 0L, 0L, 0L, 0L);
        assertThat(own.firstOrder().label()).isEqualTo("Order 2026-03-02");
    }

    @Test
    void should_keep_currencies_apart_and_ignore_orders_that_are_not_approved() {
        insertOrder(me, "2026-01-05", "APPROVED", 100, "EUR", acme, "T1");
        insertOrder(me, "2026-01-06", "ARCHIVED", 50, "EUR", acme, "T1");
        insertOrder(me, "2026-01-07", "SETTLED", 70, "USD", acme, "T1");
        insertOrder(me, "2026-01-08", "COMPLETED", 1000, "EUR", acme, "T1");

        Own own = repository.loadOwn(me, YEAR);

        assertThat(own.volume()).containsExactly(new Money("EUR", new BigDecimal("150.00")),
                new Money("USD", new BigDecimal("70.00")));
        assertThat(own.biggestOrder().amount()).isEqualByComparingTo("100");
        assertThat(own.biggestOrder().currency()).isEqualTo("EUR");
    }

    @Test
    void should_rank_suppliers_cost_centers_and_items() {
        long first = insertOrder(me, "2026-01-05", "SENT", 1, "EUR", acme, "T1");
        long second = insertOrder(me, "2026-01-06", "SENT", 1, "EUR", acme, "T2");
        long third = insertOrder(me, "2026-01-07", "SENT", 1, "EUR", bolt, "T2");
        insertOrder(me, "2025-01-07", "SENT", 1, "EUR", acme, "T1");
        insertItem(first, 1, "Kabel", 10);
        insertItem(first, 2, "Monitor", 2);
        insertItem(second, 1, "kabel ", 5);
        insertItem(third, 1, "Monitor", 1);

        Own own = repository.loadOwn(me, YEAR);

        assertThat(own.topSuppliers()).containsExactly(new Ranked("Acme", 2), new Ranked("Bolt", 1));
        assertThat(own.supplierCount()).isEqualTo(2);
        assertThat(own.newSuppliers()).containsExactly("Bolt");
        assertThat(own.topCostCenters()).containsExactly(new Ranked("Werkstatt", 2), new Ranked("Labor", 1));
        assertThat(own.topItems()).extracting(Ranked::count).containsExactly(15L, 3L);
        assertThat(own.topItems().get(0).name()).isEqualToIgnoringCase("Kabel");
        assertThat(own.positionCount()).isEqualTo(4);
        assertThat(own.itemQuantity()).isEqualTo(18);
    }

    @Test
    void should_measure_the_time_until_an_order_was_first_sent() {
        long fast = insertOrder(me, "2026-02-01", "SETTLED", 1, "EUR", acme, "T1");
        insertStatus(fast, "SENT", "2026-02-03");
        insertStatus(fast, "SETTLED", "2026-06-01");
        long slow = insertOrder(me, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        insertStatus(slow, "SENT", "2026-02-11");
        insertOrder(me, "2026-02-01", "IN_PROGRESS", null, null, null, "T1");

        Own own = repository.loadOwn(me, YEAR);

        assertThat(own.fastestOrder().id()).isEqualTo(fast);
        assertThat(own.fastestOrder().days()).isEqualTo(2.0);
        assertThat(own.slowestOrder().id()).isEqualTo(slow);
        assertThat(own.slowestOrder().days()).isEqualTo(10.0);
        assertThat(own.averageDays()).isEqualTo(6.0);
    }

    @Test
    void should_sum_savings_against_the_most_expensive_quotation_in_euro_only() {
        long cheaper = insertOrder(me, "2026-02-01", "SENT", 100, "EUR", acme, "T1");
        insertQuotation(cheaper, 1, 130);
        insertQuotation(cheaper, 2, 180);
        long dearer = insertOrder(me, "2026-02-01", "SENT", 100, "EUR", acme, "T1");
        insertQuotation(dearer, 1, 90);
        long dollars = insertOrder(me, "2026-02-01", "SENT", 100, "USD", acme, "T1");
        insertQuotation(dollars, 1, 500);

        Own own = repository.loadOwn(me, YEAR);

        assertThat(own.quotationCount()).isEqualTo(4);
        assertThat(own.savings()).isEqualByComparingTo("80");
    }

    @Test
    void should_count_active_documents_and_mails_of_the_periods_orders() {
        long order = insertOrder(me, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        long old = insertOrder(me, "2025-02-01", "SENT", 1, "EUR", acme, "T1");
        jdbc.update("INSERT INTO migrated_data.documents(order_id, id, created_at) VALUES (?, 1, now()), (?, 1, now())",
                order, old);
        jdbc.update("INSERT INTO migrated_data.documents(order_id, id, created_at, deleted_at) VALUES (?, 2, now(), now())",
                order);
        insertMails(order, 3);
        insertMails(old, 7);

        Own own = repository.loadOwn(me, YEAR);

        assertThat(own.documentCount()).isEqualTo(1);
        assertThat(own.mailCount()).isEqualTo(3);
    }

    @Test
    void should_return_an_empty_result_for_a_user_without_orders() {
        Own own = repository.loadOwn(me, YEAR);

        assertThat(own.orderCount()).isZero();
        assertThat(own.volume()).isEmpty();
        assertThat(own.biggestOrder()).isNull();
        assertThat(own.firstOrder()).isNull();
        assertThat(own.fastestOrder()).isNull();
        assertThat(own.averageDays()).isNull();
        assertThat(own.savings()).isEqualByComparingTo("0");
        assertThat(repository.findYears(me)).isEmpty();
    }

    @Test
    void should_list_years_with_own_orders_newest_first() {
        insertOrder(me, "2024-02-01", "SENT", 1, "EUR", acme, "T1");
        insertOrder(me, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        insertOrder(me, "2025-02-01", "DELETED", 1, "EUR", acme, "T1");

        assertThat(repository.findYears(me)).containsExactly(2026, 2024);
    }

    @Test
    void should_count_orders_by_german_wall_clock_hour() {
        insertOrder(me, "2026-01-14 08:30", "SENT", 1, "EUR", acme, "T1");
        insertOrder(me, "2026-07-14 08:30", "SENT", 1, "EUR", acme, "T1");

        List<Long> hours = repository.loadOwn(me, YEAR).ordersPerHour();

        List<Long> expected = new ArrayList<>(Collections.nCopies(24, 0L));
        for (LocalDateTime created : List.of(LocalDateTime.of(2026, 1, 14, 8, 30), LocalDateTime.of(2026, 7, 14, 8, 30))) {
            int hour = created.atZone(ZoneId.systemDefault()).withZoneSameInstant(ZoneId.of("Europe/Berlin")).getHour();
            expected.set(hour, expected.get(hour) + 1);
        }
        assertThat(hours).isEqualTo(expected);
    }

    @Test
    void should_not_count_orders_without_a_time_as_midnight_orders() {
        insertOrder(me, "2026-01-14", "SENT", 1, "EUR", acme, "T1");

        assertThat(repository.loadOwn(me, YEAR).ordersPerHour()).hasSize(24).containsOnly(0L);
    }

    @Test
    void should_rank_everyone_by_name_and_mark_me() {
        insertOrder(me, "2026-01-05", "SENT", 300, "EUR", acme, "T1");
        insertOrder(me, "2026-01-06", "SENT", 1, "EUR", acme, "T1");
        for (int i = 1; i <= 4; i++) {
            long other = insertUser("other" + i);
            for (int n = 0; n < i; n++) {
                insertOrder(other, "2026-01-05", "SENT", 100, "EUR", bolt, "T2");
            }
        }

        Rankings rankings = repository.loadRankings(me, YEAR);

        assertThat(rankings.orders()).containsExactly(
                new RankedPerson(1, "other4 x", new BigDecimal("4"), false),
                new RankedPerson(2, "other3 x", new BigDecimal("3"), false),
                new RankedPerson(3, "me x", new BigDecimal("2"), true),
                new RankedPerson(3, "other2 x", new BigDecimal("2"), false),
                new RankedPerson(5, "other1 x", new BigDecimal("1"), false));
        assertThat(rankings.volume()).extracting(RankedPerson::name)
                .containsExactly("other4 x", "me x", "other3 x", "other2 x", "other1 x");
        assertThat(rankings.volume().get(1).value()).isEqualByComparingTo("301");
        assertThat(rankings.quantity()).isEmpty();
        assertThat(rankings.speed()).isEmpty();
        assertThat(rankings.participantCount()).isEqualTo(5);
        assertThat(rankings.orderCount()).isEqualTo(12);
        assertThat(rankings.suppliers()).containsExactly(new Ranked("Bolt", 10), new Ranked("Acme", 2));
        assertThat(rankings.costCenters()).containsExactly(new Ranked("Werkstatt", 10), new Ranked("Labor", 2));
    }

    @Test
    void should_rank_the_fastest_average_first() {
        long slow = insertOrder(me, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        insertStatus(slow, "SENT", "2026-02-11");
        long fast = insertOrder(insertUser("other"), "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        insertStatus(fast, "SENT", "2026-02-03");

        assertThat(repository.loadRankings(me, YEAR).speed()).containsExactly(
                new RankedPerson(1, "other x", new BigDecimal("2.0"), false),
                new RankedPerson(2, "me x", new BigDecimal("10.0"), true));
    }

    @Test
    void should_rank_the_highest_savings_first() {
        long mine = insertOrder(me, "2026-02-01", "SENT", 100, "EUR", acme, "T1");
        insertQuotation(mine, 1, 130);
        long theirs = insertOrder(insertUser("other"), "2026-02-01", "SENT", 100, "EUR", acme, "T1");
        insertQuotation(theirs, 1, 200);
        long nothing = insertOrder(insertUser("none"), "2026-02-01", "SENT", 100, "EUR", acme, "T1");
        insertQuotation(nothing, 1, 90);

        assertThat(repository.loadRankings(me, YEAR).savings()).extracting(RankedPerson::name)
                .containsExactly("other x", "me x");
    }

    @Test
    void should_not_rank_a_single_person() {
        insertOrder(me, "2026-01-05", "SENT", 300, "EUR", acme, "T1");

        assertThat(repository.loadRankings(me, YEAR)).isNull();
    }

    @Test
    void should_measure_how_long_orders_were_open() {
        long first = insertOrder(me, "2026-02-01", "ARCHIVED", 1, "EUR", acme, "T1");
        insertStatus(first, "SETTLED", "2026-02-11");
        insertStatus(first, "ARCHIVED", "2026-05-01");
        long second = insertOrder(me, "2026-03-01", "SETTLED", 1, "EUR", acme, "T1");
        insertStatus(second, "SETTLED", "2026-03-21");
        long waiting = insertOrder(me, "2026-04-01", "SENT", 1, "EUR", acme, "T1");
        insertOrder(me, "2026-05-01", "COMPLETED", 1, "EUR", acme, "T1");
        insertOrder(me, "2026-01-01", "REJECTED", 1, "EUR", acme, "T1");
        // settled without history, for example migrated from the old system
        insertOrder(me, "2026-01-02", "SETTLED", 1, "EUR", acme, "T1");

        Open open = repository.loadOpen(me, YEAR, LocalDateTime.of(2026, 5, 11, 0, 0));

        assertThat(open.averageDays()).isEqualTo(15.0);
        assertThat(open.longestOrder().id()).isEqualTo(second);
        assertThat(open.longestOrder().days()).isEqualTo(20.0);
        assertThat(open.openCount()).isEqualTo(2);
        assertThat(open.oldestOrder().id()).isEqualTo(waiting);
        assertThat(open.oldestOrder().days()).isEqualTo(40.0);
    }

    @Test
    void should_return_no_open_times_without_orders() {
        Open open = repository.loadOpen(me, YEAR, LocalDateTime.of(2026, 5, 11, 0, 0));

        assertThat(open).isEqualTo(new Open(null, null, 0, null));
    }

    @Test
    void should_find_the_order_with_the_most_mails() {
        long few = insertOrder(me, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        long many = insertOrder(me, "2026-02-02", "SENT", 1, "EUR", acme, "T1");
        insertMails(few, 1);
        insertMails(many, 4);

        Usage usage = repository.loadUsage(me, YEAR, 2026);

        assertThat(usage.mostMailedOrder()).isEqualTo(new CountedOrder(many, "Order 2026-02-02", 4));
    }

    @Test
    void should_count_only_finished_searches() {
        insertSearch(me, "mon", "2026-03-01 10:00:00");
        insertSearch(me, "monitor", "2026-03-01 10:00:02");
        insertSearch(me, "monitor", "2026-03-01 10:00:04"); // next page of the same search
        insertSearch(me, "Monitor ", "2026-03-02 10:00:00");
        insertSearch(me, "kabel", "2026-03-03 10:00:00");
        insertSearch(me, "kabel", "2025-03-03 10:00:00");
        insertSearch(insertUser("other"), "geheim", "2026-04-01 10:00:00");

        Usage usage = repository.loadUsage(me, YEAR, 2026);

        assertThat(usage.searchCount()).isEqualTo(3);
        assertThat(usage.topSearch()).isEqualTo(new Ranked("monitor", 2));
    }

    @Test
    void should_read_the_time_and_requests_of_the_year() {
        insertPreference("TRACKING_DATA", "{\"year\": 2026, \"requests\": 500, \"errors\": 1, \"totalTime\": 7200000}");
        insertPreference("TRACKING_DATA", "{\"year\": 2025, \"requests\": 9, \"errors\": 1, \"totalTime\": 9}");
        insertPreference("ORDER_PRESETS", "{\"label\": \"a\"}");
        insertPreference("ORDER_PRESETS", "{\"label\": \"b\"}");

        Usage usage = repository.loadUsage(me, YEAR, 2026);

        assertThat(usage.toolTimeMs()).isEqualTo(7200000L);
        assertThat(usage.requestCount()).isEqualTo(500L);
        assertThat(usage.savedFilterCount()).isEqualTo(2);
    }

    @Test
    void should_ignore_recorded_times_of_users_who_disabled_tracking() {
        insertPreference("TRACKING_DATA", "{\"year\": 2026, \"requests\": 500, \"errors\": 1, \"totalTime\": 7200000}");
        insertPreference("TRACKING_SETTINGS", "{\"disableTracking\": true}");

        Usage usage = repository.loadUsage(me, YEAR, 2026);

        assertThat(usage.toolTimeMs()).isNull();
        assertThat(usage.requestCount()).isNull();
    }

    @Test
    void should_return_empty_usage_without_any_data() {
        assertThat(repository.loadUsage(me, YEAR, 2026)).isEqualTo(new Usage(null, 0, null, null, null, 0));
    }

    @Test
    void should_cross_weekday_and_german_hour() {
        // a Wednesday
        insertOrder(me, "2026-01-14 08:30", "SENT", 1, "EUR", acme, "T1");
        insertOrder(me, "2026-01-14 08:45", "SENT", 1, "EUR", acme, "T1");
        insertOrder(me, "2026-01-15", "SENT", 1, "EUR", acme, "T1");

        List<List<Long>> matrix = repository.loadActivity(me, YEAR).ordersPerWeekdayHour();

        int hour = LocalDateTime.of(2026, 1, 14, 8, 30).atZone(ZoneId.systemDefault())
                .withZoneSameInstant(ZoneId.of("Europe/Berlin")).getHour();
        assertThat(matrix).hasSize(7).allSatisfy(row -> assertThat(row).hasSize(24));
        assertThat(matrix.get(2).get(hour)).isEqualTo(2);
        assertThat(matrix.stream().flatMap(List::stream).mapToLong(Long::longValue).sum()).isEqualTo(2);
    }

    @Test
    void should_count_status_changes_without_the_initial_status() {
        long busy = insertOrder(me, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        insertStatus(busy, "IN_PROGRESS", "2026-02-01");
        insertStatus(busy, "COMPLETED", "2026-02-02");
        insertStatus(busy, "IN_PROGRESS", "2026-02-03");
        insertStatus(busy, "COMPLETED", "2026-02-04");
        long calm = insertOrder(me, "2026-02-01", "COMPLETED", 1, "EUR", acme, "T1");
        insertStatus(calm, "IN_PROGRESS", "2026-02-01");
        insertStatus(calm, "COMPLETED", "2026-02-02");
        long untouched = insertOrder(me, "2026-02-01", "IN_PROGRESS", 1, "EUR", acme, "T1");
        insertStatus(untouched, "IN_PROGRESS", "2026-02-01");

        Activity activity = repository.loadActivity(me, YEAR);

        assertThat(activity.statusChangeCount()).isEqualTo(4);
        assertThat(activity.mostChangedOrders()).containsExactly(
                new CountedOrder(busy, "Order 2026-02-01", 3), new CountedOrder(calm, "Order 2026-02-01", 1));
    }

    @Test
    void should_count_each_kind_of_approval() {
        long first = insertOrder(me, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        long second = insertOrder(me, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        jdbc.update("INSERT INTO migrated_data.approvals(order_id, flag_edv_permission, flag_media_permission) VALUES (?, true, true), (?, true, null)",
                first, second);

        assertThat(repository.loadActivity(me, YEAR).approvals()).containsExactly(2L, 0L, 0L, 0L, 0L, 1L);
    }

    @Test
    void should_count_each_reason_for_choosing_a_supplier() {
        long first = insertOrder(me, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        long second = insertOrder(me, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        jdbc.update("UPDATE migrated_data.\"order\" SET flag_decision_cheapest_offer = true WHERE id IN (?, ?)", first, second);
        jdbc.update("UPDATE migrated_data.\"order\" SET flag_decision_other_reasons = true WHERE id = ?", second);

        assertThat(repository.loadActivity(me, YEAR).reasons()).containsExactly(2L, 0L, 0L, 0L, 0L, 1L);
    }

    @Test
    void should_count_orders_exported_to_insy_once() {
        long exported = insertOrder(me, "2026-02-01", "SETTLED", 1, "EUR", acme, "T1");
        insertItem(exported, 1, "a", 1);
        insertItem(exported, 2, "b", 1);
        long local = insertOrder(me, "2026-02-01", "SETTLED", 1, "EUR", acme, "T1");
        insertItem(local, 1, "a", 1);
        jdbc.update("UPDATE migrated_data.item SET migrated_to_insy = true WHERE order_id = ?", exported);

        assertThat(repository.loadActivity(me, YEAR).insyOrderCount()).isEqualTo(1);
    }

    @Test
    void should_name_whom_the_orders_were_for_except_oneself() {
        long prof = insertPerson("Prof", "x@wrap.test");
        long myself = insertPerson("Other name", "ME@wrap.test");
        for (int i = 0; i < 2; i++) {
            insertOrderFor(me, prof);
        }
        insertOrderFor(me, myself);
        insertOrderFor(me, insertPerson("Lab", null));

        assertThat(repository.loadActivity(me, YEAR).recipients())
                .containsExactly(new Ranked("Prof x", 2), new Ranked("Lab x", 1));
    }

    @Test
    void should_return_empty_activity_without_orders() {
        Activity activity = repository.loadActivity(me, YEAR);

        assertThat(activity.statusChangeCount()).isZero();
        assertThat(activity.mostChangedOrders()).isEmpty();
        assertThat(activity.approvals()).containsExactly(0L, 0L, 0L, 0L, 0L, 0L);
        assertThat(activity.reasons()).containsExactly(0L, 0L, 0L, 0L, 0L, 0L);
        assertThat(activity.recipients()).isEmpty();
    }

    @Test
    void should_rank_pairs_of_orderer_and_recipient() {
        long other = insertUser("other");
        long prof = insertPerson("Prof", "p@wrap.test");
        insertOrderFor(me, prof);
        insertOrderFor(other, prof);
        insertOrderFor(other, prof);
        insertOrderFor(other, insertPerson("Self", "other@wrap.test"));

        assertThat(repository.loadRankings(me, YEAR).pairs()).containsExactly(
                new RankedPerson(1, "other x für Prof x", new BigDecimal("2"), false),
                new RankedPerson(2, "me x für Prof x", new BigDecimal("1"), true));
    }

    @Test
    void should_rank_status_changes_per_order_and_insy_exports() {
        long other = insertUser("other");
        long mine = insertOrder(me, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        insertStatus(mine, "IN_PROGRESS", "2026-02-01");
        insertStatus(mine, "COMPLETED", "2026-02-02");
        long theirs = insertOrder(other, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        for (String status : List.of("IN_PROGRESS", "COMPLETED", "APPROVED", "SENT")) {
            insertStatus(theirs, status, "2026-02-02");
        }
        insertItem(theirs, 1, "a", 1);
        jdbc.update("UPDATE migrated_data.item SET migrated_to_insy = true WHERE order_id = ?", theirs);

        Rankings rankings = repository.loadRankings(me, YEAR);

        assertThat(rankings.statusChanges()).containsExactly(
                new RankedPerson(1, "other x", new BigDecimal("3.0"), false),
                new RankedPerson(2, "me x", new BigDecimal("1.0"), true));
        assertThat(rankings.insy()).containsExactly(new RankedPerson(1, "other x", new BigDecimal("1"), false));
    }

    @Test
    void should_build_matrices_of_approvals_and_reasons_for_everyone() {
        long other = insertUser("other");
        insertUser("without orders");
        long mine = insertOrder(me, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        long theirs = insertOrder(other, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        jdbc.update("INSERT INTO migrated_data.approvals(order_id, flag_edv_permission, flag_furniture_room) VALUES (?, true, null), (?, true, true)",
                mine, theirs);
        jdbc.update("UPDATE migrated_data.\"order\" SET flag_decision_sole_supplier = true WHERE id = ?", mine);

        Rankings rankings = repository.loadRankings(me, YEAR);

        assertThat(rankings.approvals()).containsExactly(
                new PersonCounts("other x", List.of(1L, 0L, 1L, 0L, 0L, 0L), false),
                new PersonCounts("me x", List.of(1L, 0L, 0L, 0L, 0L, 0L), true));
        assertThat(rankings.reasons()).containsExactly(
                new PersonCounts("me x", List.of(0L, 0L, 1L, 0L, 0L, 0L), true));
    }

    @Test
    void should_count_orders_by_current_status_for_me_and_for_everyone() {
        insertOrder(me, "2026-02-01", "IN_PROGRESS", null, null, null, "T1");
        insertOrder(me, "2026-02-01", "SETTLED", 1, "EUR", acme, "T1");
        insertOrder(me, "2026-02-01", "SETTLED", 1, "EUR", acme, "T1");
        insertOrder(me, "2026-02-01", "DELETED", 1, "EUR", acme, "T1");
        insertOrder(insertUser("other"), "2026-02-01", "SENT", 1, "EUR", acme, "T1");

        List<Long> mine = List.of(1L, 0L, 0L, 0L, 0L, 0L, 0L, 2L, 0L);
        assertThat(repository.loadActivity(me, YEAR).statuses()).isEqualTo(mine);
        assertThat(repository.loadRankings(me, YEAR).statuses()).containsExactly(
                new PersonCounts("me x", mine, true),
                new PersonCounts("other x", List.of(0L, 0L, 0L, 0L, 0L, 0L, 1L, 0L, 0L), false));
    }

    @Test
    void should_cover_every_status_that_is_counted() {
        for (OrderStatus status : OrderStatus.values()) {
            insertOrder(me, "2026-02-01", status.name(), 1, "EUR", acme, "T1");
        }

        assertThat(repository.loadActivity(me, YEAR).statuses()).containsOnly(1L)
                .hasSize(OrderStatus.values().length - 1);
    }

    private long insertPerson(String name, String email) {
        return jdbc.queryForObject(
                "INSERT INTO migrated_data.person(name, surname, email, gender) VALUES (?, 'x', ?, 'd') RETURNING id",
                Long.class, name, email);
    }

    private void insertOrderFor(long owner, long person) {
        long order = insertOrder(owner, "2026-02-01", "SENT", 1, "EUR", acme, "T1");
        jdbc.update("UPDATE migrated_data.\"order\" SET delivery_person_id = ? WHERE id = ?", person, order);
    }

    private void insertSearch(long user, String query, String time) {
        jdbc.update("""
                INSERT INTO migrated_data.search_log(query, result_count, user_id, searched_at)
                VALUES (?, 1, ?, ?::timestamp AT TIME ZONE current_setting('TimeZone'))
                """, query, user, time);
    }

    private void insertPreference(String type, String json) {
        jdbc.update("INSERT INTO migrated_data.user_preferences(user_id, preference_type, preferences) VALUES (?, ?, ?::jsonb)",
                me, type, json);
    }

    private long insertUser(String name) {
        return jdbc.queryForObject(
                "INSERT INTO migrated_data.\"user\"(email, name, surname) VALUES (?, ?, 'x') RETURNING id", Long.class,
                name + "@wrap.test", name);
    }

    private int insertSupplier(String name) {
        return jdbc.queryForObject("INSERT INTO migrated_data.supplier(name) VALUES (?) RETURNING id", Integer.class,
                name);
    }

    private long insertOrder(long owner, String date, String status, Integer price, String currency, Integer supplier,
            String costCenter) {
        return jdbc.queryForObject("""
                INSERT INTO migrated_data."order"(owner_user_id, created_date, status, quote_price, currency_short,
                    supplier_id, primary_cost_center_id, content_description)
                VALUES (?, ?::timestamp, ?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, owner, date, status, price, currency, supplier, costCenter, "Order " + date);
    }

    private void insertItem(long order, int id, String name, int quantity) {
        jdbc.update("""
                INSERT INTO migrated_data.item(order_id, item_id, name, quantity, price_per_unit, migrated_to_insy, vat_value)
                VALUES (?, ?, ?, ?, 1, false, 19)
                """, order, id, name, quantity);
    }

    private void insertStatus(long order, String status, String date) {
        jdbc.update("INSERT INTO migrated_data.order_status_history(order_id, status, \"timestamp\") VALUES (?, ?, ?::timestamp)",
                order, status, date);
    }

    private void insertQuotation(long order, int index, int price) {
        jdbc.update("""
                INSERT INTO migrated_data.quotation(order_id, index, price, quote_date, company_name, company_city)
                VALUES (?, ?, ?, now(), 'x', 'y')
                """, order, index, price);
    }

    private void insertMails(long order, int count) {
        jdbc.update("""
                INSERT INTO migrated_data.user_preferences(user_id, preference_type, preferences)
                VALUES (?, 'MAILS_SENT', jsonb_build_object('orderId', ?::bigint, 'mailCount', ?::int))
                """, me, order, count);
    }
}
