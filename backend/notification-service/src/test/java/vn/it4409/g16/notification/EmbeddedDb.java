package vn.it4409.g16.notification;

import java.io.IOException;
import java.io.UncheckedIOException;

import javax.sql.DataSource;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;

/** PostgreSQL thật chạy trong tiến trình test (một lần cho cả JVM), đã chạy migration Flyway. */
public final class EmbeddedDb {

    private static DataSource dataSource;
    private static String jdbcUrl;

    private EmbeddedDb() {
    }

    public static synchronized DataSource dataSource() {
        if (dataSource == null) {
            try {
                EmbeddedPostgres pg = EmbeddedPostgres.start();
                Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                    try {
                        pg.close();
                    } catch (IOException ignored) {
                        // tiến trình đang thoát
                    }
                }));
                dataSource = pg.getPostgresDatabase();
                jdbcUrl = pg.getJdbcUrl("postgres", "postgres");
                Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return dataSource;
    }

    /** JDBC URL (user/password: postgres) để khởi động cả Spring context trên DB này. */
    public static String jdbcUrl() {
        dataSource();
        return jdbcUrl;
    }
}
