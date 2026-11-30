package de.hs_esslingen.besy.wrap;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import de.hs_esslingen.besy.enums.OrderStatus;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Activity;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.BiggestOrder;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.CountedOrder;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.FirstOrder;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Money;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Open;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Own;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.PersonCounts;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Ranked;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.RankedPerson;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Rankings;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.TimedOrder;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Usage;
import lombok.RequiredArgsConstructor;

/**
 * Read-only aggregations for the year in review. Orders count by creation date, deleted orders never count.
 * Amounts only include orders that were at least approved and are never added up across currencies.
 */
@Repository
@RequiredArgsConstructor
public class WrapRepository {

    private static final int MIN_PARTICIPANTS = 2;
    private static final int MAX_ITEMS = 50;
    private static final int MAX_PAIRS = 50;
    private static final int UNLIMITED = Integer.MAX_VALUE;

    private static final int TOP_OWN = 3;
    private static final int TOP_RECIPIENTS = 5;

    /** Opens a CTE list: {@code o} holds all orders of the period, {@code mine} those of the user. */
    private static final String ORDERS = """
            WITH o AS (
                SELECT *, status IN ('APPROVED', 'SENT', 'SETTLED', 'ARCHIVED') AS approved,
                       coalesce(currency_short, 'EUR') AS cur
                FROM migrated_data."order"
                WHERE status <> 'DELETED' AND created_date >= :from AND created_date < :to
            ), mine AS (
                SELECT * FROM o WHERE owner_user_id = :user
            ), sent AS (
                SELECT h.order_id, min(h."timestamp") AS sent_at
                FROM migrated_data.order_status_history h
                WHERE h.status = 'SENT'
                GROUP BY h.order_id
            ), timed AS (
                SELECT o.id, o.owner_user_id, o.content_description AS label,
                       round((extract(epoch FROM sent.sent_at - o.created_date) / 86400)::numeric, 1)::float8 AS days
                FROM o JOIN sent ON sent.order_id = o.id
                WHERE sent.sent_at >= o.created_date
            ), saved AS (
                SELECT o.owner_user_id, greatest(q.highest - o.quote_price, 0) AS amount
                FROM o JOIN (
                    SELECT order_id, max(price) AS highest FROM migrated_data.quotation GROUP BY order_id
                ) q ON q.order_id = o.id
                WHERE o.approved AND o.cur = 'EUR' AND o.quote_price > 0
            ), changes AS (
                SELECT o.id AS order_id, o.owner_user_id, greatest(count(h.id) - 1, 0) AS n
                FROM o JOIN migrated_data.order_status_history h ON h.order_id = o.id
                GROUP BY o.id, o.owner_user_id
            ), exported AS (
                SELECT o.id AS order_id, o.owner_user_id FROM o
                WHERE EXISTS (SELECT 1 FROM migrated_data.item i WHERE i.order_id = o.id AND i.migrated_to_insy)
            ), recipients AS (
                SELECT o.owner_user_id, p.id AS person_id, concat_ws(' ', p.name, p.surname) AS recipient
                FROM o JOIN migrated_data.person p ON p.id = o.delivery_person_id
                JOIN migrated_data."user" u ON u.id = o.owner_user_id
                WHERE lower(p.email) IS DISTINCT FROM lower(u.email)
                  AND (lower(p.name), lower(p.surname)) IS DISTINCT FROM (lower(u.name), lower(u.surname))
            )
            """;

    private static final List<String> APPROVALS = List.of("a.flag_edv_permission", "a.flag_furniture_permission",
            "a.flag_furniture_room", "a.flag_investment_room", "a.flag_investment_structural_measures",
            "a.flag_media_permission");
    private static final List<String> REASONS = List.of("flag_decision_cheapest_offer",
            "flag_decision_most_economical_offer", "flag_decision_sole_supplier", "flag_decision_contract_partner",
            "flag_decision_preferred_supplier_list", "flag_decision_other_reasons");

    /** Every status except deleted, which is never counted. */
    private static final List<String> STATUSES = Stream.of(OrderStatus.IN_PROGRESS, OrderStatus.COMPLETED,
            OrderStatus.APPROVALS_RECEIVED, OrderStatus.DEKAN_PENDING, OrderStatus.APPROVED, OrderStatus.REJECTED,
            OrderStatus.SENT, OrderStatus.SETTLED, OrderStatus.ARCHIVED)
            .map(status -> "status = '" + status + "'").toList();

    /** Creation dates are stored in the time zone of the server, which is usually UTC in a container. */
    private static final String GERMAN_TIME = "(created_date AT TIME ZONE :serverZone AT TIME ZONE 'Europe/Berlin')";

    /**
     * The search runs while typing and again for every page, and each run is logged. Only the last entry of such a
     * series is a search somebody actually wanted.
     */
    private static final String SEARCHES = """
            WITH log AS (
                SELECT lower(trim(query)) AS term, searched_at,
                       lead(lower(trim(query))) OVER w AS next_term, lead(searched_at) OVER w AS next_at
                FROM migrated_data.search_log
                WHERE user_id = :user AND searched_at >= :from AND searched_at < :to
                WINDOW w AS (ORDER BY searched_at, id)
            ), finished AS (
                SELECT term FROM log
                WHERE next_term IS NULL OR NOT starts_with(next_term, term) OR next_at > searched_at + interval '10 seconds'
            )
            """;

    private static final RowMapper<Ranked> RANKED = (rs, i) -> new Ranked(rs.getString("name"), rs.getLong("count"));
    private static final RowMapper<RankedPerson> RANKED_PERSON = (rs, i) -> new RankedPerson(rs.getLong("place"),
            rs.getString("name"), rs.getBigDecimal("score"), rs.getBoolean("me"));
    private static final RowMapper<CountedOrder> COUNTED_ORDER = (rs, i) -> new CountedOrder(rs.getLong("id"),
            rs.getString("label"), rs.getLong("count"));
    private static final RowMapper<TimedOrder> TIMED = (rs, i) -> new TimedOrder(rs.getLong("id"),
            rs.getString("label"), rs.getDouble("days"));

    private final NamedParameterJdbcTemplate jdbc;

    public List<Integer> findYears(long userId) {
        return jdbc.queryForList("""
                SELECT DISTINCT extract(year FROM created_date)::int AS year
                FROM migrated_data."order"
                WHERE owner_user_id = :user AND status <> 'DELETED'
                ORDER BY year DESC
                """, new MapSqlParameterSource("user", userId), Integer.class);
    }

    public Own loadOwn(long userId, WrapPeriod period) {
        MapSqlParameterSource params = params(userId, period);
        return new Own(
                count("FROM mine", params),
                count("FROM mine WHERE status = 'IN_PROGRESS'", params),
                count("FROM mine WHERE status IN ('SENT', 'SETTLED', 'ARCHIVED')", params),
                count("FROM mine JOIN migrated_data.item i ON i.order_id = mine.id", params),
                itemQuantity(params),
                histogram("mine", "month", 12, params),
                histogram("mine", "isodow", 7, params),
                ordersPerHour(params),
                volume(params),
                first("SELECT id, content_description, created_date::date AS day FROM mine ORDER BY created_date, id LIMIT 1",
                        params,
                        (rs, i) -> new FirstOrder(rs.getLong("id"), rs.getString("content_description"),
                                rs.getDate("day").toLocalDate())),
                suppliers("mine", TOP_OWN, params),
                count("FROM (SELECT DISTINCT supplier_id FROM mine WHERE supplier_id IS NOT NULL) s", params),
                newSuppliers(params),
                costCenters("mine", TOP_OWN, params),
                items("mine", "sum(i.quantity)", 1, TOP_OWN, params),
                biggestOrder(params),
                first("SELECT * FROM timed WHERE owner_user_id = :user ORDER BY days, id LIMIT 1", params, TIMED),
                first("SELECT * FROM timed WHERE owner_user_id = :user ORDER BY days DESC, id LIMIT 1", params, TIMED),
                jdbc.queryForObject(
                        ORDERS + "SELECT round(avg(days)::numeric, 1)::float8 FROM timed WHERE owner_user_id = :user",
                        params, Double.class),
                count("FROM mine JOIN migrated_data.quotation q ON q.order_id = mine.id", params),
                savings(params),
                count("FROM mine JOIN migrated_data.documents d ON d.order_id = mine.id AND d.deleted_at IS NULL", params),
                mailCount(params));
    }

    public long countOrders(long userId, WrapPeriod period) {
        return count("FROM mine", params(userId, period));
    }

    public Activity loadActivity(long userId, WrapPeriod period) {
        MapSqlParameterSource params = params(userId, period);
        List<List<Long>> weekdayHours = new ArrayList<>();
        for (int day = 0; day < 7; day++) {
            weekdayHours.add(new ArrayList<>(Collections.nCopies(24, 0L)));
        }
        jdbc.query(ORDERS + "SELECT extract(isodow FROM %s)::int AS day, extract(hour FROM %s)::int AS hour, count(*) AS n"
                .formatted(GERMAN_TIME, GERMAN_TIME) + " FROM mine WHERE created_date::time <> '00:00' GROUP BY day, hour",
                params, rs -> {
                    weekdayHours.get(rs.getInt("day") - 1).set(rs.getInt("hour"), rs.getLong("n"));
                });
        return new Activity(
                weekdayHours,
                count("FROM changes JOIN mine ON mine.id = changes.order_id", "coalesce(sum(changes.n), 0)", params),
                jdbc.query(ORDERS + """
                        SELECT mine.id, mine.content_description AS label, changes.n AS count
                        FROM changes JOIN mine ON mine.id = changes.order_id
                        WHERE changes.n > 0 ORDER BY count DESC, mine.id LIMIT
                        """ + TOP_OWN, params, COUNTED_ORDER),
                flags("FROM mine JOIN migrated_data.approvals a ON a.order_id = mine.id", APPROVALS, params),
                flags("FROM mine", REASONS, params),
                count("FROM exported JOIN mine ON mine.id = exported.order_id", params),
                flags("FROM mine", STATUSES, params),
                jdbc.query(ORDERS + """
                        SELECT recipient AS name, count(*) AS count FROM recipients WHERE owner_user_id = :user
                        GROUP BY person_id, recipient ORDER BY count DESC, recipient LIMIT
                        """ + TOP_RECIPIENTS, params, RANKED));
    }

    public Open loadOpen(long userId, WrapPeriod period, LocalDateTime now) {
        MapSqlParameterSource params = params(userId, period).addValue("now", now);
        String closed = """
                , closed AS (
                    SELECT mine.id, mine.content_description AS label, %s AS days
                    FROM mine JOIN (
                        SELECT order_id, min("timestamp") AS closed_at FROM migrated_data.order_status_history
                        WHERE status IN ('SETTLED', 'ARCHIVED') GROUP BY order_id
                    ) c ON c.order_id = mine.id
                    WHERE mine.status IN ('SETTLED', 'ARCHIVED') AND c.closed_at >= mine.created_date
                )
                """.formatted(days("c.closed_at"));
        String waiting = " FROM mine WHERE status NOT IN ('SETTLED', 'ARCHIVED', 'REJECTED') AND created_date <= :now";
        return new Open(
                jdbc.queryForObject(ORDERS + closed + "SELECT round(avg(days)::numeric, 1)::float8 FROM closed", params,
                        Double.class),
                first(closed + "SELECT * FROM closed ORDER BY days DESC, id LIMIT 1", params, TIMED),
                count(waiting, params),
                first("SELECT id, content_description AS label, " + days(":now::timestamp") + " AS days" + waiting
                        + " ORDER BY created_date, id LIMIT 1", params, TIMED));
    }

    public Usage loadUsage(long userId, WrapPeriod period, int year) {
        MapSqlParameterSource params = params(userId, period).addValue("year", year);
        Ranked topSearch = jdbc.query(SEARCHES + """
                SELECT term AS name, count(*) AS count FROM finished GROUP BY term ORDER BY count DESC, term LIMIT 1
                """, params, RANKED).stream().findFirst().orElse(null);
        return new Usage(
                first("""
                        SELECT mine.id, mine.content_description AS label, sum((p.preferences ->> 'mailCount')::int) AS count
                        FROM migrated_data.user_preferences p JOIN mine ON mine.id = (p.preferences ->> 'orderId')::bigint
                        WHERE p.user_id = :user AND p.preference_type = 'MAILS_SENT'
                        GROUP BY mine.id, label HAVING sum((p.preferences ->> 'mailCount')::int) > 0
                        ORDER BY count DESC, mine.id LIMIT 1
                        """, params,
                        COUNTED_ORDER),
                jdbc.queryForObject(SEARCHES + "SELECT count(*) FROM finished", params, Long.class),
                topSearch,
                tracked("totalTime", params),
                tracked("requests", params),
                jdbc.queryForObject("""
                        SELECT count(*) FROM migrated_data.user_preferences
                        WHERE user_id = :user AND preference_type = 'ORDER_PRESETS'
                        """, params, Long.class));
    }

    /** @return {@code null} if nobody else created an order in the period */
    public Rankings loadRankings(long userId, WrapPeriod period) {
        MapSqlParameterSource params = params(userId, period);
        long participants = count(
                "FROM (SELECT DISTINCT owner_user_id FROM o WHERE owner_user_id IS NOT NULL) p", params);
        if (participants < MIN_PARTICIPANTS) {
            return null;
        }
        return new Rankings(
                people("SELECT owner_user_id, count(*) AS score FROM o GROUP BY owner_user_id", "DESC", params),
                people("""
                        SELECT o.owner_user_id, sum(i.quantity) AS score
                        FROM o JOIN migrated_data.item i ON i.order_id = o.id GROUP BY o.owner_user_id
                        """, "DESC", params),
                people("""
                        SELECT owner_user_id, sum(quote_price) AS score
                        FROM o WHERE approved AND cur = 'EUR' AND quote_price > 0 GROUP BY owner_user_id
                        """, "DESC", params),
                people("""
                        SELECT owner_user_id, sum(amount) AS score
                        FROM saved GROUP BY owner_user_id HAVING sum(amount) > 0
                        """, "DESC", params),
                people("SELECT owner_user_id, round(avg(days)::numeric, 1) AS score FROM timed GROUP BY owner_user_id",
                        "ASC", params),
                pairs(params),
                people("SELECT owner_user_id, round(avg(n), 1) AS score FROM changes GROUP BY owner_user_id HAVING sum(n) > 0",
                        "DESC", params),
                people("SELECT owner_user_id, count(*) AS score FROM exported GROUP BY owner_user_id", "DESC", params),
                matrix("FROM o JOIN migrated_data.approvals a ON a.order_id = o.id", APPROVALS, params),
                matrix("FROM o", REASONS, params),
                matrix("FROM o", STATUSES, params),
                participants,
                count("FROM o", params),
                histogram("o", "month", 12, params),
                suppliers("o", UNLIMITED, params),
                costCenters("o", UNLIMITED, params),
                // an article only one order contains says more about that order than about the faculty
                items("o", "count(DISTINCT o.id)", 2, MAX_ITEMS, params));
    }

    private static String days(String end) {
        return "round((extract(epoch FROM " + end + " - created_date) / 86400)::numeric, 1)::float8";
    }

    private Long tracked(String field, MapSqlParameterSource params) {
        return jdbc.queryForObject("""
                SELECT sum((preferences ->> '%s')::numeric)::bigint FROM migrated_data.user_preferences
                WHERE user_id = :user AND preference_type = 'TRACKING_DATA' AND preferences ->> 'year' = :year::text
                  AND NOT EXISTS (
                    SELECT 1 FROM migrated_data.user_preferences settings
                    WHERE settings.user_id = :user AND settings.preference_type = 'TRACKING_SETTINGS'
                      AND settings.preferences ->> 'disableTracking' = 'true')
                """.formatted(field), params, Long.class);
    }

    private static MapSqlParameterSource params(long userId, WrapPeriod period) {
        return new MapSqlParameterSource("user", userId)
                .addValue("from", period.from().atStartOfDay())
                .addValue("to", period.to().atStartOfDay())
                .addValue("serverZone", ZoneId.systemDefault().getId());
    }

    private long count(String from, MapSqlParameterSource params) {
        return jdbc.queryForObject(ORDERS + "SELECT count(*) " + from, params, Long.class);
    }

    private long count(String from, String expression, MapSqlParameterSource params) {
        return jdbc.queryForObject(ORDERS + "SELECT " + expression + " " + from, params, Long.class);
    }

    private static String flagCounts(List<String> flags) {
        return flags.stream().map(flag -> "count(*) FILTER (WHERE " + flag + ")").collect(Collectors.joining(", "));
    }

    private static List<Long> readCounts(ResultSet rs, int firstColumn, int size) throws SQLException {
        List<Long> counts = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            counts.add(rs.getLong(firstColumn + i));
        }
        return counts;
    }

    private List<Long> flags(String from, List<String> flags, MapSqlParameterSource params) {
        return jdbc.queryForObject(ORDERS + "SELECT " + flagCounts(flags) + " " + from, params,
                (rs, i) -> readCounts(rs, 1, flags.size()));
    }

    private List<PersonCounts> matrix(String from, List<String> flags, MapSqlParameterSource params) {
        return jdbc.query(ORDERS + "SELECT concat_ws(' ', u.name, u.surname) AS name, u.id = :user AS me, "
                + flagCounts(flags) + " " + from + " JOIN migrated_data.\"user\" u ON u.id = o.owner_user_id"
                + " GROUP BY u.id, u.name, u.surname ORDER BY name, u.id", params,
                (rs, i) -> new PersonCounts(rs.getString("name"), readCounts(rs, 3, flags.size()), rs.getBoolean("me")))
                .stream()
                .filter(person -> total(person) > 0)
                .sorted(Comparator.comparingLong(WrapRepository::total).reversed())
                .toList();
    }

    private static long total(PersonCounts person) {
        return person.counts().stream().mapToLong(Long::longValue).sum();
    }

    private long itemQuantity(MapSqlParameterSource params) {
        return jdbc.queryForObject(ORDERS + """
                SELECT coalesce(sum(i.quantity), 0)
                FROM mine JOIN migrated_data.item i ON i.order_id = mine.id
                """, params, Long.class);
    }

    private List<Long> histogram(String source, String field, int size, MapSqlParameterSource params) {
        List<Long> result = new ArrayList<>(Collections.nCopies(size, 0L));
        jdbc.query(ORDERS + "SELECT extract(" + field + " FROM created_date)::int AS bucket, count(*) AS n FROM "
                + source + " GROUP BY bucket", params,
                rs -> {
                    result.set(rs.getInt("bucket") - 1, rs.getLong("n"));
                });
        return result;
    }

    /** Orders created at exactly midnight were taken over from the old system without a time. */
    private List<Long> ordersPerHour(MapSqlParameterSource params) {
        List<Long> result = new ArrayList<>(Collections.nCopies(24, 0L));
        jdbc.query(ORDERS + "SELECT extract(hour FROM " + GERMAN_TIME + ")::int AS hour, count(*) AS n"
                + " FROM mine WHERE created_date::time <> '00:00' GROUP BY hour", params, rs -> {
                    result.set(rs.getInt("hour"), rs.getLong("n"));
                });
        return result;
    }

    private List<Money> volume(MapSqlParameterSource params) {
        return jdbc.query(ORDERS + """
                SELECT cur, sum(quote_price) AS total
                FROM mine WHERE approved AND quote_price > 0
                GROUP BY cur ORDER BY count(*) DESC, cur
                """, params, (rs, i) -> new Money(rs.getString("cur"), rs.getBigDecimal("total")));
    }

    /** The biggest order in the currency most orders use, because amounts in different currencies do not compare. */
    private BiggestOrder biggestOrder(MapSqlParameterSource params) {
        return first("""
                SELECT id, content_description, quote_price, cur
                FROM mine
                WHERE approved AND quote_price > 0 AND cur = (
                    SELECT cur FROM mine WHERE approved AND quote_price > 0
                    GROUP BY cur ORDER BY count(*) DESC, cur LIMIT 1)
                ORDER BY quote_price DESC, id LIMIT 1
                """, params, (rs, i) -> new BiggestOrder(rs.getLong("id"), rs.getString("content_description"),
                rs.getBigDecimal("quote_price"), rs.getString("cur")));
    }

    private List<Ranked> suppliers(String source, int limit, MapSqlParameterSource params) {
        return jdbc.query(ORDERS + "SELECT s.name, count(*) AS count FROM " + source + """
                 x JOIN migrated_data.supplier s ON s.id = x.supplier_id
                GROUP BY s.id, s.name ORDER BY count DESC, s.name LIMIT
                """ + limit, params, RANKED);
    }

    private List<String> newSuppliers(MapSqlParameterSource params) {
        return jdbc.queryForList(ORDERS + """
                SELECT DISTINCT s.name
                FROM mine JOIN migrated_data.supplier s ON s.id = mine.supplier_id
                WHERE NOT EXISTS (
                    SELECT 1 FROM migrated_data."order" past
                    WHERE past.owner_user_id = :user AND past.supplier_id = s.id
                      AND past.status <> 'DELETED' AND past.created_date < :from)
                ORDER BY s.name
                """, params, String.class);
    }

    private List<Ranked> costCenters(String source, int limit, MapSqlParameterSource params) {
        return jdbc.query(ORDERS + "SELECT c.name, count(*) AS count FROM " + source + """
                 x JOIN migrated_data.cost_center c ON c.id = x.primary_cost_center_id
                GROUP BY c.id, c.name ORDER BY count DESC, c.name LIMIT
                """ + limit, params, RANKED);
    }

    private List<Ranked> items(String source, String score, int minOrders, int limit, MapSqlParameterSource params) {
        return jdbc.query(ORDERS + "SELECT min(trim(i.name)) AS name, " + score + " AS count FROM " + source
                + " JOIN migrated_data.item i ON i.order_id = " + source + ".id"
                + " WHERE trim(i.name) <> '' GROUP BY lower(trim(i.name))"
                + " HAVING count(DISTINCT i.order_id) >= " + minOrders
                + " ORDER BY count DESC, name LIMIT " + limit, params, RANKED);
    }

    /** Quotations carry no currency, they are entered in euro. */
    private BigDecimal savings(MapSqlParameterSource params) {
        return jdbc.queryForObject(ORDERS
                + "SELECT coalesce(sum(amount), 0) FROM saved WHERE owner_user_id = :user", params, BigDecimal.class);
    }

    private long mailCount(MapSqlParameterSource params) {
        return jdbc.queryForObject(ORDERS + """
                SELECT coalesce(sum((p.preferences ->> 'mailCount')::int), 0)
                FROM migrated_data.user_preferences p JOIN mine ON mine.id = (p.preferences ->> 'orderId')::bigint
                WHERE p.user_id = :user AND p.preference_type = 'MAILS_SENT'
                """, params, Long.class);
    }

    private List<RankedPerson> people(String scores, String direction, MapSqlParameterSource params) {
        return jdbc.query(ORDERS + """
                SELECT rank() OVER (ORDER BY score %s) AS place, concat_ws(' ', u.name, u.surname) AS name, score,
                       u.id = :user AS me
                FROM (%s) scores JOIN migrated_data."user" u ON u.id = scores.owner_user_id
                ORDER BY place, name, u.id
                """.formatted(direction, scores), params,
                RANKED_PERSON);
    }

    private List<RankedPerson> pairs(MapSqlParameterSource params) {
        return jdbc.query(ORDERS + """
                SELECT rank() OVER (ORDER BY count(*) DESC) AS place, count(*) AS score, u.id = :user AS me,
                       concat_ws(' ', u.name, u.surname) || ' für ' || r.recipient AS name
                FROM recipients r JOIN migrated_data."user" u ON u.id = r.owner_user_id
                GROUP BY u.id, u.name, u.surname, r.person_id, r.recipient
                ORDER BY place, name, u.id LIMIT
                """ + MAX_PAIRS, params, RANKED_PERSON);
    }

    private <T> T first(String sql, MapSqlParameterSource params, RowMapper<T> mapper) {
        return jdbc.query(ORDERS + sql, params, mapper).stream().findFirst().orElse(null);
    }
}
