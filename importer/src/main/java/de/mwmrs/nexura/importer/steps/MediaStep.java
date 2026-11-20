package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.core.importing.ImportMappings;
import de.mwmrs.nexura.core.importing.ImportedMedia;
import de.mwmrs.nexura.core.importing.ImportedUsers;
import de.mwmrs.nexura.core.importing.Mapping;
import de.mwmrs.nexura.core.importing.Outcome;
import de.mwmrs.nexura.core.importing.Result;
import de.mwmrs.nexura.core.media.MediaIngest;
import de.mwmrs.nexura.core.media.UnusableFileException;
import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.report.Step;
import de.mwmrs.nexura.importer.wp.PhpFormatException;
import de.mwmrs.nexura.importer.wp.PhpUnserializer;
import de.mwmrs.nexura.importer.wp.WpAttachment;
import de.mwmrs.nexura.importer.wp.WpText;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.SystemException;
import jakarta.transaction.Transaction;
import jakarta.transaction.TransactionManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Step 3: media (SPEC §16.2). Every attachment's file comes from {@code --wp-uploads-dir} and must
 * stay inside it. SVG, audio and video are not imported, nor are missing, oversized or rejected
 * files; all of them are reported. Files are re-encoded outside any transaction; every medium is
 * stored on its own, so one bad file does not stop the step.
 */
@ApplicationScoped
public class MediaStep implements ImportStep {

    static final String NOT_IMPORTED = "Nicht importiert";
    private static final Set<String> AUDIO_VIDEO = Set.of("mp3", "m4a", "ogg", "oga", "wav", "flac", "aac", "wma",
            "mp4", "m4v", "mov", "webm", "ogv", "avi", "wmv", "mkv", "3gp");

    private final ImportedMedia media;
    private final MediaIngest ingest;
    private final ImportMappings mappings;
    private final TransactionManager transactions;

    MediaStep(ImportedMedia media, MediaIngest ingest, ImportMappings mappings, TransactionManager transactions) {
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
        ImportReport.Section report = context.report();
        Path uploads = context.options().uploadsDir()
                .orElseThrow(() -> new IllegalStateException("--wp-uploads-dir is required for the media step"))
                .toRealPath();
        for (WpAttachment attachment : context.source().attachments()) {
            String label = "Medium " + attachment.id() + " („" + (attachment.file() == null ? attachment.title()
                    : attachment.file()) + "“)";
            try {
                importOne(attachment, uploads, context, label);
            } catch (RuntimeException | IOException e) {
                report.count(Outcome.SKIPPED);
                report.remark(NOT_IMPORTED, label + ": Fehler beim Speichern (" + e.getClass().getSimpleName() + ")");
            }
        }
    }

    private void importOne(WpAttachment attachment, Path uploads, StepContext context, String label) throws IOException {
        ImportReport.Section report = context.report();
        String skip = skipReason(attachment);
        if (skip != null) {
            report.count(Outcome.SKIPPED);
            report.remark(NOT_IMPORTED, label + ": " + skip);
            return;
        }
        Optional<Path> file = file(uploads, attachment.file());
        if (file.isEmpty()) {
            report.count(Outcome.SKIPPED);
            report.remark(NOT_IMPORTED, label + ": Datei fehlt oder liegt außerhalb des Upload-Verzeichnisses");
            return;
        }
        Path path = file.get();
        if (context.options().mediaOriginals()) {
            path = original(uploads, attachment, path, report, label);
        }
        if (Files.size(path) > ingest.maxUploadSize()) {
            report.count(Outcome.SKIPPED);
            report.remark(NOT_IMPORTED, label + ": größer als die erlaubte Upload-Größe");
            return;
        }
        byte[] data = Files.readAllBytes(path);
        Long uploadedBy = mappings.find(SYSTEM, ImportedUsers.TYPE, Long.toString(attachment.author()))
                .map(Mapping::targetId).orElse(null);
        ImportedMedia.ImportedFile imported = new ImportedMedia.ImportedFile(
                Long.toString(attachment.id()),
                path.getFileName().toString(),
                MediaIngest.sha256(data),
                WpText.decodeEntities(attachment.alt()),
                WpText.plainText(attachment.caption()),
                uploadedBy,
                UsersStep.registered(attachment.dateGmt()));
        Optional<Result> reused = media.reuse(SYSTEM, imported);
        Result result;
        if (reused.isPresent()) {
            result = reused.get();
        } else {
            MediaIngest.Prepared prepared;
            try {
                prepared = outsideTransaction(() -> ingest.prepare(data));
            } catch (UnusableFileException e) {
                report.count(Outcome.SKIPPED);
                report.remark(NOT_IMPORTED, label + ": " + reason(e.reason()));
                return;
            }
            result = media.store(SYSTEM, imported, prepared, context.options().dryRun());
        }
        report.count(result.outcome());
        result.notes().forEach(note -> report.remark(
                result.outcome() == Outcome.LINKED ? "Verknüpft" : "Hinweise", label + ": " + note));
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
        if (mime.startsWith("audio/") || mime.startsWith("video/") || AUDIO_VIDEO.contains(ext)) {
            return "Audio und Video werden nicht importiert";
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
            case UNSUPPORTED_TYPE -> "kein JPEG, PNG, GIF, WebP oder PDF";
            case TOO_LARGE -> "größer als die erlaubte Upload-Größe";
            case TOO_MANY_PIXELS -> "zu viele Pixel";
            case DAMAGED -> "beschädigt oder passt nicht zum Dateityp";
        };
    }
}
