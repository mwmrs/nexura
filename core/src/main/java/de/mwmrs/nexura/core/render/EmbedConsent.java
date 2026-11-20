package de.mwmrs.nexura.core.render;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import jakarta.enterprise.context.RequestScoped;

/**
 * Whether the visitor asked to load the embeds of this page (SPEC §7.2): the link "Video
 * abspielen"/"Diagramm anzeigen" leads to the same page with {@value #PARAMETER}{@code =1}, and
 * then the players are rendered directly as iframes. This works in themes without JavaScript;
 * themes with JavaScript load the player in place instead. Without it, no request goes to the
 * provider.
 */
@RequestScoped
public class EmbedConsent {

    /** Query parameter that loads the embeds. */
    public static final String PARAMETER = "embeds";

    private boolean given;

    public void give() {
        given = true;
    }

    /** Through a method, so that the client proxy delegates to the request's instance. */
    public boolean isGiven() {
        return given;
    }

    /** True if given in the current request; false outside a request. */
    public static boolean given() {
        ArcContainer container = Arc.container();
        return container != null && container.requestContext().isActive()
                && container.instance(EmbedConsent.class).get().isGiven();
    }
}
