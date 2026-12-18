package de.mwmrs.nexura.plugins.liveblog;

import io.vertx.core.Vertx;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.sse.OutboundSseEvent;
import jakarta.ws.rs.sse.Sse;
import jakarta.ws.rs.sse.SseEventSink;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jboss.logging.Logger;

/**
 * The open streams of all liveblogs, in memory (one instance of the application; SPEC §12). It
 * limits how many there are, in all and per user, sends a heartbeat comment every 30 seconds (so
 * that proxies such as Cloudflare keep the connection) and closes each stream after 30 minutes:
 * the browser then reconnects with {@code Last-Event-ID}, and the access check runs again.
 *
 * <p>Every change of a liveblog (see {@link LiveblogChanged}) goes after the commit to its streams.
 * Each stream remembers the last change number it sent; a change is sent as the entry's whole
 * current state ({@code entry}, with the rendered partial {@code liveblog-entry}) or as the marker of
 * a deleted one ({@code delete}), so that sending it twice does no harm. After them, a stream gets
 * "Das Wichtigste in Kürze" rendered again ({@code highlights}, without an ID). A closed liveblog
 * sends {@code closed} and ends its streams.
 */
@ApplicationScoped
public class LiveblogHub {

    private static final Logger LOG = Logger.getLogger(LiveblogHub.class);
    static final long HEARTBEAT_MILLIS = 30_000;
    static final Duration MAX_AGE = Duration.ofMinutes(30);

    /** A deleted entry. */
    public record Removed(long id, String anchor) {
    }

    /**
     * A new or changed entry: {@code html} is the rendered partial {@code liveblog-entry}, whose
     * values Qute escaped; {@code createdIso} places it among the others.
     */
    public record Posted(long id, String anchor, String createdIso, String html) {
    }

    /** "Das Wichtigste in Kürze": the rendered partial {@code liveblog-highlights}. */
    public record Highlights(String html) {
    }

    /** An open stream. Its fields after the constructor's are guarded by the instance itself. */
    static final class Subscription {
        final long contentId;
        final long userId;
        final SseEventSink sink;
        final Sse sse;
        final Instant opened = Instant.now();
        long lastSeq;
        boolean done;

        Subscription(long contentId, long userId, SseEventSink sink, Sse sse, long lastSeq) {
            this.contentId = contentId;
            this.userId = userId;
            this.sink = sink;
            this.sse = sse;
            this.lastSeq = lastSeq;
        }
    }

    private final Map<Long, Set<Subscription>> streams = new ConcurrentHashMap<>();
    private final Map<Long, Integer> perUser = new HashMap<>();
    private final LiveblogChanges changes;
    private final EntryViews views;
    private final LiveblogHtml html;
    private final Vertx vertx;
    private int total;
    private long timer = -1;

    LiveblogHub(LiveblogChanges changes, EntryViews views, LiveblogHtml html, Vertx vertx) {
        this.changes = changes;
        this.views = views;
        this.html = html;
        this.vertx = vertx;
    }

    /** A change, rendered once for all streams. */
    private record Rendered(long seq, String name, Object data) {
    }

    @PostConstruct
    void start() {
        timer = vertx.setPeriodic(HEARTBEAT_MILLIS, id -> heartbeat());
    }

    @PreDestroy
    void stop() {
        vertx.cancelTimer(timer);
        streams.values().forEach(set -> List.copyOf(set).forEach(this::close));
    }

    /**
     * Registers a stream that has seen the changes up to {@code afterSeq}; empty if a limit is
     * reached. The caller sends what is missing with {@link #deliver}.
     */
    synchronized Optional<Subscription> open(long contentId, long userId, long afterSeq, SseEventSink sink, Sse sse,
            Liveblog.Settings settings) {
        if (total >= settings.maxStreams() || perUser.getOrDefault(userId, 0) >= settings.maxStreamsPerUser()) {
            // streams whose browser left (e.g. a reload) count until the next heartbeat otherwise
            sweep();
        }
        if (total >= settings.maxStreams() || perUser.getOrDefault(userId, 0) >= settings.maxStreamsPerUser()) {
            return Optional.empty();
        }
        Subscription subscription = new Subscription(contentId, userId, sink, sse, afterSeq);
        streams.computeIfAbsent(contentId, id -> ConcurrentHashMap.newKeySet()).add(subscription);
        total++;
        perUser.merge(userId, 1, Integer::sum);
        return Optional.of(subscription);
    }

    /** Number of open streams, for tests. */
    synchronized int count() {
        return total;
    }

    void onChange(@Observes(during = TransactionPhase.AFTER_SUCCESS) LiveblogChanged changed) {
        try {
            deliver(changed.contentId());
        } catch (RuntimeException e) {
            LOG.warnf(e, "Liveblog %d: changes not sent to the streams", changed.contentId());
        }
    }

    /** Sends every stream of the liveblog what it has not seen yet; ends them if it is closed. */
    void deliver(long contentId) {
        Set<Subscription> open = streams.get(contentId);
        if (open == null || open.isEmpty()) {
            return;
        }
        List<Subscription> targets = List.copyOf(open);
        long from = Long.MAX_VALUE;
        for (Subscription subscription : targets) {
            synchronized (subscription) {
                from = Math.min(from, subscription.lastSeq);
            }
        }
        LiveblogChanges.Changes found = changes.since(contentId, from);
        List<Rendered> rendered = found.items().stream().map(this::render).toList();
        Highlights highlights = found.items().isEmpty() ? null
                : new Highlights(html.highlights(found.highlights()));
        targets.forEach(subscription -> send(subscription, found, rendered, highlights));
    }

    private Rendered render(LiveblogRepository.Change change) {
        long id = change.entry().id();
        if (change.deleted()) {
            return new Rendered(change.entry().seq(), "delete", new Removed(id, EntryViews.anchor(id)));
        }
        EntryView view = views.of(change.entry());
        return new Rendered(change.entry().seq(), "entry",
                new Posted(id, view.anchor(), view.createdIso(), html.entry(view)));
    }

    /** Ends all streams of the liveblog; browsers reconnect, and the access check runs again. */
    void closeAll(long contentId) {
        Set<Subscription> open = streams.get(contentId);
        if (open != null) {
            List.copyOf(open).forEach(this::close);
        }
    }

    private void send(Subscription subscription, LiveblogChanges.Changes found, List<Rendered> rendered,
            Highlights highlights) {
        synchronized (subscription) {
            if (subscription.done) {
                return;
            }
            boolean sent = false;
            for (Rendered change : rendered) {
                if (change.seq() <= subscription.lastSeq) {
                    continue;
                }
                emit(subscription, subscription.sse.newEventBuilder()
                        .id(Long.toString(change.seq()))
                        .mediaType(MediaType.APPLICATION_JSON_TYPE)
                        .name(change.name())
                        .data(change.data())
                        .build());
                if (subscription.done) {
                    return;
                }
                subscription.lastSeq = change.seq();
                sent = true;
            }
            if (sent && highlights != null) {
                emit(subscription, subscription.sse.newEventBuilder()
                        .mediaType(MediaType.APPLICATION_JSON_TYPE)
                        .name("highlights")
                        .data(Highlights.class, highlights)
                        .build());
                if (subscription.done) {
                    return;
                }
            }
            if (found.closed()) {
                emit(subscription, subscription.sse.newEventBuilder()
                        .id(Long.toString(Math.max(found.lastSeq(), subscription.lastSeq)))
                        .name("closed")
                        .data(String.class, "{}")
                        .build());
                close(subscription);
            }
        }
    }

    /** Sends an event; a stream whose browser is gone is closed (sending to it throws at once). */
    private void emit(Subscription subscription, OutboundSseEvent event) {
        if (subscription.sink.isClosed()) {
            close(subscription);
            return;
        }
        try {
            subscription.sink.send(event).whenComplete((ignored, failure) -> {
                if (failure != null) {
                    close(subscription);
                }
            });
        } catch (IllegalStateException e) {
            close(subscription);
        }
    }

    /** Closes the streams whose connection is gone. */
    private void sweep() {
        for (Set<Subscription> open : streams.values()) {
            for (Subscription subscription : List.copyOf(open)) {
                if (subscription.sink.isClosed()) {
                    close(subscription);
                }
            }
        }
    }

    private void heartbeat() {
        Instant oldest = Instant.now().minus(MAX_AGE);
        for (Set<Subscription> open : streams.values()) {
            for (Subscription subscription : List.copyOf(open)) {
                if (subscription.sink.isClosed() || subscription.opened.isBefore(oldest)) {
                    close(subscription);
                } else {
                    emit(subscription, subscription.sse.newEventBuilder().comment("ping").build());
                }
            }
        }
    }

    private void close(Subscription subscription) {
        synchronized (subscription) {
            if (subscription.done) {
                return;
            }
            subscription.done = true;
        }
        remove(subscription);
        try {
            if (!subscription.sink.isClosed()) {
                subscription.sink.close();
            }
        } catch (RuntimeException e) {
            LOG.debugf(e, "Liveblog stream of %d already gone", subscription.contentId);
        }
    }

    private synchronized void remove(Subscription subscription) {
        Set<Subscription> open = streams.get(subscription.contentId);
        if (open != null && open.remove(subscription)) {
            total--;
            perUser.computeIfPresent(subscription.userId, (user, count) -> count <= 1 ? null : count - 1);
            if (open.isEmpty()) {
                streams.remove(subscription.contentId);
            }
        }
    }
}
