package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.importing.ImportMappings;
import de.mwmrs.nexura.core.importing.ImportedMedia;
import de.mwmrs.nexura.core.importing.ImportedUsers;
import de.mwmrs.nexura.core.importing.Mapping;
import de.mwmrs.nexura.core.importing.Outcome;
import de.mwmrs.nexura.core.importing.Result;
import de.mwmrs.nexura.core.media.MediaIngest;
import de.mwmrs.nexura.core.media.UnusableFileException;
import de.mwmrs.nexura.importer.convert.DocumentBuilder;
import de.mwmrs.nexura.importer.convert.MediaFiles;
import de.mwmrs.nexura.importer.convert.Remarks;
import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.report.Step;
import de.mwmrs.nexura.importer.wp.PhpFormatException;
import de.mwmrs.nexura.importer.wp.PhpUnserializer;
import de.mwmrs.nexura.importer.wp.WpAttachment;
import de.mwmrs.nexura.importer.wp.WpContent;
import de.mwmrs.nexura.importer.wp.WpText;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.SystemException;
import jakarta.transaction.Transaction;
import jakarta.transaction.TransactionManager;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Step 3: media (SPEC §16.2). Every attachment's file comes from {@code --wp-uploads-dir}, files
 * outside the media library that content refers to from {@code --wp-extra-dir}; both must stay inside
 * their directory. A converted file in {@code --wp-replacements-dir} takes precedence. SVG is not
 * imported, nor are missing, oversized or rejected files; all of them are reported. Images are
 * re-encoded outside any transaction, audio and video are never read as a whole. Every medium is
 * stored on its own, so one bad file does not stop the step.
 */
@ApplicationScoped
public class MediaStep implements ImportStep {

    static final String NOT_IMPORTED = "Nicht importiert";
    static final String NOT_REFERENCED = "Nicht importiert, kein Inhalt verweist darauf";
    private static final String UPLOADS = "/wp-content/uploads/";
    /** Remuxed audio and video ({@code remux-av.sh}), converted or scaled-down images ({@code convert-images.sh}). */
    private static final List<String> REPLACEMENTS = List.of(".mp4", ".m4a", ".jpg");

    private final ImportedMedia media;
    private final MediaIngest ingest;
    private final ImportMappings mappings;
    private final TransactionManager transactions;
    private final Optional<String> baseUrl;

    MediaStep(ImportedMedia media, MediaIngest ingest, ImportMappings mappings, TransactionManager transactions,
            NexuraConfig config) {
        this.baseUrl = config.site().baseUrl();
        this.media = media;
        this.ingest = ingest;
        this.mappings = mappings;
        this.transactions = transactions;
    }

    @Override
    public Step step() {
        return Step.MEDIA;
    }

    @Override
    public boolean ownTransactions() {
        return true;
    }

    @Override
    public void run(StepContext context) throws Exception {
        Path uploads = context.options().uploadsDir()
                .orElseThrow(() -> new IllegalStateException("--wp-uploads-dir is required for the media step"))
                .toRealPath();
        Optional<Path> replacements = realPath(context.options().replacementsDir());
        List<WpAttachment> attachments = context.source().attachments();
        for (WpAttachment attachment : attachments) {
            String label = "Medium " + attachment.id() + " („" + (attachment.file() == null ? attachment.title()
                    : attachment.file()) + "“)";
            guarded(context, label, () -> importAttachment(attachment, uploads, replacements, context, label));
        }
        importExtraFiles(context, attachments, replacements);
    }

    /** One bad file does not stop the step. */
    private static void guarded(StepContext context, String label, FileImport work) {
        try {
            work.run();
        } catch (RuntimeException | IOException e) {
            skip(context.report(), label, "Fehler beim Speichern (" + e.getClass().getSimpleName() + ")");
        }
    }

    private interface FileImport {
        void run() throws IOException;
    }

    private static void skip(ImportReport.Section report, String label, String reason) {
        report.count(Outcome.SKIPPED);
        report.remark(NOT_IMPORTED, label + ": " + reason);
    }

    private static Optional<Path> realPath(Optional<Path> dir) throws IOException {
        return dir.isEmpty() ? Optional.empty() : Optional.of(dir.get().toRealPath());
    }

    private void importAttachment(WpAttachment attachment, Path uploads, Optional<Path> replacements,
            StepContext context, String label) throws IOException {
        ImportReport.Section report = context.report();
        String skip = skipReason(attachment);
        if (skip != null) {
            skip(report, label, skip);
            return;
        }
        Optional<Path> replacement = replacement(replacements, UPLOADS + attachment.file());
        Optional<Path> file = replacement.isPresent() ? replacement : file(uploads, attachment.file());
        if (file.isEmpty()) {
            skip(report, label, "Datei fehlt oder liegt außerhalb des Upload-Verzeichnisses");
            return;
        }
        Path path = file.get();
        if (context.options().mediaOriginals() && replacement.isEmpty()) {
            path = original(uploads, attachment, path, report, label);
        }
        Long uploadedBy = mappings.find(SYSTEM, ImportedUsers.TYPE, Long.toString(attachment.author()))
                .map(Mapping::targetId).orElse(null);
        importFile(path, new ImportedMedia.ImportedFile(
                Long.toString(attachment.id()),
                displayName(path, replacement.isPresent()),
                MediaIngest.sha256(path),
                WpText.decodeEntities(attachment.alt()),
                WpText.plainText(attachment.caption()),
                uploadedBy,
                UsersStep.registered(attachment.dateGmt())), context, label);
    }

    /** Files of {@code --wp-extra-dir} that content refers to, as the content step resolves them. */
    private void importExtraFiles(StepContext context, List<WpAttachment> attachments, Optional<Path> replacements)
            throws Exception {
        List<ExtraDir> dirs = context.options().extraDirs();
        if (dirs.isEmpty()) {
            return;
        }
        Map<String, String> options = context.source().options(List.of("home", "siteurl"));
        RecordingLinks links = new RecordingLinks(new WpLinks(mappings, media,
                WpLinks.origins(context.options().siteUrl(), options, baseUrl), attachments, dirs));
        for (WpContent content : context.source().contents()) {
            new DocumentBuilder(links, new Remarks()).document(content.content());
        }
        for (ExtraDir extra : dirs) {
            Path dir = extra.dir().toRealPath();
            Set<Path> used = new HashSet<>();
            for (String url : links.paths()) {
                if (!url.startsWith(extra.prefix())) {
                    continue;
                }
                String label = "Datei „" + url + "“";
                guarded(context, label, () -> {
                    Optional<Path> source = file(dir, url.substring(extra.prefix().length()));
                    source.ifPresent(used::add);
                    Optional<Path> replacement = replacement(replacements, url);
                    Optional<Path> path = replacement.isPresent() ? replacement : source;
                    if (path.isEmpty()) {
                        skip(context.report(), label, "Datei fehlt oder liegt außerhalb von --wp-extra-dir");
                        return;
                    }
                    importFile(path.get(), new ImportedMedia.ImportedFile(ImportMappings.pathId(url),
                            displayName(path.get(), replacement.isPresent()), MediaIngest.sha256(path.get()),
                            null, null, null, null), context, label);
                });
            }
            try (Stream<Path> files = Files.walk(dir)) {
                files.filter(f -> Files.isRegularFile(f) && !used.contains(f)).sorted().forEach(f ->
                        context.report().remark(NOT_REFERENCED, extra.prefix() + dir.relativize(f)));
            }
        }
    }

    private void importFile(Path path, ImportedMedia.ImportedFile imported, StepContext context, String label)
            throws IOException {
        ImportReport.Section report = context.report();
        Optional<Result> reused = media.reuse(SYSTEM, imported);
        Result result;
        if (reused.isPresent()) {
            result = reused.get();
        } else {
            MediaIngest.Prepared prepared;
            try {
                prepared = outsideTransaction(() -> {
                    try {
                        return ingest.prepare(path);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
            } catch (UnusableFileException e) {
                skip(report, label, reason(e.reason()) + hint(e.reason(), path));
                return;
            }
            result = media.store(SYSTEM, imported, prepared, context.options().dryRun());
        }
        report.count(result.outcome());
        result.notes().forEach(note -> report.remark(
                result.outcome() == Outcome.LINKED ? "Verknüpft" : "Hinweise", label + ": " + note));
    }

    /** How a skipped file can still be imported, if a replacement helps. */
    static String hint(UnusableFileException.Reason reason, Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (reason == UnusableFileException.Reason.UNSUPPORTED_TYPE && MediaFiles.isAudioOrVideo(name)) {
            return " (Audio und Video: vorher umpacken, siehe --wp-replacements-dir)";
        }
        if (reason == UnusableFileException.Reason.TOO_MANY_PIXELS || reason == UnusableFileException.Reason.UNSUPPORTED_TYPE
                && (name.endsWith(".avif") || name.endsWith(".heic") || name.endsWith(".heif"))) {
            return " (Bilder: vorher umwandeln, siehe --wp-replacements-dir)";
        }
        return "";
    }

    /**
     * A converted file that replaces the one at the given path of the old site: the same path below
     * {@code --wp-replacements-dir} with the new extension appended.
     */
    static Optional<Path> replacement(Optional<Path> dir, String path) throws IOException {
        if (dir.isPresent()) {
            for (String extension : REPLACEMENTS) {
                Optional<Path> file = file(dir.get(), path.substring(1) + extension);
                if (file.isPresent()) {
                    return file;
                }
            }
        }
        return Optional.empty();
    }

    /** {@code film.mov.mp4} is shown as {@code film.mp4}. */
    static String displayName(Path path, boolean replacement) {
        String name = path.getFileName().toString();
        return replacement ? name.replaceFirst("\\.[^.]+(\\.[^.]+)$", "$1") : name;
    }

    /** Re-encoding must not run inside a transaction; in a dry run, the dry run's is suspended. */
    private <T> T outsideTransaction(Supplier<T> work) {
        if (!QuarkusTransaction.isActive()) {
            return work.get();
        }
        Transaction suspended;
        try {
            suspended = transactions.suspend();
        } catch (SystemException e) {
            throw new IllegalStateException(e);
        }
        try {
            return work.get();
        } finally {
            try {
                transactions.resume(suspended);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }

    static String skipReason(WpAttachment attachment) {
        String mime = attachment.mimeType() == null ? "" : attachment.mimeType().toLowerCase(Locale.ROOT);
        String file = attachment.file() == null ? "" : attachment.file().toLowerCase(Locale.ROOT);
        String ext = file.contains(".") ? file.substring(file.lastIndexOf('.') + 1) : "";
        if (attachment.file() == null || attachment.file().isBlank()) {
            return "ohne Datei";
        }
        if (mime.contains("svg") || ext.equals("svg") || ext.equals("svgz")) {
            return "SVG wird nicht importiert";
        }
        return null;
    }

    /** The file below the uploads directory; empty if missing, not a regular file or outside. */
    static Optional<Path> file(Path uploads, String relative) throws IOException {
        if (relative == null || relative.isBlank() || relative.contains("\0")) {
            return Optional.empty();
        }
        Path candidate = uploads.resolve(relative).normalize();
        if (!candidate.startsWith(uploads) || !Files.isRegularFile(candidate)) {
            return Optional.empty();
        }
        Path real = candidate.toRealPath();
        return real.startsWith(uploads) && Files.isRegularFile(real) ? Optional.of(real) : Optional.empty();
    }

    /** {@code original_image} from the metadata instead of the scaled main file, if usable. */
    private Path original(Path uploads, WpAttachment attachment, Path main, ImportReport.Section report, String label)
            throws IOException {
        String original = null;
        if (attachment.metadata() != null && PhpUnserializer.looksSerialized(attachment.metadata())) {
            try {
                if (PhpUnserializer.unserialize(attachment.metadata()) instanceof Map<?, ?> meta
                        && meta.get("original_image") instanceof String name && !name.contains("/")) {
                    original = name;
                }
            } catch (PhpFormatException e) {
                // no original
            }
        }
        if (original == null) {
            return main;
        }
        String dir = attachment.file().contains("/") ? attachment.file().substring(0, attachment.file().lastIndexOf('/') + 1) : "";
        Optional<Path> file = file(uploads, dir + original);
        if (file.isEmpty() || Files.size(file.get()) > ingest.maxUploadSize()) {
            report.remark("Hinweise", label + ": Original nicht verwendbar, Hauptdatei importiert");
            return main;
        }
        return file.get();
    }

    private static String reason(UnusableFileException.Reason reason) {
        return switch (reason) {
            case UNSUPPORTED_TYPE -> "kein erlaubter Dateityp";
            case TOO_LARGE -> "größer als die erlaubte Upload-Größe";
            case TOO_MANY_PIXELS -> "zu viele Pixel";
            case DAMAGED -> "beschädigt oder passt nicht zum Dateityp";
        };
    }
}
