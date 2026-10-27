package de.mwmrs.nexura.core.config;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.time.Duration;
import java.util.Optional;

/**
 * Application configuration below {@code nexura.*}.
 *
 * <p>Security-relevant settings default to the safe value. Unsafe values are rejected at startup
 * in production by {@link ProductionConfigGuard}.
 */
@ConfigMapping(prefix = "nexura")
public interface NexuraConfig {

    Security security();

    Themes themes();

    Site site();

    Auth auth();

    /** Keys from secrets ({@code totp_encryption_key}, {@code ip_hash_key}, {@code csrf_key}), hex. */
    Keys keys();

    Mail mail();

    Bootstrap bootstrap();

    /** Database location. Credentials come from secrets ({@code db_app_password}, {@code db_migrator_password}). */
    Db db();

    /** Reverse proxies whose forwarded headers are trusted (addresses or CIDR, comma separated). */
    @WithDefault("127.0.0.1")
    String trustedProxies();

    /**
     * Header that carries the client IP when the request comes from a trusted proxy:
     * {@code x-forwarded-for} (rightmost untrusted entry) or {@code cf-connecting-ip}.
     */
    @WithDefault("x-forwarded-for")
    String clientIpHeader();

    interface Db {

        @WithDefault("postgres")
        String host();

        @WithDefault("5432")
        int port();

        @WithDefault("nexura")
        String name();
    }

    interface Security {

        Hsts hsts();
    }

    interface Hsts {

        /** Sends {@code Strict-Transport-Security}. Disable only if the reverse proxy sets it. */
        @WithDefault("true")
        boolean enabled();

        @WithDefault("31536000")
        long maxAge();

        @WithDefault("true")
        boolean includeSubdomains();

        @WithDefault("false")
        boolean preload();
    }

    interface Site {

        /**
         * Absolute base URL of the website (e.g. {@code https://example.org}). Links in e-mails are
         * built from it, never from the {@code Host} header. Required in production.
         */
        Optional<String> baseUrl();

        Cache cache();
    }

    /** Login, sessions and passwords (SPEC §13). */
    interface Auth {

        /** A session ends after this long without a request. */
        @WithDefault("PT30M")
        Duration idleTimeout();

        /** A session ends this long after login at the latest. */
        @WithDefault("PT12H")
        Duration absoluteTimeout();

        /** Sensitive actions need a fresh confirmation if the last one is older than this. */
        @WithDefault("PT10M")
        Duration reauthWindow();

        Argon2 argon2();

        Throttle throttle();
    }

    /** Argon2id parameters; the defaults are the OWASP minimum, raise them if the hardware allows. */
    interface Argon2 {

        @WithDefault("19456")
        int memoryKib();

        @WithDefault("2")
        int iterations();

        @WithDefault("1")
        int parallelism();

        /** Hash computations running at the same time; protects memory and CPU against floods. */
        @WithDefault("2")
        int maxConcurrent();
    }

    /** Login throttling per account and per IP hash (SPEC §13.4). */
    interface Throttle {

        /** Failed logins of an account before waiting times start. */
        @WithDefault("3")
        int freeAttempts();

        /** Longest waiting time (temporary lock) of an account; doubles from one second on. */
        @WithDefault("PT15M")
        Duration maxLock();

        /** Attempts per IP hash and action within {@link #ipWindow()}. */
        @WithDefault("20")
        int ipLimit();

        @WithDefault("PT10M")
        Duration ipWindow();
    }

    interface Keys {

        Optional<String> totp();

        Optional<String> ipHash();

        Optional<String> csrf();
    }

    interface Mail {

        /** SMTP host; required in production. Port, TLS and user: {@code quarkus.mailer.*}. */
        Optional<String> host();

        /** Sender address of all e-mails. */
        Optional<String> from();
    }

    /** First start: invite an admin if there is no active one (SPEC §13.1). */
    interface Bootstrap {

        Optional<String> adminEmail();
    }

    /** Caching of public pages for anonymous visitors (SPEC §8.3). Everything else is private, no-store. */
    interface Cache {

        /** Browser cache lifetime in seconds. */
        @WithDefault("60")
        int maxAge();

        /** Lifetime in shared caches (proxy, CDN) in seconds. */
        @WithDefault("300")
        int sharedMaxAge();
    }

    interface Themes {

        /** Reloads theme templates on every request. Theme development only, never in production. */
        @WithDefault("false")
        boolean devMode();
    }
}
