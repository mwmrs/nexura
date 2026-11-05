package de.mwmrs.nexura.app.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;

/** The application role may only do DML, and security_event is append-only (SPEC §2.2, §2.3). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class DatabaseRolesTest {

    @Inject
    AgroalDataSource dataSource;

    @Test
    void connectsAsApplicationRole() throws SQLException {
        assertEquals("nexura_app", queryString("SELECT current_user"));
        assertEquals("nexura", queryString("SELECT current_schema()"));
    }

    @Test
    void applicationRoleCannotChangeSchema() {
        assertThrows(SQLException.class, () -> execute("CREATE TABLE evil (id int)"));
        assertThrows(SQLException.class, () -> execute("CREATE TABLE public.evil (id int)"));
        assertThrows(SQLException.class, () -> execute("ALTER TABLE setting ADD COLUMN evil int"));
        assertThrows(SQLException.class, () -> execute("DROP TABLE setting"));
    }

    @Test
    void applicationRoleHasDmlOnRegularTables() throws SQLException {
        execute("INSERT INTO setting (key, value) VALUES ('test.roles', '1') ON CONFLICT (key) DO NOTHING");
        execute("UPDATE setting SET value = '2' WHERE key = 'test.roles'");
        execute("DELETE FROM setting WHERE key = 'test.roles'");
    }

    @Test
    void securityEventIsAppendOnly() throws SQLException {
        execute("INSERT INTO security_event (type) VALUES ('test.roles')");
        assertEquals("test.roles",
                queryString("SELECT type FROM security_event WHERE type = 'test.roles' LIMIT 1"));
        assertThrows(SQLException.class, () -> execute("UPDATE security_event SET type = 'x'"));
        assertThrows(SQLException.class, () -> execute("DELETE FROM security_event"));
        assertThrows(SQLException.class, () -> execute("TRUNCATE security_event"));
    }

    @Test
    void accessSourceViewIsReadOnly() throws SQLException {
        assertEquals("0", queryString("SELECT count(*) FROM content_access_source WHERE content_id = -1"));
        assertThrows(SQLException.class,
                () -> execute("INSERT INTO content_access_source (content_id, source_id) VALUES (1, 1)"));
        assertThrows(SQLException.class, () -> execute("CREATE OR REPLACE VIEW content_access_source AS SELECT 1"));
    }

    @Test
    void applicationRoleCannotTouchMigrationHistory() {
        assertThrows(SQLException.class, () -> execute("DELETE FROM flyway_schema_history"));
        // Plugins have their own history (SPEC §12), equally out of reach.
        assertThrows(SQLException.class, () -> execute("SELECT 1 FROM plg_fixture_schema_history"));
        assertThrows(SQLException.class, () -> execute("DELETE FROM plg_fixture_schema_history"));
    }

    private void execute(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private String queryString(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getString(1);
        }
    }
}
