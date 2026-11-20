package de.mwmrs.nexura.importer.wp;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * Read-only access to the WordPress database (SPEC §16.1) over plain JDBC with the MariaDB driver.
 * The connection is read-only, {@code LOAD DATA LOCAL} is disabled, every query is a prepared
 * statement, and the table prefix (the only value put into SQL text) is validated.
 */
public final class WpSource implements AutoCloseable {

    public static final Pattern PREFIX = Pattern.compile("^[A-Za-z0-9_]{1,32}$");
    private static final Pattern URL = Pattern.compile("^jdbc:mariadb://[^\\s]+$");

    private final Connection connection;
    private final String prefix;

    private WpSource(Connection connection, String prefix) {
        this.connection = connection;
        this.prefix = prefix;
    }

    public static WpSource open(String jdbcUrl, String user, String password, String prefix) throws SQLException {
        if (jdbcUrl == null || !URL.matcher(jdbcUrl).matches()) {
            throw new IllegalArgumentException("--wp-jdbc-url must start with jdbc:mariadb://");
        }
        if (jdbcUrl.toLowerCase(Locale.ROOT).contains("allowlocalinfile")) {
            throw new IllegalArgumentException("--wp-jdbc-url must not set allowLocalInfile");
        }
        if (prefix == null || !PREFIX.matcher(prefix).matches()) {
            throw new IllegalArgumentException("invalid table prefix");
        }
        Properties properties = new Properties();
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        properties.setProperty("allowLocalInfile", "false");
        properties.setProperty("assureReadOnly", "true");
        Connection connection = DriverManager.getConnection(jdbcUrl, properties);
        try {
            connection.setReadOnly(true);
            connection.setAutoCommit(true);
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return new WpSource(connection, prefix);
    }

    public String prefix() {
        return prefix;
    }

    /** All users with their roles, ordered by ID. */
    public List<WpUser> users() throws SQLException {
        Map<Long, String> capabilities = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT user_id, meta_value FROM " + table("usermeta") + " WHERE meta_key = ?")) {
            statement.setString(1, prefix + "capabilities");
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    capabilities.put(rs.getLong(1), rs.getString(2));
                }
            }
        }
        List<WpUser> users = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT ID, user_login, user_email, user_nicename, display_name, CAST(user_registered AS CHAR),"
                        + " user_pass FROM " + table("users") + " ORDER BY ID");
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                long id = rs.getLong(1);
                String caps = capabilities.get(id);
                users.add(new WpUser(id, rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getString(6), rs.getString(7), roles(caps), caps));
            }
        }
        return users;
    }

    /** Categories and tags (no other taxonomies), ordered by {@code term_taxonomy_id}. */
    public List<WpTerm> terms() throws SQLException {
        List<WpTerm> terms = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT tt.term_taxonomy_id, t.term_id, tt.taxonomy, t.name, t.slug, tt.description, tt.parent"
                        + " FROM " + table("term_taxonomy") + " tt JOIN " + table("terms") + " t ON t.term_id = tt.term_id"
                        + " WHERE tt.taxonomy IN ('category', 'post_tag') ORDER BY tt.term_taxonomy_id");
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                terms.add(new WpTerm(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getString(6), rs.getLong(7)));
            }
        }
        return terms;
    }

    /** The given options; missing ones are absent from the result. */
    public Map<String, String> options(Collection<String> names) throws SQLException {
        Map<String, String> options = new LinkedHashMap<>();
        if (names.isEmpty()) {
            return options;
        }
        String placeholders = String.join(", ", names.stream().map(n -> "?").toList());
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT option_name, option_value FROM " + table("options") + " WHERE option_name IN (" + placeholders + ")")) {
            int i = 1;
            for (String name : names) {
                statement.setString(i++, name);
            }
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    options.put(rs.getString(1), rs.getString(2));
                }
            }
        }
        return options;
    }

    private String table(String name) {
        return "`" + prefix + name + "`";
    }

    private static List<String> roles(String capabilities) {
        if (capabilities == null || !PhpUnserializer.looksSerialized(capabilities)) {
            return List.of();
        }
        try {
            return PhpUnserializer.trueKeys(PhpUnserializer.unserialize(capabilities));
        } catch (PhpFormatException e) {
            return List.of();
        }
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
