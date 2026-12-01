package de.mwmrs.nexura.app.testing;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import io.restassured.http.Cookie;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A minimal browser for tests: keeps cookies, remembers the CSRF token of the last page and
 * never follows redirects, so that tests see every step. Each browser has its own client IP
 * (sent as {@code X-Forwarded-For}; the test client 127.0.0.1 is a trusted proxy), so that
 * throttling of one test does not affect another.
 */
public class Browser {

    public static final String SESSION = "__Host-nexura-session";
    private static final Pattern CSRF = Pattern.compile("name=\"csrf\" value=\"([^\"]*)\"");

    private static final AtomicInteger CLIENTS = new AtomicInteger();

    private final Map<String, String> cookies = new LinkedHashMap<>();
    // One /64 per browser: IPv6 addresses are throttled per /64.
    private final String ip;
    private String csrf;
    private String apiToken;

    public Browser() {
        this("2001:db8:" + Integer.toHexString(CLIENTS.incrementAndGet()) + "::1");
    }

    /** A browser with the given client IP (e.g. inside or outside configured networks). */
    public Browser(String ip) {
        this.ip = ip;
    }

    public String ip() {
        return ip;
    }

    public ExtractableResponse<Response> get(String path) {
        return remember(given().redirects().follow(false).header("X-Forwarded-For", ip).cookies(cookies).get(path).then().extract());
    }

    /** A GET or HEAD request with further headers (name/value pairs). */
    public ExtractableResponse<Response> request(String method, String path, String... headers) {
        RequestSpecification spec = given().redirects().follow(false).header("X-Forwarded-For", ip).cookies(cookies);
        for (int i = 0; i < headers.length; i += 2) {
            spec = spec.header(headers[i], headers[i + 1]);
        }
        return remember(spec.request(method, path).then().extract());
    }

    /** Posts a form; adds the remembered CSRF token unless {@code csrf} is given. */
    public ExtractableResponse<Response> post(String path, String... fields) {
        return post(given(), path, fields);
    }

    public ExtractableResponse<Response> post(RequestSpecification spec, String path, String... fields) {
        spec = spec.redirects().follow(false).header("X-Forwarded-For", ip).cookies(cookies)
                .contentType(ContentType.URLENC.withCharset(StandardCharsets.UTF_8));
        boolean ownToken = false;
        for (int i = 0; i < fields.length; i += 2) {
            spec = spec.formParam(fields[i], fields[i + 1]);
            ownToken |= fields[i].equals("csrf");
        }
        if (!ownToken && csrf != null) {
            spec = spec.formParam("csrf", csrf);
        }
        return remember(spec.post(path).then().extract());
    }

    /**
     * A JSON call to the API with the session's CSRF header (fetched once from
     * {@code /api/v1/auth/me}) and, if given, {@code If-Match}.
     */
    public ExtractableResponse<Response> api(String method, String path, Object body, String ifMatch) {
        if (apiToken == null) {
            apiToken = get("/api/v1/auth/me").jsonPath().getString("csrfToken");
        }
        RequestSpecification spec = given().redirects().follow(false).header("X-Forwarded-For", ip).cookies(cookies)
                .header("X-CSRF-Token", apiToken);
        if (ifMatch != null) {
            spec = spec.header("If-Match", ifMatch);
        }
        if (body != null) {
            spec = spec.contentType(ContentType.JSON).body(body);
        }
        return remember(spec.request(method, path).then().extract());
    }

    /**
     * A multipart upload to the API with the session's CSRF header; {@code fields} are name/value
     * pairs of further form fields.
     */
    public ExtractableResponse<Response> upload(String path, String filename, byte[] data, String... fields) {
        return upload(true, path, filename, data, fields);
    }

    public ExtractableResponse<Response> upload(boolean withCsrf, String path, String filename, byte[] data,
            String... fields) {
        if (apiToken == null) {
            apiToken = get("/api/v1/auth/me").jsonPath().getString("csrfToken");
        }
        RequestSpecification spec = given().redirects().follow(false).header("X-Forwarded-For", ip).cookies(cookies)
                .multiPart("file", filename, data, "application/octet-stream");
        if (withCsrf) {
            spec = spec.header("X-CSRF-Token", apiToken);
        }
        for (int i = 0; i < fields.length; i += 2) {
            spec = spec.multiPart(fields[i], fields[i + 1]);
        }
        return remember(spec.post(path).then().extract());
    }

    /** A raw binary body for the API, with or without the session's CSRF header. */
    public ExtractableResponse<Response> put(boolean withCsrf, String path, byte[] data) {
        if (apiToken == null) {
            apiToken = get("/api/v1/auth/me").jsonPath().getString("csrfToken");
        }
        RequestSpecification spec = given().redirects().follow(false).header("X-Forwarded-For", ip).cookies(cookies)
                .contentType("application/octet-stream").body(data);
        if (withCsrf) {
            spec = spec.header("X-CSRF-Token", apiToken);
        }
        return remember(spec.put(path).then().extract());
    }

    /** Password step of the login; the response is the redirect to the next step or target. */
    public ExtractableResponse<Response> login(String username, String password, String next) {
        get(next == null ? "/login" : "/login?next=" + next);
        return post("/login", "login", username, "password", password, "next", next == null ? "/" : next);
    }

    public String cookie(String name) {
        return cookies.get(name);
    }

    public void cookie(String name, String value) {
        cookies.put(name, value);
    }

    public String csrf() {
        return csrf;
    }

    private ExtractableResponse<Response> remember(ExtractableResponse<Response> response) {
        for (Cookie cookie : response.detailedCookies()) {
            if (cookie.getMaxAge() == 0 || cookie.getValue().isEmpty()) {
                cookies.remove(cookie.getName());
            } else {
                cookies.put(cookie.getName(), cookie.getValue());
            }
        }
        String body = response.body().asString();
        Matcher m = CSRF.matcher(body == null ? "" : body);
        if (m.find()) {
            csrf = m.group(1);
        }
        return response;
    }
}
