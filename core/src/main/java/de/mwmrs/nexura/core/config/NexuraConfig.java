package de.mwmrs.nexura.core.config;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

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

    /** Database location. Credentials come from secrets ({@code db_app_password}, {@code db_migrator_password}). */
    Db db();

    /** Reverse proxies whose forwarded headers are trusted (addresses or CIDR, comma separated). */
    @WithDefault("127.0.0.1")
    String trustedProxies();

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

        Cache cache();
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
