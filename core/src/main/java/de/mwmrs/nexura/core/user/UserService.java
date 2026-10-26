package de.mwmrs.nexura.core.user;

import de.mwmrs.nexura.core.access.Viewer;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Read access to users. Account management follows in M2/M3. */
@ApplicationScoped
public class UserService {

    private final UserRepository users;

    UserService(UserRepository users) {
        this.users = users;
    }

    /** The viewer for an authenticated username; anonymous if the account is unknown or inactive. */
    public Viewer viewerFor(String username) {
        return users.findActiveByUsername(username)
                .map(user -> Viewer.user(user.id, user.role, user.displayName,
                        new HashSet<>(users.groupIds(user.id))))
                .orElse(Viewer.ANONYMOUS);
    }

    public Optional<AppUser> findBySlug(String slug) {
        return users.findBySlug(slug);
    }

    public Optional<AppUser> findById(long id) {
        return users.findByIdOptional(id);
    }

    public Map<Long, AppUser> findByIds(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return users.list("id in ?1", ids).stream().collect(Collectors.toMap(u -> u.id, Function.identity()));
    }
}
