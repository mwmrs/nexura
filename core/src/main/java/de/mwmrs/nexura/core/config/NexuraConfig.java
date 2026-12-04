package de.mwmrs.nexura.core.config;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import io.smallrye.config.WithName;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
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

    Media media();

    ContentDefaults content();

    /** WordPress import (SPEC §16). */
    @WithName("import")
    Importing importing();

    /** Database location. Credentials come from secrets ({@code db_app_password}, {@code db_migrator_password}). */
    Db db();

    /** {@code /.well-known/security.txt} (RFC 9116); without a contact the file does not exist. */
    SecurityTxt securityTxt();

    /** Reverse proxies whose forwarded headers are trusted (addresses or CIDR, comma separated). */
    @WithDefault("127.0.0.1")
    String trustedProxies();

    /**
     * Header that carries the client IP when the request comes from a trusted proxy:
     * {@code x-forwarded-for} (rightmost untrusted entry) or {@code cf-connecting-ip}.
     */
    @WithDefault("x-forwarded-for")
    String clientIpHeader();

    Admin admin();

    /** AI suggestions for alternative texts through OpenRouter (#101, SPEC §11). */
    Ai ai();

    /**
     * OpenRouter (#101). The host is fixed in code; without key or model the feature is not
     * configured and every call is refused.
     */
    interface Ai {

        /** API key from the secret {@code openrouter_api_key}. */
        Optional<String> apiKey();

        /** Fixed model ID such as {@code vendor/model}; no automatic routing. */
        Optional<String> model();

        /** Most a background run may spend, in OpenRouter credits (US dollars). */
        @WithDefault("1.00")
        BigDecimal costLimit();

        /** Least time between two requests of a run. */
        @WithDefault("PT2S")
        Duration minInterval();

        /** Time a request may take, including the answer. */
        @WithDefault("PT60S")
        Duration timeout();
    }

    /** Admin area (SPEC §13.4). */
    interface Admin {

        /**
         * Networks (addresses or CIDR, comma separated) from which the admin ({@code /admin}) and
         * the staff endpoints of the API may be used. Empty: no restriction.
         */
        Optional<String> allowedNetworks();
    }

    interface ContentDefaults {

        /**
         * Visibility of new and imported content if nothing else is given. The safe default keeps it
         * from guests; {@code public} is meant for open websites.
         */
        @WithDefault("members")
        DefaultVisibility defaultVisibility();
    }

    enum DefaultVisibility {
        MEMBERS,
        PUBLIC
    }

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
    interface Importing {

        /**
         * Imported accounts with a role above {@code member} must change their password (and set
         * up 2FA, as all staff) at the first login (SPEC §13.5).
         */
        @WithDefault("true")
        boolean forcePasswordChange();
    }

    interface Auth {

        /** A session ends after this long without a request. */
        @WithDefault("PT60M")
        Duration idleTimeout();

        /** A session ends this long after login at the latest. */
        @WithDefault("PT12H")
        Duration absoluteTimeout();

        /** Sensitive actions need a fresh confirmation if the last one is older than this. */
        @WithDefault("PT10M")
        Duration reauthWindow();

        /**
         * How long a browser skips the second factor at login after "trust this device" (SPEC §13.2);
         * zero switches the option off.
         */
        @WithDefault("P30D")
        Duration trustedDevice();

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

    /**
     * Uploads and image processing (SPEC §11). Images are re-encoded by the libvips CLI in a child
     * process with a memory limit; at most {@link #workers()} run at the same time.
     */
    interface Media {

        /** Private bucket for originals and variants. */
        @WithDefault("media")
        String bucket();

        S3 s3();

        /** Largest accepted upload in bytes; must not exceed {@code quarkus.http.limits.max-body-size}. */
        @WithDefault("10485760")
        long maxUploadSize();

        /** Largest audio or video file in bytes; above {@link #maxUploadSize()} it is uploaded in parts. */
        @WithDefault("1073741824")
        long maxAvSize();

        /** Parts (8 MiB each, held in memory) of such uploads received at the same time. */
        @WithDefault("4")
        int uploadParts();

        /** An unfinished upload without activity for this long is discarded. */
        @WithDefault("PT24H")
        Duration uploadExpiry();

        /** Largest JPEG, PNG or GIF in pixels (width × height), checked before decoding. */
        @WithDefault("25000000")
        long maxPixels();

        /** Largest WebP in pixels; the WebP codec holds the whole image in memory. */
        @WithDefault("12000000")
        long maxWebpPixels();

        /** Image processes running at the same time. */
        @WithDefault("1")
        int workers();

        /** A vips call that takes longer is killed. */
        @WithDefault("PT30S")
        Duration timeout();

        /** Address space of a vips process in MiB ({@code ulimit -v}). */
        @WithDefault("512")
        int memoryLimitMib();

        /**
         * Command prefix in front of {@code sh -c …}, empty in production. Dev mode and tests run
         * vips in a container: {@code docker,exec,-i,<container>}.
         */
        Optional<List<String>> vipsLauncher();

        /** Uploads per user within {@link #uploadWindow()}. */
        @WithDefault("60")
        int uploadLimit();

        @WithDefault("PT10M")
        Duration uploadWindow();

        /**
         * Widths of the WebP variants ({@code /media/{id}/w{width}.webp}); only those narrower than
         * the original exist.
         */
        @WithDefault("320,640,960,1280,1920")
        List<Integer> widths();

        /** Audio and video files sent as a whole (without {@code Range}) at the same time. */
        @WithDefault("8")
        int maxStreams();

        /** WebP quality of the variants. */
        @WithDefault("80")
        int variantQuality();
    }

    /** Object storage (Garage); {@code quarkus.s3.*} refers to these values. */
    interface S3 {

        @WithDefault("http://garage:3900")
        String endpoint();

        @WithDefault("garage")
        String region();

        /** From the secrets {@code s3_access_key} and {@code s3_secret_key}; required in production. */
        Optional<String> accessKey();

        Optional<String> secretKey();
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

        /** Server-side cache of rendered public pages for anonymous visitors (SPEC §8.3). */
        Render render();
    }

    /**
     * The render cache lives in the application's memory and is emptied after every change that
     * affects the public website; the lifetime only bounds changes made outside the application.
     */
    interface Render {

        @WithDefault("true")
        boolean enabled();

        @WithDefault("2000")
        int maxEntries();

        /** Upper bound for the cached bodies, estimated at two bytes per character. */
        @WithDefault("67108864")
        long maxBytes();

        /** Lifetime of an entry in seconds. */
        @WithDefault("300")
        int ttl();
    }

    interface SecurityTxt {

        /** {@code mailto:} or {@code https:} URIs, in order of preference. */
        Optional<List<String>> contact();

        /** {@code https:} URL of the vulnerability disclosure policy. */
        Optional<String> policy();

        @WithDefault("de, en")
        String preferredLanguages();

        /** {@code Expires} lies this many days ahead (RFC 9116 recommends less than a year). */
        @WithDefault("180")
        int expiresDays();
    }

    interface Themes {

        /** Reloads theme templates on every request. Theme development only, never in production. */
        @WithDefault("false")
        boolean devMode();

        /**
         * Folder of the installed themes, one subfolder per theme (SPEC §10.4). Mounted read-only;
         * a missing folder means no installed themes.
         */
        @WithDefault("/data/themes")
        Path dir();
    }
}
