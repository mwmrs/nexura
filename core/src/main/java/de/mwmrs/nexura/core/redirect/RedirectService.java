package de.mwmrs.nexura.core.redirect;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.ContentLookup;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.setting.SettingsService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Looks up redirects for the public site. A redirect to content is decided per viewer like the
 * content itself (SPEC §6.3), so it never reveals the address of content the viewer may not read.
 */
@ApplicationScoped
public class RedirectService {

    /** Where to send the client; {@code target} is null for 410 Gone. */
    public record Match(int statusCode, String target) {
    }

    private final EntityManager entityManager;
    private final ContentService contents;
    private final Permalinks permalinks;
    private final SettingsService settings;

    RedirectService(EntityManager entityManager, ContentService contents, Permalinks permalinks,
            SettingsService settings) {
        this.entityManager = entityManager;
        this.contents = contents;
        this.permalinks = permalinks;
        this.settings = settings;
    }

    /**
     * Looks up a redirect for the path and counts the hit if it is followed. The viewer is only
     * asked for if the redirect leads to content: guests are sent to the login and back to
     * {@code path} for {@code members} content; content the viewer may not read, or that is not
     * live, has no redirect.
     */
    @Transactional
    public Optional<Match> resolve(String path, Supplier<Viewer> viewer) {
        Optional<Redirect> found = find(path);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Redirect redirect = found.get();
        if (redirect.contentId == null) {
            count(redirect);
            return Optional.of(new Match(redirect.statusCode, redirect.targetPath));
        }
        return switch (contents.findById(viewer.get(), redirect.contentId)) {
            case ContentLookup.Found content -> {
                String target = permalinks.of(content.content(), settings.site());
                // The address may have become the source of a redirect since (even this one): no loops.
                if (find(target).isPresent()) {
                    yield Optional.empty();
                }
                count(redirect);
                yield Optional.of(new Match(redirect.statusCode, target));
            }
            case ContentLookup.LoginRequired ignored -> Optional.of(new Match(302,
                    "/login?next=" + URLEncoder.encode(path, StandardCharsets.UTF_8)));
            case ContentLookup.NotFound ignored -> Optional.empty();
        };
    }

    private Optional<Redirect> find(String path) {
        return entityManager.createQuery("from Redirect r where r.sourcePath = :path", Redirect.class)
                .setParameter("path", RedirectPaths.normalize(path))
                .getResultStream()
                .findFirst();
    }

    private void count(Redirect redirect) {
        entityManager.createQuery("update Redirect r set r.hits = r.hits + 1 where r.id = :id")
                .setParameter("id", redirect.id)
                .executeUpdate();
    }
}
