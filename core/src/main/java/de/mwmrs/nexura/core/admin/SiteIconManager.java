package de.mwmrs.nexura.core.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.Client;
import de.mwmrs.nexura.core.auth.CurrentSession;
import de.mwmrs.nexura.core.auth.IpHasher;
import de.mwmrs.nexura.core.auth.SecurityEvents;
import de.mwmrs.nexura.core.auth.SecurityEvents.Type;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.media.Media;
import de.mwmrs.nexura.core.media.MediaFormat;
import de.mwmrs.nexura.core.media.MediaVisibility;
import de.mwmrs.nexura.core.setting.Setting;
import de.mwmrs.nexura.core.setting.SiteSettings;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import java.util.Map;
import java.util.UUID;

/**
 * The icon of the website (SPEC §15, Design): a public image from the media library that belongs
 * to the site, not to a theme. Admins only, without re-authentication; changes are recorded in the
 * audit log. There is no version: the last change wins, as for the own author photo.
 */
@ApplicationScoped
public class SiteIconManager {

    /** iOS shows icons with 180 pixels; browsers load the file for every tab, so it stays small. */
    static final int MIN_SIZE = 180;
    static final int MAX_SIZE = 1024;
    /** The sides may differ by 1/20: logos are often cut a few pixels off the square. */
    private static final int TOLERANCE = 20;

    private final EntityManager entityManager;
    private final ObjectMapper json;
    private final SecurityEvents events;
    private final IpHasher ipHasher;
    private final Event<SiteChanged> siteChanged;

    SiteIconManager(EntityManager entityManager, ObjectMapper json, SecurityEvents events, IpHasher ipHasher,
            Event<SiteChanged> siteChanged) {
        this.entityManager = entityManager;
        this.json = json;
        this.events = events;
        this.ipHasher = ipHasher;
        this.siteChanged = siteChanged;
    }

    public SiteIcon get(CurrentSession actor) {
        requireAdmin(actor);
        Setting setting = entityManager.find(Setting.class, SiteSettings.ICON);
        return new SiteIcon(setting == null ? null : publicId(setting.value.asLong()));
    }

    /** Sets the icon, or removes it if {@code mediaId} is null; the current icon changes nothing. */
    @Transactional
    public SiteIcon update(CurrentSession actor, UUID mediaId, Client client) {
        requireAdmin(actor);
        Setting setting = entityManager.find(Setting.class, SiteSettings.ICON, LockModeType.PESSIMISTIC_WRITE);
        UUID current = setting == null ? null : publicId(setting.value.asLong());
        if (mediaId == null ? setting == null : mediaId.equals(current)) {
            return new SiteIcon(current);
        }
        if (mediaId == null) {
            entityManager.remove(setting);
        } else {
            Media media = usable(mediaId);
            boolean created = setting == null;
            if (created) {
                setting = new Setting();
                setting.key = SiteSettings.ICON;
            }
            setting.value = json.getNodeFactory().numberNode(media.id);
            setting.updatedBy = actor.userId();
            if (created) {
                // Only now: the INSERT takes the values the entity has here.
                entityManager.persist(setting);
            }
        }
        entityManager.flush();
        events.record(Type.SITE_ICON_CHANGED, actor.userId(), ipHasher.hash(client.ip()),
                mediaId == null ? Map.of() : Map.of("media", mediaId.toString()));
        siteChanged.fire(new SiteChanged("site icon changed"));
        return new SiteIcon(mediaId);
    }

    /** Locks the medium, so that it is not deleted at the same time. Admins see every medium. */
    private Media usable(UUID mediaId) {
        Media media = entityManager.createQuery("from Media m where m.publicId = :id and m.deletedAt is null",
                        Media.class)
                .setParameter("id", mediaId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultStream()
                .findFirst()
                .orElseThrow(() -> invalid("refers to an unknown medium"));
        if (media.format != MediaFormat.PNG && media.format != MediaFormat.JPEG) {
            throw invalid("must be a PNG or JPEG image");
        }
        if (media.visibility != MediaVisibility.PUBLIC) {
            throw invalid("must be public");
        }
        int shorter = Math.min(media.width, media.height);
        int longer = Math.max(media.width, media.height);
        if ((longer - shorter) * TOLERANCE > longer) {
            throw invalid("must be square");
        }
        if (shorter < MIN_SIZE || longer > MAX_SIZE) {
            throw invalid("must be between " + MIN_SIZE + " and " + MAX_SIZE + " pixels wide and high");
        }
        return media;
    }

    private UUID publicId(long id) {
        return entityManager.createQuery("select m.publicId from Media m where m.id = :id", UUID.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst()
                .orElse(null);
    }

    private static InvalidInputException invalid(String message) {
        return new InvalidInputException("mediaId", message);
    }

    private static void requireAdmin(CurrentSession actor) {
        if (actor == null || actor.role() != Role.ADMIN) {
            throw new ActionForbiddenException("change the site icon");
        }
    }
}
