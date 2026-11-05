package de.mwmrs.nexura.core.redirect;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.util.Optional;

@ApplicationScoped
public class RedirectService {

    /** Where to send the client; {@code target} is null for 410 Gone. */
    public record Match(int statusCode, String target) {
    }

    private final EntityManager entityManager;

    RedirectService(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Looks up a redirect for the path and counts the hit. */
    @Transactional
    public Optional<Match> resolve(String path) {
        Optional<Redirect> redirect = entityManager
                .createQuery("from Redirect r where r.sourcePath = :path", Redirect.class)
                .setParameter("path", RedirectPaths.normalize(path))
                .getResultStream()
                .findFirst();
        redirect.ifPresent(r -> entityManager
                .createQuery("update Redirect r set r.hits = r.hits + 1 where r.id = :id")
                .setParameter("id", r.id)
                .executeUpdate());
        return redirect.map(r -> new Match(r.statusCode, r.targetPath));
    }
}
