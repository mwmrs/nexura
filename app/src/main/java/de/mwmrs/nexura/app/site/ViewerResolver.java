package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.user.UserService;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.RequestScoped;

/** The viewer of the current request. Until login exists (M2) only tests sign in. */
@RequestScoped
public class ViewerResolver {

    private final SecurityIdentity identity;
    private final UserService userService;
    private Viewer viewer;

    ViewerResolver(SecurityIdentity identity, UserService userService) {
        this.identity = identity;
        this.userService = userService;
    }

    public Viewer viewer() {
        if (viewer == null) {
            viewer = identity.isAnonymous() ? Viewer.ANONYMOUS : userService.viewerFor(identity.getPrincipal().getName());
        }
        return viewer;
    }
}
