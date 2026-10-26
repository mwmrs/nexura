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
