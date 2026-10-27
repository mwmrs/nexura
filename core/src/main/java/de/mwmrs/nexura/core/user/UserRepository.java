package de.mwmrs.nexura.core.user;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class UserRepository implements PanacheRepository<AppUser> {

    public Optional<AppUser> findActiveByUsername(String username) {
        return find("lower(username) = lower(?1) and active = true", username).firstResultOptional();
    }

    /** Login name: username or e-mail address, case-insensitive. */
    public Optional<AppUser> findActiveByLogin(String login) {
        return find("(lower(username) = lower(?1) or lower(email) = lower(?1)) and active = true", login)
                .firstResultOptional();
    }

    public Optional<AppUser> findByEmail(String email) {
        return find("lower(email) = lower(?1)", email).firstResultOptional();
    }

    public Optional<AppUser> findBySlug(String slug) {
        return find("slug", slug).firstResultOptional();
    }

    public List<Long> groupIds(long userId) {
        return getEntityManager()
                .createNativeQuery("SELECT group_id FROM user_group_member WHERE user_id = ?1", Long.class)
                .setParameter(1, userId)
                .getResultList();
    }
}
