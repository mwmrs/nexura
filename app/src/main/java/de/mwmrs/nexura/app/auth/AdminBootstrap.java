package de.mwmrs.nexura.app.auth;

import de.mwmrs.nexura.core.auth.InvitationService;
import de.mwmrs.nexura.core.config.NexuraConfig;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

/** First start: invites the admin from {@code nexura.bootstrap.admin-email} (SPEC §13.1). */
@Singleton
public class AdminBootstrap {

    private final NexuraConfig config;
    private final InvitationService invitations;

    AdminBootstrap(NexuraConfig config, InvitationService invitations) {
        this.config = config;
        this.invitations = invitations;
    }

    void onStart(@Observes StartupEvent event) {
        config.bootstrap().adminEmail().filter(email -> !email.isBlank()).ifPresent(invitations::bootstrapAdmin);
    }
}
