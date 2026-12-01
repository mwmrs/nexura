package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.core.importing.ImportMappings;
import de.mwmrs.nexura.core.importing.ImportedMedia;
import de.mwmrs.nexura.core.link.SiteUrls;
import de.mwmrs.nexura.importer.convert.DocumentBuilder;
import de.mwmrs.nexura.importer.convert.Links;
import de.mwmrs.nexura.importer.convert.MediaFiles;
import de.mwmrs.nexura.importer.wp.PhpFormatException;
import de.mwmrs.nexura.importer.wp.PhpUnserializer;
import de.mwmrs.nexura.importer.wp.WpAttachment;
import de.mwmrs.nexura.importer.wp.WpText;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Resolves media and own addresses for the content step (SPEC §16.3): attachments by ID, URLs into
 * {@code wp-content/uploads} (also size variants {@code -300x200} and {@code -scaled}) and
 * {@code --wp-extra-dir} by their file, and addresses of the old site and of {@code base-url} as paths.
 */
final class WpLinks implements Links {

    private static final String UPLOADS = "/wp-content/uploads/";
    private static final Pattern SIZE = Pattern.compile("-[0-9]{1,5}x[0-9]{1,5}(?=\\.[A-Za-z0-9]+$)");
    private static final Pattern SCALED = Pattern.compile("-(?:scaled|rotated)(?=\\.[A-Za-z0-9]+$)");

    private final ImportMappings mappings;
    private final ImportedMedia media;
    private final List<String> origins;
    private final List<String> hosts;
    private final Map<String, Long> attachmentsByFile = new HashMap<>();
    private final Map<Long, String> files = new HashMap<>();
    private final List<String> extraPrefixes;
    private final Map<String, Optional<ImportedMedia.Ref>> refs = new HashMap<>();

    WpLinks(ImportMappings mappings, ImportedMedia media, Collection<String> origins, List<WpAttachment> attachments,
            List<ExtraDir> extraDirs) {
        this.extraPrefixes = extraDirs.stream().map(ExtraDir::prefix).toList();
        this.mappings = mappings;
        this.media = media;
        this.origins = origins.stream().filter(o -> o != null && !o.isBlank()).map(String::strip).distinct().toList();
        this.hosts = this.origins.stream().map(WpLinks::host).filter(h -> h != null).toList();
        for (WpAttachment a : attachments) {
            if (a.file() == null || a.file().isBlank()) {
                continue;
            }
            files.put(a.id(), a.file());
            index(a.file(), a.id());
            index(SCALED.matcher(a.file()).replaceAll(""), a.id());
            original(a).ifPresent(original -> index(original, a.id()));
        }
    }

    @Override
    public Optional<Upload.Imported> attachment(long attachmentId) {
        return ref(Long.toString(attachmentId)).map(WpLinks::imported);
    }

    private static Upload.Imported imported(ImportedMedia.Ref ref) {
        return new Upload.Imported(ref.publicId(), ref.path(), ref.kind());
    }

    /** The decoded path of a URL below a {@code --wp-extra-dir} prefix. */
    Optional<String> extraPath(String url) {
        return ownPath(url).filter(path -> extraPrefixes.stream().anyMatch(path::startsWith))
                .map(path -> WpText.percentDecode(path.replaceAll("[?#].*$", "")));
    }

    /** The path of an address of the old site, still encoded. */
    private Optional<String> ownPath(String url) {
        if (url == null || url.isBlank()) {
            return Optional.empty();
        }
        String value = url.strip().startsWith("//") ? "https:" + url.strip() : url.strip();
        return Optional.ofNullable(value.startsWith("/") ? value : isOwn(value) ? relativize(value) : null);
    }

    @Override
    public Upload upload(String url) {
        String path = ownPath(url).orElse(null);
        if (path == null) {
            return new Upload.None();
        }
        Optional<String> extra = extraPath(url);
        if (extra.isPresent()) {
            return ref(ImportMappings.pathId(extra.get())).<Upload>map(WpLinks::imported)
                    .orElseGet(() -> new Upload.Skipped(DocumentBuilder.filename(path), "nicht importiert"));
        }
        if (!path.startsWith(UPLOADS)) {
            // No dead address of the old site for a player.
            return path.startsWith("/wp-content/") && MediaFiles.isAudioOrVideo(path)
                    ? new Upload.Skipped(DocumentBuilder.filename(path), "liegt in keinem --wp-extra-dir")
                    : new Upload.None();
        }
        String relative = WpText.percentDecode(path.substring(UPLOADS.length()).replaceAll("[?#].*$", ""));
        String filename = relative.substring(relative.lastIndexOf('/') + 1);
        Long id = attachmentsByFile.get(key(relative));
        if (id == null) {
            id = attachmentsByFile.get(key(SIZE.matcher(relative).replaceAll("")));
        }
        if (id == null) {
            return new Upload.Skipped(filename, "nicht in der Mediathek");
        }
        Optional<ImportedMedia.Ref> ref = ref(Long.toString(id));
        if (ref.isEmpty()) {
            String file = files.getOrDefault(id, filename);
            return new Upload.Skipped(file.substring(file.lastIndexOf('/') + 1), "nicht importiert");
        }
        return imported(ref.get());
    }

    @Override
    public String relativize(String url) {
        if (url == null) {
            return null;
        }
        String relative = SiteUrls.relativize(url, origins);
        if (!relative.equals(url)) {
            return relative;
        }
        // Addresses java.net.URI rejects (spaces, umlauts) are shortened by their prefix.
        String lower = url.strip().toLowerCase(Locale.ROOT);
        for (String host : hosts) {
            for (String scheme : new String[] {"https://", "http://"}) {
                String prefix = scheme + host;
                if (lower.startsWith(prefix) && (lower.length() == prefix.length()
                        || "/?#".indexOf(lower.charAt(prefix.length())) >= 0)) {
                    String rest = url.strip().substring(prefix.length());
                    return rest.isEmpty() || rest.charAt(0) != '/' ? "/" + rest : rest;
                }
            }
        }
        return url;
    }

    @Override
    public boolean isOwn(String url) {
        return url != null && !relativize(url).equals(url);
    }

    private Optional<ImportedMedia.Ref> ref(String sourceId) {
        return refs.computeIfAbsent(sourceId, id -> mappings.find(ImportStep.SYSTEM, ImportedMedia.TYPE, id)
                .flatMap(m -> media.ref(m.targetId())));
    }

    private void index(String file, long id) {
        attachmentsByFile.putIfAbsent(key(file), id);
    }

    private static String key(String file) {
        return file.toLowerCase(Locale.ROOT);
    }

    private static Optional<String> original(WpAttachment a) {
        if (a.metadata() == null || !PhpUnserializer.looksSerialized(a.metadata())) {
            return Optional.empty();
        }
        try {
            if (PhpUnserializer.unserialize(a.metadata()) instanceof Map<?, ?> meta
                    && meta.get("original_image") instanceof String name && !name.contains("/")) {
                String dir = a.file().contains("/") ? a.file().substring(0, a.file().lastIndexOf('/') + 1) : "";
                return Optional.of(dir + name);
            }
        } catch (PhpFormatException e) {
            // none
        }
        return Optional.empty();
    }

    private static String host(String origin) {
        try {
            URI uri = new URI(origin);
            return uri.getHost() == null ? null : uri.getHost().toLowerCase(Locale.ROOT)
                    + (uri.getPort() > 0 ? ":" + uri.getPort() : "");
        } catch (Exception e) {
            return null;
        }
    }

    /** The own origins: {@code --wp-site-url}, the options {@code home}/{@code siteurl} and {@code base-url}. */
    static List<String> origins(Optional<URI> siteUrl, Map<String, String> options, Optional<String> baseUrl) {
        List<String> origins = new ArrayList<>();
        siteUrl.map(URI::toString).ifPresent(origins::add);
        Optional.ofNullable(options.get("home")).ifPresent(origins::add);
        Optional.ofNullable(options.get("siteurl")).ifPresent(origins::add);
        baseUrl.ifPresent(origins::add);
        return origins;
    }
}
