package de.mwmrs.nexura.plugins.comments;

import jakarta.inject.Singleton;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Carries the outcome of a submission (and the text after a rejection) to the next view of the
 * page by its author. Kept on the server, per user and content, never in the URL: only pages of
 * signed-in visitors read it, and those are never cached. In memory, like the rate limits.
 */
@Singleton
class CommentFlash {

    static final Duration TTL = Duration.ofMinutes(10);
    static final int MAX_ENTRIES = 5_000;
    static final int MAX_DRAFT = 20_000;

    record Flash(Notice notice, String draft, Long parentId, Instant expires) {
    }

    private record Key(long userId, long contentId) {
    }

    private final ConcurrentHashMap<Key, Flash> entries = new ConcurrentHashMap<>();
    private final Clock clock;

    CommentFlash(Clock clock) {
        this.clock = clock;
    }

    void put(long userId, long contentId, Notice notice, String draft, Long parentId) {
        Instant now = clock.instant();
        if (entries.size() >= MAX_ENTRIES) {
            entries.values().removeIf(flash -> !now.isBefore(flash.expires));
            if (entries.size() >= MAX_ENTRIES) {
                return;
            }
        }
        String kept = draft == null || draft.length() <= MAX_DRAFT ? draft : draft.substring(0, MAX_DRAFT);
        entries.put(new Key(userId, contentId), new Flash(notice, kept, parentId, now.plus(TTL)));
    }

    /** The flash for this user and content, removed so that it shows only once. */
    Optional<Flash> take(long userId, long contentId) {
        Flash flash = entries.remove(new Key(userId, contentId));
        return flash == null || !clock.instant().isBefore(flash.expires) ? Optional.empty() : Optional.of(flash);
    }
}
