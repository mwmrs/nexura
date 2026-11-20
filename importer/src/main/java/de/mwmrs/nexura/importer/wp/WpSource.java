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

    /** All attachments with file, alt text and metadata, ordered by ID. */
    public List<WpAttachment> attachments() throws SQLException {
        List<WpAttachment> attachments = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT p.ID, p.post_title, p.post_mime_type, f.meta_value, a.meta_value, p.post_excerpt,"
                        + " p.post_author, CAST(p.post_date_gmt AS CHAR), m.meta_value"
                        + " FROM " + table("posts") + " p"
                        + " LEFT JOIN " + table("postmeta") + " f ON f.post_id = p.ID AND f.meta_key = '_wp_attached_file'"
                        + " LEFT JOIN " + table("postmeta") + " a ON a.post_id = p.ID AND a.meta_key = '_wp_attachment_image_alt'"
                        + " LEFT JOIN " + table("postmeta") + " m ON m.post_id = p.ID AND m.meta_key = '_wp_attachment_metadata'"
                        + " WHERE p.post_type = 'attachment' ORDER BY p.ID");
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                attachments.add(new WpAttachment(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getLong(7), rs.getString(8), rs.getString(9)));
            }
        }
        return attachments;
    }

    /**
     * Posts and pages with status publish, draft, pending, private or future (no revisions, no
     * auto-drafts, nothing in the trash), ordered by ID.
     */
    public List<WpContent> contents() throws SQLException {
        List<WpContent> contents = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT p.ID, p.post_type, p.post_status, p.post_title, p.post_name, p.post_content, p.post_excerpt,"
                        + " p.post_author, p.post_parent, p.menu_order, p.post_password, p.comment_status,"
                        + " CAST(p.post_date AS CHAR), CAST(p.post_date_gmt AS CHAR), t.meta_value"
                        + " FROM " + table("posts") + " p"
                        + " LEFT JOIN " + table("postmeta") + " t ON t.post_id = p.ID AND t.meta_key = '_thumbnail_id'"
                        + " WHERE p.post_type IN ('post', 'page')"
                        + " AND p.post_status IN ('publish', 'draft', 'pending', 'private', 'future') ORDER BY p.ID");
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                contents.add(new WpContent(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getString(7), rs.getLong(8), rs.getLong(9), rs.getInt(10),
                        rs.getString(11), rs.getString(12), rs.getString(13), rs.getString(14),
                        number(rs.getString(15))));
            }
        }
        return contents;
    }

    /**
     * The cached oEmbed answers (iframe HTML) of every post, from {@code _oembed_<hash>} meta;
     * WordPress stores {@code {{unknown}}} for URLs without an answer.
     */
    public Map<Long, List<String>> oembeds() throws SQLException {
        Map<Long, List<String>> oembeds = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT post_id, meta_value FROM " + table("postmeta")
                        + " WHERE meta_key LIKE '\\_oembed\\_%' AND meta_key NOT LIKE '\\_oembed\\_time\\_%'"
                        + " AND meta_value <> '{{unknown}}' ORDER BY meta_id");
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                oembeds.computeIfAbsent(rs.getLong(1), id -> new ArrayList<>()).add(rs.getString(2));
            }
        }
        return oembeds;
    }

    /** {@code term_taxonomy_id}s of every object (post, page) in {@code wp_term_relationships}. */
    public Map<Long, List<Long>> termRelationships() throws SQLException {
        Map<Long, List<Long>> relationships = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT object_id, term_taxonomy_id FROM " + table("term_relationships") + " ORDER BY object_id, term_order");
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                relationships.computeIfAbsent(rs.getLong(1), id -> new ArrayList<>()).add(rs.getLong(2));
            }
        }
        return relationships;
    }

    /** All comments of posts and pages, ordered by ID. */
    public List<WpComment> comments() throws SQLException {
        List<WpComment> comments = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT c.comment_ID, c.comment_post_ID, c.comment_parent, c.user_id, c.comment_author,"
                        + " c.comment_author_email, c.comment_author_url, CAST(c.comment_date AS CHAR),"
                        + " CAST(c.comment_date_gmt AS CHAR), c.comment_content, c.comment_approved, c.comment_type"
                        + " FROM " + table("comments") + " c JOIN " + table("posts") + " p ON p.ID = c.comment_post_ID"
                        + " WHERE p.post_type IN ('post', 'page') ORDER BY c.comment_ID");
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                comments.add(new WpComment(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4),
                        rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
                        rs.getString(10), rs.getString(11), rs.getString(12)));
            }
        }
        return comments;
    }

    /** The classic menus ({@code nav_menu}) with their published items, ordered by term ID. */
    public List<WpMenu> menus() throws SQLException {
        Map<Long, String> names = new LinkedHashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT t.term_id, t.name FROM " + table("term_taxonomy") + " tt JOIN " + table("terms")
                        + " t ON t.term_id = tt.term_id WHERE tt.taxonomy = 'nav_menu' ORDER BY t.term_id");
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                names.put(rs.getLong(1), rs.getString(2));
            }
        }
        Map<Long, List<WpMenuItem>> items = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT tt.term_id, p.ID, p.post_title, p.menu_order,"
                        + " MAX(CASE WHEN m.meta_key = '_menu_item_menu_item_parent' THEN m.meta_value END),"
                        + " MAX(CASE WHEN m.meta_key = '_menu_item_type' THEN m.meta_value END),"
                        + " MAX(CASE WHEN m.meta_key = '_menu_item_object' THEN m.meta_value END),"
                        + " MAX(CASE WHEN m.meta_key = '_menu_item_object_id' THEN m.meta_value END),"
                        + " MAX(CASE WHEN m.meta_key = '_menu_item_url' THEN m.meta_value END),"
                        + " MAX(CASE WHEN m.meta_key = '_menu_item_target' THEN m.meta_value END)"
                        + " FROM " + table("posts") + " p"
                        + " JOIN " + table("term_relationships") + " r ON r.object_id = p.ID"
                        + " JOIN " + table("term_taxonomy") + " tt ON tt.term_taxonomy_id = r.term_taxonomy_id"
                        + " AND tt.taxonomy = 'nav_menu'"
                        + " LEFT JOIN " + table("postmeta") + " m ON m.post_id = p.ID AND m.meta_key LIKE '\\_menu\\_item\\_%'"
                        + " WHERE p.post_type = 'nav_menu_item' AND p.post_status = 'publish'"
                        + " GROUP BY tt.term_id, p.ID, p.post_title, p.menu_order ORDER BY tt.term_id, p.menu_order, p.ID");
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                items.computeIfAbsent(rs.getLong(1), id -> new ArrayList<>()).add(new WpMenuItem(rs.getLong(2),
                        rs.getString(3), rs.getInt(4), number(rs.getString(5)), rs.getString(6), rs.getString(7),
                        number(rs.getString(8)), rs.getString(9), rs.getString(10)));
            }
        }
        List<WpMenu> menus = new ArrayList<>();
        names.forEach((id, name) -> menus.add(new WpMenu(id, name, items.getOrDefault(id, List.of()))));
        return menus;
    }

    /** Number of published block navigation menus ({@code wp_navigation}), which are not imported. */
    public int navigationCount() throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT count(*) FROM " + table("posts")
                + " WHERE post_type = 'wp_navigation' AND post_status = 'publish'");
                ResultSet rs = statement.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    /** All users' {@code user_nicename} by ID (for {@code %author%} in old permalinks). */
    public Map<Long, String> userNicenames() throws SQLException {
        Map<Long, String> names = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT ID, user_nicename FROM " + table("users"));
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                names.put(rs.getLong(1), rs.getString(2));
            }
        }
        return names;
    }

    private static long number(String value) {
        try {
            return value == null ? 0 : Long.parseLong(value.strip());
        } catch (NumberFormatException e) {
            return 0;
        }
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
