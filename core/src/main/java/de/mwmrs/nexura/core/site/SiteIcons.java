package de.mwmrs.nexura.core.site;

import de.mwmrs.nexura.core.media.MediaDelivery;
import de.mwmrs.nexura.core.setting.SettingsService;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;

/** The icon of the website for browsers and home screens (SPEC §8.1), the same for every visitor. */
@ApplicationScoped
public class SiteIcons {

    private final SettingsService settings;
    private final MediaDelivery delivery;

    SiteIcons(SettingsService settings, MediaDelivery delivery) {
        this.settings = settings;
        this.delivery = delivery;
    }

    /** Empty if no icon is set or its image is no longer public. */
    public Optional<MediaDelivery.File> icon() {
        return Optional.ofNullable(settings.site().iconMediaId()).flatMap(delivery::publicImage);
    }
}
