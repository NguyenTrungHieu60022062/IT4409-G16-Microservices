
package vn.it4409.g16.product;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class ProductDatabaseMigrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
void flywayShouldCreateAllSixProductTables() {
    Integer tableCount = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM INFORMATION_SCHEMA.TABLES
            WHERE LOWER(TABLE_SCHEMA) = 'public'
              AND LOWER(TABLE_NAME) IN (
                  'categories',
                  'products',
                  'inventories',
                  'inventory_reservations',
                  'inventory_reservation_items',
                  'inventory_events'
              )
            """,
            Integer.class
    );

    assertEquals(6, tableCount);
}

    @Test
    void flywayV1ShouldBeAppliedSuccessfully() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE version = '1'
                  AND success = TRUE
                """,
                Integer.class
        );

        assertEquals(1, migrationCount);
    }
}
