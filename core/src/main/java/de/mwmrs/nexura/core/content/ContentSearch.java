package de.mwmrs.nexura.core.content;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.owasp.html.Encoding;

/**
 * Full-text search of the public site (SPEC §8.1): live posts and pages the viewer may read,
 * ordered by relevance (title before excerpt before text), then newest first. Access is decided
 * inside the query by {@link AccessControl}; the snippets are only computed for the hits of the
 * requested page.
 */
@ApplicationScoped
public class ContentSearch {

    /** Longest query; the search widget allows as much. Longer input is cut. */
    public static final int MAX_QUERY_LENGTH = 200;

    private static final char START = '';
    private static final char STOP = '';
    private static final String HEADLINE_OPTIONS = "StartSel=" + START + ", StopSel=" + STOP
            + ", MaxWords=35, MinWords=15";

    private final EntityManager entityManager;
    private final AccessControl accessControl;
    private final Clock clock;

    ContentSearch(EntityManager entityManager, AccessControl accessControl, Clock clock) {
        this.entityManager = entityManager;
        this.accessControl = accessControl;
        this.clock = clock;
    }

    /** The query as searched: trimmed, whitespace collapsed, at most {@value #MAX_QUERY_LENGTH} characters. */
    public static String normalize(String query) {
        if (query == null) {
            return "";
        }
        String text = query.strip().replaceAll("\\s+", " ");
        return text.length() <= MAX_QUERY_LENGTH ? text : text.substring(0, MAX_QUERY_LENGTH).strip();
    }

    /** Hits for a normalized query; {@code page} starts at 1. An empty query finds nothing. */
    public SearchPage search(Viewer viewer, String query, int page, int pageSize) {
        if (page < 1 || pageSize < 1) {
            throw new IllegalArgumentException("page and pageSize start at 1");
        }
        if (query.isBlank()) {
            return new SearchPage(List.of(), 0, page, pageSize);
        }
        Condition readable = accessControl.readable(viewer, "c");
        Map<String, Object> parameters = new HashMap<>(readable.parameters());
        parameters.put("live", ContentStatus.PUBLISHED);
        parameters.put("now", OffsetDateTime.now(clock));
        parameters.put("query", query);
        String from = " from Content c join ContentSearchEntry s on s.contentId = c.id where "
                + SearchFunctions.MATCH + "(s.vector, :query) and " + ContentService.LIVE + " and " + readable.hql();

        long total = bind(entityManager.createQuery("select count(c)" + from, Long.class), parameters)
                .getSingleResult();
        List<Content> items = bind(entityManager.createQuery("select c" + from + " order by "
                        + SearchFunctions.RANK + "(s.vector, :query) desc, c.publishedAt desc, c.id desc",
                        Content.class), parameters)
                .setFirstResult((page - 1) * pageSize)
                .setMaxResults(pageSize)
                .getResultList();
        Map<Long, String> headlines = headlines(items, query);
        List<SearchHit> hits = items.stream()
                .map(c -> new SearchHit(c, fragments(headlines.get(c.id), c.bodyLegacyHtml != null)))
                .toList();
        return new SearchPage(hits, total, page, pageSize);
    }

    /** {@code ts_headline} with private-use marker characters, which are removed from the text first. */
    private Map<Long, String> headlines(List<Content> items, String query) {
        if (items.isEmpty()) {
            return Map.of();
        }
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                        SELECT c.id, ts_headline(search_config(),
                            translate(content_search_text(c.excerpt, c.body, c.body_legacy_html), ?1, ''),
                            search_query(?2), ?3)
                        FROM content c WHERE c.id IN (?4)""")
                .setParameter(1, String.valueOf(START) + STOP)
                .setParameter(2, query)
                .setParameter(3, HEADLINE_OPTIONS)
                .setParameter(4, items.stream().map(c -> c.id).toList())
                .getResultList();
        Map<Long, String> headlines = new HashMap<>();
        for (Object[] row : rows) {
            headlines.put(((Number) row[0]).longValue(), (String) row[1]);
        }
        return headlines;
    }

    /** Splits a headline into plain and matched fragments; legacy HTML text keeps entities until here. */
    static List<SearchHit.Fragment> fragments(String headline, boolean legacy) {
        if (headline == null || headline.isBlank()) {
            return List.of();
        }
        String text = headline.strip().replaceAll("\\s+", " ");
        List<SearchHit.Fragment> fragments = new ArrayList<>();
        int position = 0;
        while (position < text.length()) {
            int start = text.indexOf(START, position);
            if (start < 0) {
                add(fragments, text.substring(position), false, legacy);
                break;
            }
            add(fragments, text.substring(position, start), false, legacy);
            int stop = text.indexOf(STOP, start + 1);
            int end = stop < 0 ? text.length() : stop;
            add(fragments, text.substring(start + 1, end), true, legacy);
            position = end + 1;
        }
        return fragments;
    }

    private static void add(List<SearchHit.Fragment> fragments, String text, boolean match, boolean legacy) {
        String plain = (legacy ? Encoding.decodeHtml(text) : text)
                .replace(String.valueOf(START), "").replace(String.valueOf(STOP), "");
        if (plain.isEmpty()) {
            return;
        }
        if (!fragments.isEmpty() && fragments.getLast().match() == match) {
            SearchHit.Fragment last = fragments.removeLast();
            fragments.add(new SearchHit.Fragment(last.text() + plain, match));
        } else {
            fragments.add(new SearchHit.Fragment(plain, match));
        }
    }

    private static <Q extends Query> Q bind(Q query, Map<String, Object> parameters) {
        parameters.forEach(query::setParameter);
        return query;
    }
}
