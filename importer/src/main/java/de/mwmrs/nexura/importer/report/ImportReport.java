package de.mwmrs.nexura.importer.report;

import de.mwmrs.nexura.core.importing.Outcome;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The import report (SPEC §16.4): counts per step and remarks, printed to the console and written
 * as {@code import-report-<timestamp>.md}. Callers name records by source ID and login, title or
 * slug, never by e-mail address, and never pass password hashes.
 */
public class ImportReport {

    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final DateTimeFormatter TEXT_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'");

    private final OffsetDateTime startedAt;
    private final boolean dryRun;
    private final Map<Step, Section> sections = new EnumMap<>(Step.class);
    private final List<String> general = new ArrayList<>();

    public ImportReport(OffsetDateTime startedAt, boolean dryRun) {
        this.startedAt = startedAt.withOffsetSameInstant(ZoneOffset.UTC);
        this.dryRun = dryRun;
    }

    public Section section(Step step) {
        return sections.computeIfAbsent(step, s -> new Section());
    }

    /** A remark that belongs to no step. */
    public void note(String text) {
        general.add(text);
    }

    public boolean failed() {
        return sections.values().stream().anyMatch(s -> s.failure != null);
    }

    public String fileName() {
        return "import-report-" + FILE_TIME.format(startedAt) + ".md";
    }

    public Path write(Path directory) throws IOException {
        Files.createDirectories(directory);
        Path file = directory.resolve(fileName());
        Files.writeString(file, markdown());
        return file;
    }

    public String markdown() {
        StringBuilder out = new StringBuilder();
        out.append("# Import-Bericht\n\n");
        out.append("- Beginn: ").append(TEXT_TIME.format(startedAt)).append('\n');
        out.append("- Quelle: WordPress\n");
        if (dryRun) {
            out.append("- **Probelauf (`--dry-run`): Es wurde nichts gespeichert.**\n");
        }
        out.append("- Ergebnis: ").append(failed() ? "**mit Fehlern abgebrochen**" : "ohne Fehler").append('\n');
        for (String note : general) {
            out.append("- ").append(note).append('\n');
        }
        for (Map.Entry<Step, Section> entry : sections.entrySet()) {
            Section section = entry.getValue();
            out.append("\n## ").append(entry.getKey().title()).append("\n\n");
            if (section.skippedReason != null) {
                out.append(section.skippedReason).append('\n');
                continue;
            }
            if (!section.counts.isEmpty()) {
                out.append("| Ergebnis | Anzahl |\n|---|---:|\n");
                section.counts.forEach((label, count) ->
                        out.append("| ").append(label).append(" | ").append(count).append(" |\n"));
            }
            if (section.failure != null) {
                out.append("\n**Fehler:** ").append(section.failure)
                        .append(" Der Schritt wurde zurückgerollt, die folgenden Schritte nicht ausgeführt.\n");
            }
            section.remarks.forEach((category, lines) -> {
                out.append("\n### ").append(category).append(" (").append(lines.size()).append(")\n\n");
                lines.forEach(line -> out.append("- ").append(line).append('\n'));
            });
        }
        return out.toString();
    }

    /** Counts and remarks of one step. */
    public static final class Section {

        private final Map<String, Integer> counts = new LinkedHashMap<>();
        private final Map<String, List<String>> remarks = new LinkedHashMap<>();
        private String failure;
        private String skippedReason;

        public void count(Outcome outcome) {
            count(switch (outcome) {
                case CREATED -> "neu angelegt";
                case UPDATED -> "aktualisiert";
                case UNCHANGED -> "unverändert";
                case LINKED -> "mit Vorhandenem verknüpft";
                case KEPT -> "in Nexura geändert, beibehalten";
                case SKIPPED -> "übersprungen";
            });
        }

        public void count(String label) {
            counts.merge(label, 1, Integer::sum);
        }

        /** A remark under a category heading, e.g. "Warnungen" or "Geänderte Slugs". */
        public void remark(String category, String text) {
            remarks.computeIfAbsent(category, c -> new ArrayList<>()).add(text);
        }

        public void fail(String message) {
            failure = message;
        }

        public void skip(String reason) {
            skippedReason = reason;
        }

        public Map<String, Integer> counts() {
            return Map.copyOf(counts);
        }

        public List<String> remarks(String category) {
            return List.copyOf(remarks.getOrDefault(category, List.of()));
        }
    }
}
