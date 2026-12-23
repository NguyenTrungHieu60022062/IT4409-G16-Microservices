package vn.it4409.g16.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Dữ liệu linh kiện nạp sẵn (V2): đủ danh mục, đặt hàng được ngay và không đụng vào dữ liệu đã có. */
class ComputerPartsSeedTest {

    private static final List<String> CATEGORIES = List.of(
            "CPU", "Mainboard", "RAM", "Card màn hình", "Ổ cứng SSD",
            "Ổ cứng HDD", "Nguồn máy tính", "Vỏ máy tính", "Tản nhiệt CPU", "Quạt tản nhiệt"
    );

    private DriverManagerDataSource dataSource;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:" + UUID.randomUUID()
                        + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
                "sa", "");
        jdbc = new JdbcTemplate(dataSource);
    }

    private void migrate(String target) {
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                .target(MigrationVersion.fromVersion(target)).load().migrate();
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @Test
    void emptyDatabaseGetsPurchasableProductsInEveryCategory() {
        migrate("2");

        for (String category : CATEGORIES) {
            assertThat(count("""
                    SELECT COUNT(*) FROM products p JOIN categories c ON c.id = p.category_id
                    WHERE c.name = ? AND p.status = 'ACTIVE' AND p.price > 0
                    """, category)).as(category).isPositive();
        }

        int products = count("SELECT COUNT(*) FROM products");
        assertThat(count("SELECT COUNT(*) FROM inventories WHERE quantity > 0 AND reserved_quantity = 0"))
                .isEqualTo(products);
        assertThat(count("""
                SELECT COUNT(*) FROM inventory_events e JOIN inventories i ON i.product_id = e.product_id
                WHERE e.event_type = 'STOCK_ADJUSTED' AND e.quantity_change = i.quantity
                """)).isEqualTo(products);
        assertThat(count("SELECT COUNT(*) FROM information_schema.tables WHERE LOWER(table_name) = 'seed_products'"))
                .isZero();
    }

    @Test
    void existingDataIsKeptAndNotDuplicated() {
        migrate("1");
        UUID category = UUID.randomUUID();
        UUID sameSku = UUID.randomUUID();
        UUID sameName = UUID.randomUUID();
        jdbc.update("INSERT INTO categories (id, name, name_normalized) VALUES (?, 'Cpu', 'cpu')", category);
        jdbc.update("INSERT INTO products (id, category_id, name, sku, price) VALUES (?, ?, 'Tên riêng', 'CPU-AMD-R5-7600', 1000)",
                sameSku, category);
        jdbc.update("INSERT INTO products (id, category_id, name, sku, price) VALUES (?, ?, 'cpu intel core i5-14400f', 'SKU-RIENG', 2000)",
                sameName, category);
        jdbc.update("INSERT INTO inventories (id, product_id, quantity) VALUES (?, ?, 3)", UUID.randomUUID(), sameSku);

        migrate("2");

        assertThat(count("SELECT COUNT(*) FROM categories WHERE name_normalized = 'cpu'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM products WHERE LOWER(name) = 'cpu intel core i5-14400f'")).isEqualTo(1);
        assertThat(jdbc.queryForMap("SELECT name, price FROM products WHERE id = ?", sameSku))
                .containsEntry("name", "Tên riêng");
        assertThat(count("SELECT quantity FROM inventories WHERE product_id = ?", sameSku)).isEqualTo(3);
        assertThat(count("SELECT COUNT(*) FROM products WHERE category_id = ? AND sku = 'CPU-AMD-R7-7800X3D'", category))
                .isEqualTo(1);
    }
}
