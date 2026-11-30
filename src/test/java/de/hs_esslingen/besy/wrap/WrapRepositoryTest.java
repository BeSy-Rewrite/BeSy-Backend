package de.hs_esslingen.besy.wrap;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;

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
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Money;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Own;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Place;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Ranked;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Rankings;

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
    void should_rank_me_among_at_least_five_participants() {
        insertOrder(me, "2026-01-05", "SENT", 300, "EUR", acme, "T1");
        insertOrder(me, "2026-01-06", "SENT", 1, "EUR", acme, "T1");
        for (int i = 0; i < 4; i++) {
            long other = insertUser("other" + i);
            for (int n = 0; n <= i; n++) {
                insertOrder(other, "2026-01-05", "SENT", 100, "EUR", bolt, "T2");
            }
        }

        Rankings rankings = repository.loadRankings(me, YEAR);

        // others have 1, 2, 3 and 4 orders, I have 2
        assertThat(rankings.orders()).isEqualTo(new Place(3, 5));
        assertThat(rankings.volume()).isEqualTo(new Place(2, 5));
        assertThat(rankings.speed()).isNull();
        assertThat(rankings.participantCount()).isEqualTo(5);
        assertThat(rankings.orderCount()).isEqualTo(12);
        assertThat(rankings.suppliers()).containsExactly(new Ranked("Bolt", 10), new Ranked("Acme", 2));
        assertThat(rankings.costCenters()).containsExactly(new Ranked("Werkstatt", 10), new Ranked("Labor", 2));
    }

    @Test
    void should_hide_all_rankings_below_five_participants() {
        insertOrder(me, "2026-01-05", "SENT", 300, "EUR", acme, "T1");
        for (int i = 0; i < 3; i++) {
            insertOrder(insertUser("other" + i), "2026-01-05", "SENT", 100, "EUR", bolt, "T2");
        }

        assertThat(repository.loadRankings(me, YEAR)).isNull();
    }

    @Test
    void should_not_place_a_user_who_did_not_take_part() {
        for (int i = 0; i < 5; i++) {
            insertOrder(insertUser("other" + i), "2026-01-05", "SENT", 100, "EUR", bolt, "T2");
        }

        assertThat(repository.loadRankings(me, YEAR).orders()).isNull();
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
