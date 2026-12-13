package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.auth.Client;
import de.mwmrs.nexura.core.auth.IpHasher;
import de.mwmrs.nexura.core.auth.SecurityEvents;
import de.mwmrs.nexura.core.auth.SecurityEvents.Type;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.editing.ContentEditor;
import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.editing.StaleVersionException;
import de.mwmrs.nexura.core.editing.Violation;
import de.mwmrs.nexura.core.media.Media;
import de.mwmrs.nexura.core.media.MediaFormat;
import de.mwmrs.nexura.core.media.MediaImages;
import de.mwmrs.nexura.core.media.MediaIngest;
import de.mwmrs.nexura.core.media.MediaKind;
import de.mwmrs.nexura.core.media.MediaRules;
import de.mwmrs.nexura.core.media.MediaStorage;
import de.mwmrs.nexura.core.media.MediaVisibility;
import de.mwmrs.nexura.core.media.StockFilenames;
import de.mwmrs.nexura.core.media.UnusableFileException;
import de.mwmrs.nexura.core.media.UnusableFileException.Reason;
import de.mwmrs.nexura.core.media.UploadThrottle;
import de.mwmrs.nexura.core.setting.Setting;
import de.mwmrs.nexura.core.setting.SiteSettings;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.plugin.PluginEvents;
import de.mwmrs.nexura.plugin.event.MediaUploaded;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jboss.logging.Logger;

/**
 * The media library for the admin (SPEC §11, §14). Everyone from contributor up sees public media
 * and their own protected ones, admins and editors see all; authors and above upload; admins and
 * editors change every medium, authors their own; only admins and editors delete (SPEC §6.1).
 *
 * <p>An upload is checked by its signature, images are re-encoded outside any transaction, the
 * file goes to the bucket and only then is the row written. An upload identical to a medium the
 * uploader may see returns that medium instead of storing the file twice.
 */
@ApplicationScoped
public class MediaManager {

    private static final Logger LOG = Logger.getLogger(MediaManager.class);

    static final int MAX_FILENAME = 255;
    static final int MAX_ALT = 1000;
    static final int MAX_CAPTION = 2000;
    static final int MAX_USAGE = 50;
    static final int MAX_AI_IDS = 500;

    private final EntityManager entityManager;
    private final MediaIngest ingest;
    private final MediaStorage storage;
    private final MediaImages urls;
    private final ContentEditor contents;
    private final UploadThrottle throttle;
    private final SecurityEvents events;
    private final IpHasher ipHasher;
    private final NexuraConfig.Media config;
    private final MediaVisibility defaultVisibility;
    private final MediaRules mediaRules;
    private final Clock clock;
    private final Event<SiteChanged> siteChanged;
    private final PluginEvents pluginEvents;

    MediaManager(EntityManager entityManager, MediaIngest ingest, MediaStorage storage, MediaImages urls,
            ContentEditor contents, UploadThrottle throttle, SecurityEvents events, IpHasher ipHasher,
            NexuraConfig config, Clock clock, Event<SiteChanged> siteChanged, PluginEvents pluginEvents,
            MediaRules mediaRules) {
        this.mediaRules = mediaRules;
        this.defaultVisibility = MediaVisibility.byDefault(config);
        this.siteChanged = siteChanged;
        this.pluginEvents = pluginEvents;
        this.entityManager = entityManager;
        this.ingest = ingest;
        this.storage = storage;
        this.urls = urls;
        this.contents = contents;
        this.throttle = throttle;
        this.events = events;
        this.ipHasher = ipHasher;
        this.config = config.media();
        this.clock = clock;
    }

    /** Media newest first that match the filter. */
    public MediaList list(Viewer viewer, MediaFilter filter, int page, int size) {
        requireStaff(viewer);
        Lists.checkPage(page, size);
        Condition matching = matching(viewer, filter);
        long total = matching.bind(entityManager.createQuery("select count(m) from Media m where "
                + matching.hql(), Long.class)).getSingleResult();
        List<Media> rows = matching.bind(entityManager.createQuery("from Media m where " + matching.hql()
                        + " order by m.createdAt desc, m.id desc", Media.class))
                .setFirstResult((page - 1) * size)
                .setMaxResults(size)
                .getResultList();
        Map<Long, String> names = uploaderNames(rows);
        List<MediaDetail> items = rows.stream().map(m -> detail(viewer, m, names.get(m.uploadedBy))).toList();
        return new MediaList(items, total, page, size);
    }

    /**
     * Allows or forbids AI processing (#101) for the given images or all images matching the
     * filter; other media are left alone. Only the flag changes: neither the version (the importer
     * would take the medium for edited) nor anything guests see.
     */
    @Transactional
    public AiAllowedResult setAiAllowed(Viewer viewer, MediaFilter filter, AiAllowedInput input) {
        requireStaff(viewer);
        if (!MediaRules.isManager(viewer)) {
            throw new ActionForbiddenException("change AI processing");
        }
        List<Violation> violations = new ArrayList<>();
        if (input.allowed() == null) {
            violations.add(new Violation("allowed", "is required"));
        }
        boolean all = Boolean.TRUE.equals(input.all());
        if (all == (input.ids() != null)) {
            violations.add(new Violation("ids", "must be given unless all is true"));
        } else if (input.ids() != null && input.ids().size() > MAX_AI_IDS) {
            violations.add(new Violation("ids", "must have at most " + MAX_AI_IDS + " entries"));
        }
        Lists.throwIfAny(violations);
        Condition matching = all ? matching(viewer, filter) : visible(viewer);
        Map<String, Object> parameters = new HashMap<>(matching.parameters());
        parameters.put("images", MediaFormat.of(MediaKind.IMAGE));
        parameters.put("allowed", input.allowed());
        String where = matching.hql() + " and m.format in :images and m.aiAllowed <> :allowed";
        if (!all) {
            if (input.ids().isEmpty()) {
                return new AiAllowedResult(0L);
            }
            where += " and m.publicId in :ids";
            parameters.put("ids", input.ids());
        }
        Condition target = new Condition(where, parameters);
        // A bulk update leaves version and updated_at alone, as intended.
        int changed = target.bind(entityManager.createQuery("update Media m set m.aiAllowed = :allowed where "
                + target.hql())).executeUpdate();
        return new AiAllowedResult((long) changed);
    }

    public MediaDetail get(Viewer viewer, UUID id) {
        requireStaff(viewer);
        return detail(viewer, load(viewer, id));
    }

    /**
     * Where the medium is used. The content is filtered in the query by the same rule as the
     * content list; references from other content only count towards {@code hidden}.
     */
    public MediaUsage usage(Viewer viewer, UUID id) {
        requireStaff(viewer);
        Media media = load(viewer, id);
        Condition visible = contents.visible(viewer);
        // As in delete(): references from blocks and the featured image.
        String references = "(exists (select 1 from ContentMedia cm where cm.contentId = c.id and cm.mediaId = :media)"
                + " or c.featuredMediaId = :media)";
        long all = entityManager.createQuery("select count(c) from Content c where " + references, Long.class)
                .setParameter("media", media.id)
                .getSingleResult();
        long total = visible.bind(entityManager.createQuery("select count(c) from Content c where " + references
                        + " and " + visible.hql(), Long.class))
                .setParameter("media", media.id)
                .getSingleResult();
        List<MediaUse> items = visible.bind(entityManager.createQuery("from Content c where " + references
                        + " and " + visible.hql() + " order by c.updatedAt desc, c.id desc", Content.class))
                .setParameter("media", media.id)
                .setMaxResults(MAX_USAGE)
                .getResultStream()
                .map(c -> new MediaUse(c.id, c.type, c.status, c.title, media.id.equals(c.featuredMediaId)))
                .toList();
        long photoUsers = entityManager.createQuery("select count(u) from AppUser u where u.photoMediaId = :media",
                        Long.class)
                .setParameter("media", media.id)
                .getSingleResult();
        return new MediaUsage(items, total, all - total, photoUsers, isSiteIcon(media));
    }

    /**
     * Checks, re-encodes and stores an upload. Rejected files are recorded as security events;
     * every attempt counts towards the user's upload limit.
     */
    public UploadResult upload(Viewer viewer, Client client, MediaUpload upload) {
        requireUpload(viewer);
        if (!throttle.tryAcquire(viewer.userId())) {
            throw new UploadLimitException();
        }
        List<Violation> violations = new ArrayList<>();
        String alt = text(upload.alt(), "alt", MAX_ALT, violations);
        String caption = text(upload.caption(), "caption", MAX_CAPTION, violations);
        Lists.throwIfAny(violations);
        MediaVisibility visibility = upload.visibility() == null ? defaultVisibility : upload.visibility();
        byte[] data = upload.data();
        if (data == null || data.length == 0) {
            throw new InvalidInputException("file", "is required");
        }
        if (data.length > config.maxUploadSize()) {
            throw reject(viewer, client, Reason.TOO_LARGE);
        }
        String sha256 = MediaIngest.sha256(data);
        Optional<Media> duplicate = duplicate(viewer, sha256);
        if (duplicate.isPresent()) {
            return new UploadResult(detail(viewer, duplicate.get()), false);
        }

        MediaIngest.Prepared prepared;
        try {
            prepared = ingest.prepare(data);
        } catch (UnusableFileException e) {
            throw reject(viewer, client, e.reason());
        }
        MediaFormat format = prepared.format();
        byte[] stored = prepared.data();
        Integer width = prepared.width();
        Integer height = prepared.height();

        Media media = new Media();
        media.publicId = UUID.randomUUID();
        media.storageKey = MediaStorage.originalKey(media.publicId, format);
        media.originalFilename = filename(upload.filename(), format);
        media.format = format;
        media.sizeBytes = stored.length;
        media.sha256 = sha256;
        media.width = width;
        media.height = height;
        media.altText = alt;
        media.caption = caption;
        media.visibility = visibility;
        // Public images may go to the AI provider unless someone forbids it (#101).
        media.aiAllowed = format.isImage() && visibility == MediaVisibility.PUBLIC;
        media.uploadedBy = viewer.userId();
        storage.put(media.storageKey, stored, format);
        UploadResult result;
        try {
            result = QuarkusTransaction.requiringNew().call(() -> insertOrFind(viewer, media));
        } catch (RuntimeException e) {
            removeQuietly(media.storageKey);
            throw e;
        }
        if (!result.created()) {
            removeQuietly(media.storageKey);
        }
        return result;
    }

    /**
     * Inserts the medium, or finds an identical one the viewer may see; the caller then removes the
     * stored object after the commit. Runs in the caller's transaction.
     */
    UploadResult insertOrFind(Viewer viewer, Media media) {
        // Two identical uploads at the same time: the second one finds the first.
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtextextended(?1, 0))")
                .setParameter(1, media.sha256)
                .getSingleResult();
        Optional<Media> raced = duplicate(viewer, media.sha256);
        if (raced.isPresent()) {
            return new UploadResult(detail(viewer, raced.get()), false);
        }
        entityManager.persist(media);
        entityManager.flush();
        entityManager.refresh(media);
        pluginEvents.fire(new MediaUploaded(media.id, media.publicId, media.format.mimeType()));
        return new UploadResult(detail(viewer, media), true);
    }

    /** Replaces alt text, caption and visibility. */
    @Transactional
    public MediaDetail update(Viewer viewer, UUID id, long expectedVersion, MediaInput input) {
        requireStaff(viewer);
        Media media = load(viewer, id);
        if (!mayWrite(viewer, media)) {
            throw new ActionForbiddenException("change media");
        }
        requireVersion(media.version, expectedVersion);
        List<Violation> violations = new ArrayList<>();
        String alt = text(input.alt(), "alt", MAX_ALT, violations);
        String caption = text(input.caption(), "caption", MAX_CAPTION, violations);
        if (input.visibility() == null) {
            violations.add(new Violation("visibility", "is required"));
        }
        Lists.throwIfAny(violations);
        if (Boolean.TRUE.equals(input.altAi()) && viewer.isAdmin() && media.aiAllowed && alt != null) {
            // An admin took over an AI suggestion unchanged (#101).
            media.altAi = true;
        } else if (!Objects.equals(media.altText, alt)) {
            // A person changed the text, so it is no longer the AI's (#101).
            media.altAi = false;
        }
        media.altText = alt;
        media.caption = caption;
        media.visibility = input.visibility();
        flush();
        siteChanged.fire(new SiteChanged("media updated"));
        return detail(viewer, media);
    }

    /**
     * Deletes softly; the file stays in the bucket. Refused while content refers to the medium
     * (SPEC §5.4), a user has it as author photo or it is the icon of the website.
     */
    @Transactional
    public void delete(Viewer viewer, Client client, UUID id, long expectedVersion) {
        requireStaff(viewer);
        Media media = load(viewer, id);
        if (!mayDelete(viewer)) {
            throw new ActionForbiddenException("delete media");
        }
        requireVersion(media.version, expectedVersion);
        long references = ((Number) entityManager.createNativeQuery("SELECT (SELECT count(*) FROM content_media"
                        + " WHERE media_id = ?1) + (SELECT count(*) FROM content WHERE featured_media_id = ?1)"
                        + " + (SELECT count(*) FROM app_user WHERE photo_media_id = ?1)")
                .setParameter(1, media.id)
                .getSingleResult()).longValue();
        if (references > 0 || isSiteIcon(media)) {
            throw new MediaInUseException();
        }
        media.deletedAt = OffsetDateTime.now(clock);
        flush();
        siteChanged.fire(new SiteChanged("media deleted"));
        events.record(Type.MEDIA_DELETED, viewer.userId(), ipHasher.hash(client.ip()),
                Map.of("media_id", media.id, "visibility", media.visibility.code()));
    }

    // Internals

    private boolean isSiteIcon(Media media) {
        Setting icon = entityManager.find(Setting.class, SiteSettings.ICON);
        return icon != null && icon.value.asLong() == media.id;
    }

    /** Media the viewer may see in the library; never deleted ones. */
    private Condition visible(Viewer viewer) {
        return mediaRules.libraryVisible(viewer);
    }

    /** Media the viewer may see in the library that match the filter. */
    private Condition matching(Viewer viewer, MediaFilter filter) {
        Condition visible = visible(viewer);
        StringBuilder where = new StringBuilder(visible.hql());
        Map<String, Object> parameters = new HashMap<>(visible.parameters());
        if (filter.kind() != null) {
            where.append(" and m.format in :formats");
            parameters.put("formats", MediaFormat.of(filter.kind()));
        }
        if (filter.visibility() != null) {
            where.append(" and m.visibility = :visibility");
            parameters.put("visibility", filter.visibility());
        }
        if (filter.aiAllowed() != null) {
            where.append(" and m.aiAllowed = :aiAllowed");
            parameters.put("aiAllowed", filter.aiAllowed());
        }
        if (filter.altAi() != null) {
            where.append(" and m.altAi = :altAi");
            parameters.put("altAi", filter.altAi());
        }
        if (filter.altMissing() != null) {
            where.append(filter.altMissing() ? " and coalesce(m.altText, '') = ''" : " and coalesce(m.altText, '') <> ''");
        }
        if (filter.stock() != null) {
            where.append(filter.stock() ? " and " : " and not ").append(StockFilenames.hql("m"));
        }
        String like = Lists.likePattern(filter.search());
        if (like != null) {
            where.append(" and (lower(m.originalFilename) like :search escape '\\'"
                    + " or lower(coalesce(m.altText, '')) like :search escape '\\'"
                    + " or lower(coalesce(m.caption, '')) like :search escape '\\')");
            parameters.put("search", like);
        }
        return new Condition(where.toString(), parameters);
    }

    /** Unknown, deleted and invisible media answer alike. */
    private Media load(Viewer viewer, UUID id) {
        Condition visible = visible(viewer);
        return visible.bind(entityManager.createQuery("from Media m where m.publicId = :id and " + visible.hql(),
                        Media.class))
                .setParameter("id", id)
                .getResultStream()
                .findFirst()
                .orElseThrow(() -> new UnknownRecordException("media"));
    }

    private Optional<Media> duplicate(Viewer viewer, String sha256) {
        Condition visible = visible(viewer);
        return visible.bind(entityManager.createQuery("from Media m where m.sha256 = :sha256 and " + visible.hql()
                        + " order by m.id", Media.class))
                .setParameter("sha256", sha256)
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
    }

    /** Records the rejected upload and answers with the rule it breaks, as a 422 for {@code file}. */
    InvalidInputException reject(Viewer viewer, Client client, Reason reason) {
        return reject(viewer, client, reason, switch (reason) {
            case UNSUPPORTED_TYPE -> "must be a JPEG, PNG, GIF, WebP, PDF, MP3, M4A, MP4 or WebM file";
            case TOO_LARGE -> tooLarge(config.maxUploadSize());
            case TOO_MANY_PIXELS -> "must not have more than " + megapixels(config.maxPixels())
                    + " megapixels (WebP: " + megapixels(config.maxWebpPixels()) + ")";
            case DAMAGED -> "is damaged or does not match its file type";
        });
    }

    InvalidInputException reject(Viewer viewer, Client client, Reason reason, String message) {
        events.record(Type.MEDIA_REJECTED, viewer.userId(), ipHasher.hash(client.ip()),
                Map.of("reason", reason.name().toLowerCase(Locale.ROOT)));
        return new InvalidInputException("file", message);
    }

    static String tooLarge(long limit) {
        return "must not be larger than " + megabytes(limit) + " MB";
    }

    private static String megabytes(long bytes) {
        return formatMillions(bytes / (1024.0 * 1024.0));
    }

    private static String megapixels(long pixels) {
        return formatMillions(pixels / 1_000_000.0);
    }

    private static String formatMillions(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : String.format(Locale.ROOT, "%.1f", value);
    }

    void removeQuietly(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException e) {
            LOG.warnf(e, "Could not remove the orphaned object %s", key);
        }
    }

    private static boolean mayWrite(Viewer viewer, Media media) {
        return viewer.role() == Role.ADMIN || viewer.role() == Role.EDITOR
                || (viewer.role() == Role.AUTHOR && viewer.userId().equals(media.uploadedBy));
    }

    private static boolean mayDelete(Viewer viewer) {
        return viewer.role() == Role.ADMIN || viewer.role() == Role.EDITOR;
    }

    private static void requireStaff(Viewer viewer) {
        if (!viewer.isAuthenticated() || !viewer.role().isStaff()) {
            throw new ActionForbiddenException("read media");
        }
    }

    static void requireUpload(Viewer viewer) {
        if (!viewer.isAuthenticated()
                || (viewer.role() != Role.ADMIN && viewer.role() != Role.EDITOR && viewer.role() != Role.AUTHOR)) {
            throw new ActionForbiddenException("upload media");
        }
    }

    private static void requireVersion(long version, long expected) {
        if (version != expected) {
            throw new StaleVersionException();
        }
    }

    private void flush() {
        try {
            entityManager.flush();
        } catch (OptimisticLockException e) {
            throw new StaleVersionException();
        }
    }

    static String text(String value, String field, int max, List<Violation> violations) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.strip();
        if (text.length() > max) {
            violations.add(new Violation(field, "must have at most " + max + " characters"));
        }
        return text;
    }

    /** The name without any path and control characters, for display only. */
    static String filename(String value, MediaFormat format) {
        String name = cleanName(value);
        return name.isEmpty() || name.equals(".") || name.equals("..") ? "datei." + format.extension() : name;
    }

    /** Like {@link #filename}, but empty if nothing remains. */
    static String cleanName(String value) {
        String name = value == null ? "" : value;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.codePoints()
                .filter(c -> !Character.isISOControl(c) && Character.getType(c) != Character.FORMAT)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString()
                .strip();
        return name.length() > MAX_FILENAME ? name.substring(0, MAX_FILENAME) : name;
    }

    private Map<Long, String> uploaderNames(List<Media> media) {
        List<Long> ids = media.stream().map(m -> m.uploadedBy).filter(id -> id != null).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return entityManager.createQuery("from AppUser u where u.id in :ids", AppUser.class)
                .setParameter("ids", ids)
                .getResultStream()
                .collect(Collectors.toMap(u -> u.id, u -> u.displayName == null ? u.username : u.displayName));
    }

    private MediaDetail detail(Viewer viewer, Media media) {
        String name = media.uploadedBy == null ? null : uploaderNames(List.of(media)).get(media.uploadedBy);
        return detail(viewer, media, name);
    }

    private MediaDetail detail(Viewer viewer, Media media, String uploaderName) {
        return new MediaDetail(media.publicId, media.originalFilename, media.format, media.sizeBytes,
                MediaImages.originalUrl(media), urls.thumbnailUrl(media), media.width,
                media.height, media.altText, media.caption, media.aiAllowed, media.altAi, media.visibility, media.uploadedBy, uploaderName,
                media.createdAt, media.updatedAt, media.version,
                new MediaPermissions(mayWrite(viewer, media), mayDelete(viewer),
                        media.format.isImage() && MediaRules.isManager(viewer)));
    }
}
