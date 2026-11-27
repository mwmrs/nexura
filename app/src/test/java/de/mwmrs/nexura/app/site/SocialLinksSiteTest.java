package de.mwmrs.nexura.app.site;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

import de.mwmrs.nexura.app.testing.Themes;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The menu location "social" of the built-in themes, rendered by the core partial
 * {@code partials/social-links} as icons chosen from the address.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class SocialLinksSiteTest {

    @Inject
    Themes themes;

    @Inject
    EntityManager entityManager;

    @AfterEach
    void restore() {
        QuarkusTransaction.requiringNew().run(() -> entityManager
                .createNativeQuery("DELETE FROM menu WHERE location = 'social'").executeUpdate());
        themes.reset();
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "magazin", "plain"})
    void showsTheSocialMenuAsIcons(String theme) {
        themes.activate(theme);
        socialMenu();

        get("/").statusCode(200)
                .body(containsString("<ul class=\"nx-social\">"))
                .body(containsString("<a class=\"nx-social-link nx-social-instagram\" href=\"https://www.instagram.com/famz/\""
                        + " title=\"FamZ auf Instagram\" aria-label=\"FamZ auf Instagram\" target=\"_blank\""
                        + " rel=\"me noopener noreferrer\">"))
                .body(containsString("nx-social-mastodon\" href=\"https://chaos.social/@famz\""))
                .body(containsString("nx-social-link\" href=\"https://example.org/kontakt\""))
                // The site's own feed: no rel="me", same tab.
                .body(containsString("<a class=\"nx-social-link nx-social-rss\" href=\"/feed\" title=\"RSS\" aria-label=\"RSS\">"))
                .body(not(containsString("style=")));
    }

    @Test
    void withoutASocialMenuNothingIsRendered() {
        get("/").statusCode(200).body(not(containsString("nx-social")));
    }

    private void socialMenu() {
        QuarkusTransaction.requiringNew().run(() -> entityManager.createNativeQuery("""
                WITH m AS (INSERT INTO menu (name, location) VALUES ('Social Media', 'social') RETURNING id)
                INSERT INTO menu_item (menu_id, position, label, target_type, url, open_in_new_tab)
                SELECT m.id, v.position, v.label, 'url', v.url, v.new_tab FROM m, (VALUES
                    (1, 'FamZ auf Instagram', 'https://www.instagram.com/famz/', true),
                    (2, 'Mastodon', 'https://chaos.social/@famz', false),
                    (3, 'Kontakt', 'https://example.org/kontakt', false),
                    (4, 'RSS', '/feed', false)) AS v (position, label, url, new_tab)
                """).executeUpdate());
    }

    private static ValidatableResponse get(String path) {
        return given().redirects().follow(false).get(path).then();
    }
}
