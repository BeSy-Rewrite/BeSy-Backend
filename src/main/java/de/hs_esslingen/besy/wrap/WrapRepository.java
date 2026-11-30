package de.hs_esslingen.besy.wrap;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import de.hs_esslingen.besy.wrap.WrapResponseDTO.BiggestOrder;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.FirstOrder;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Money;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Own;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Place;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Previous;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Ranked;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.Rankings;
import de.hs_esslingen.besy.wrap.WrapResponseDTO.TimedOrder;
import lombok.RequiredArgsConstructor;

/**
 * Read-only aggregations for the year in review. Orders count by creation date, deleted orders never count.
 * Amounts only include orders that were at least approved and are never added up across currencies.
 */
@Repository
@RequiredArgsConstructor
public class WrapRepository {

    /** Below this number of participants a place would reveal too much about the others. */
    static final int MIN_PARTICIPANTS = 5;

    private static final int TOP_OWN = 3;
    private static final int TOP_ALL = 5;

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
            )
            """;

    private static final RowMapper<Ranked> RANKED = (rs, i) -> new Ranked(rs.getString("name"), rs.getLong("count"));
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

    public Previous loadPrevious(long userId, WrapPeriod period) {
        MapSqlParameterSource params = params(userId, period);
        return new Previous(count("FROM mine", params), itemQuantity(params), volume(params));
    }

    /** @return {@code null} with fewer than {@link #MIN_PARTICIPANTS} users who created an order in the period */
    public Rankings loadRankings(long userId, WrapPeriod period) {
        MapSqlParameterSource params = params(userId, period);
        long participants = count(
                "FROM (SELECT DISTINCT owner_user_id FROM o WHERE owner_user_id IS NOT NULL) p", params);
        if (participants < MIN_PARTICIPANTS) {
            return null;
        }
        return new Rankings(
                place("SELECT owner_user_id, count(*) AS score FROM o GROUP BY owner_user_id", params),
                place("""
                        SELECT o.owner_user_id, sum(i.quantity) AS score
                        FROM o JOIN migrated_data.item i ON i.order_id = o.id GROUP BY o.owner_user_id
                        """, params),
                place("""
                        SELECT owner_user_id, sum(quote_price) AS score
                        FROM o WHERE approved AND cur = 'EUR' AND quote_price > 0 GROUP BY owner_user_id
                        """, params),
                place("SELECT owner_user_id, -avg(days) AS score FROM timed GROUP BY owner_user_id", params),
                participants,
                count("FROM o", params),
                histogram("o", "month", 12, params),
                suppliers("o", TOP_ALL, params),
                costCenters("o", TOP_ALL, params),
                // an article only one order contains says more about that order than about the faculty
                items("o", "count(DISTINCT o.id)", 2, TOP_ALL, params));
    }

    private static MapSqlParameterSource params(long userId, WrapPeriod period) {
        return new MapSqlParameterSource("user", userId)
                .addValue("from", period.from().atStartOfDay())
                .addValue("to", period.to().atStartOfDay());
    }

    private long count(String from, MapSqlParameterSource params) {
        return jdbc.queryForObject(ORDERS + "SELECT count(*) " + from, params, Long.class);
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
        return jdbc.queryForObject(ORDERS + """
                SELECT coalesce(sum(greatest(q.highest - mine.quote_price, 0)), 0)
                FROM mine JOIN (
                    SELECT order_id, max(price) AS highest FROM migrated_data.quotation GROUP BY order_id
                ) q ON q.order_id = mine.id
                WHERE mine.approved AND mine.cur = 'EUR' AND mine.quote_price > 0
                """, params, BigDecimal.class);
    }

    private long mailCount(MapSqlParameterSource params) {
        return jdbc.queryForObject(ORDERS + """
                SELECT coalesce(sum((p.preferences ->> 'mailCount')::int), 0)
                FROM migrated_data.user_preferences p JOIN mine ON mine.id = (p.preferences ->> 'orderId')::bigint
                WHERE p.user_id = :user AND p.preference_type = 'MAILS_SENT'
                """, params, Long.class);
    }

    private Place place(String scores, MapSqlParameterSource params) {
        return first("""
                SELECT place, participants FROM (
                    SELECT owner_user_id, rank() OVER (ORDER BY score DESC) AS place, count(*) OVER () AS participants
                    FROM (%s) scores WHERE owner_user_id IS NOT NULL
                ) ranked
                WHERE owner_user_id = :user AND participants >= %d
                """.formatted(scores, MIN_PARTICIPANTS), params,
                (rs, i) -> new Place(rs.getLong("place"), rs.getLong("participants")));
    }

    private <T> T first(String sql, MapSqlParameterSource params, RowMapper<T> mapper) {
        return jdbc.query(ORDERS + sql, params, mapper).stream().findFirst().orElse(null);
    }
}
