package de.hs_esslingen.besy.documents;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

class DocumentsMigrationTest {

        @Test
        void migratesInvoicesIntoDocuments_withCutoffRule() throws Exception {
                try (PostgreSQLContainer<?> pg = new PostgreSQLContainer<>(DockerImageName.parse("postgres:18"))) {
                        pg.start();
                        migrate(pg, MigrationVersion.fromVersion("5"));

                        try (Connection c = DriverManager.getConnection(pg.getJdbcUrl(), pg.getUsername(),
                                        pg.getPassword());
                                        Statement s = c.createStatement()) {
                                s.execute("INSERT INTO migrated_data.cost_center (id, name) VALUES ('CC-1', 'KST 1')");
                                s.execute("""
                                                INSERT INTO migrated_data."order" (id, created_date, content_description, status) VALUES
                                                  (1, '2025-06-01 10:00', 'alt', 'SETTLED'),
                                                  (2, '2026-01-10 10:00', 'neu', 'IN_PROGRESS')
                                                """);
                                s.execute(
                                                """
                                                                INSERT INTO migrated_data.invoice
                                                                  (id, cost_center_id, order_id, price, date, comment, created_date, paperless_id, deleted_at) VALUES
                                                                  ('R-1', 'CC-1', 1, 119.50, '2025-06-02', 'Skonto', '2025-06-03 08:00+00', 42, NULL),
                                                                  ('R-2', 'CC-1', 1,  10.00, '2025-06-04', NULL,     '2025-06-05 08:00+00', NULL, '2025-06-06 08:00+00'),
                                                                  ('R-3', 'CC-1', 2,  20.00, '2026-01-11', '',       '2026-01-12 08:00+00', 7, NULL)
                                                                """);
                        }

                        migrate(pg, MigrationVersion.LATEST);

                        List<String> rows = new ArrayList<>();
                        try (Connection c = DriverManager.getConnection(pg.getJdbcUrl(), pg.getUsername(),
                                        pg.getPassword());
                                        Statement s = c.createStatement();
                                        ResultSet rs = s.executeQuery("""
                                                        SELECT order_id, id, upload_state, paperless_id, comment,
                                                               deleted_at IS NOT NULL AS deleted
                                                        FROM migrated_data.documents ORDER BY order_id, id
                                                        """)) {
                                while (rs.next()) {
                                        rows.add(rs.getLong("order_id") + "/" + rs.getLong("id")
                                                        + "|" + rs.getString("upload_state")
                                                        + "|" + rs.getObject("paperless_id")
                                                        + "|" + rs.getBoolean("deleted")
                                                        + "|" + rs.getString("comment"));
                                }
                        }

                        assertThat(rows).containsExactly(
                                        "1/1|COMPLETED|42|false|Rechnung R-1, 119,50 €, KST CC-1\nSkonto",
                                        "1/2|NONE|null|true|Rechnung R-2, 10,00 €, KST CC-1",
                                        "2/1|COMPLETED|7|false|");
                }
        }

        private static void migrate(PostgreSQLContainer pg, MigrationVersion target) {
                Flyway.configure()
                                .dataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword())
                                .schemas("migrated_data")
                                .defaultSchema("migrated_data")
                                .locations("classpath:db/migration")
                                .target(target)
                                .load()
                                .migrate();
        }
}
