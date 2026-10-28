package de.mwmrs.nexura.app.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.regex.Pattern;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AdminSpaRoutingTest {

    private static final Pattern CLIENT_ROUTE = Pattern.compile(AdminSpaRouting.CLIENT_ROUTE);

    @ParameterizedTest
    @CsvSource({
        "/admin/posts, true",
        "/admin/posts/42, true",
        "/admin/, false",
        "/admin/assets/index-abc.js, false",
        "/admin/favicon.ico, false",
        // Vite dev server modules must reach Vite, not the shell.
        "/admin/@vite/client, false",
        "/admin/@id/__x00__virtual, false"})
    void reroutesOnlyClientRoutes(String path, boolean client) {
        assertEquals(client, CLIENT_ROUTE.matcher(path).matches());
    }
}
