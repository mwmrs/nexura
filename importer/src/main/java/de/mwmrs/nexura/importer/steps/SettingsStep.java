package de.mwmrs.nexura.importer.steps;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import de.mwmrs.nexura.core.importing.ImportMappings;
import de.mwmrs.nexura.core.importing.ImportedRedirects;
import de.mwmrs.nexura.core.importing.ImportedSettings;
import de.mwmrs.nexura.core.importing.Mapping;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.report.Step;
import de.mwmrs.nexura.importer.wp.WpText;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Step 7: site settings (SPEC §16.2). {@code page_on_front} refers to a page and is set only if
 * that page has been imported (content step, M7.3); {@code date_format} has no counterpart in
 * Nexura and is only reported; a {@code permalink_structure} that matches none of Nexura's
 * patterns leaves the pattern as it is (old URLs get redirects in M7.4).
 */
@ApplicationScoped
public class SettingsStep implements ImportStep {

    static final List<String> OPTIONS = List.of("blogname", "blogdescription", "timezone_string", "gmt_offset",
            "posts_per_page", "show_on_front", "page_on_front", "permalink_structure", "date_format");
    private static final String CHANGED = "Übernommen";
    private static final String NOT_TAKEN = "Nicht übernommen";

    private final ImportedSettings settings;
    private final ImportMappings mappings;
    private final SettingsService current;
    private final ImportedRedirects redirects;

    SettingsStep(ImportedSettings settings, ImportMappings mappings, SettingsService current,
            ImportedRedirects redirects) {
        this.redirects = redirects;
        this.settings = settings;
        this.mappings = mappings;
        this.current = current;
    }

    @Override
    public Step step() {
        return Step.SETTINGS;
    }

    @Override
    public void run(StepContext context) throws Exception {
        ImportReport.Section report = context.report();
        Map<String, String> options = context.source().options(OPTIONS);

        text(options, "blogname").map(WpText::decodeEntities)
                .ifPresent(title -> put(report, "site.title", TextNode.valueOf(title.strip())));
        if (options.containsKey("blogdescription")) {
            put(report, "site.tagline", TextNode.valueOf(WpText.decodeEntities(options.get("blogdescription")).strip()));
        }
        timezone(options, report).ifPresent(zone -> put(report, "site.timezone", TextNode.valueOf(zone)));
        postsPerPage(options, report).ifPresent(n -> put(report, "reading.posts_per_page", IntNode.valueOf(n)));
        frontPage(options, report).ifPresent(front -> put(report, "reading.front_page_public", TextNode.valueOf(front)));

        String structure = options.getOrDefault("permalink_structure", "");
        Optional<String> pattern = WpPermalinks.pattern(structure);
        if (pattern.isPresent()) {
            put(report, "permalink.post_pattern", TextNode.valueOf(pattern.get()));
        } else {
            report.remark(NOT_TAKEN, "Permalink-Struktur „" + (structure.isBlank() ? "?p=<ID>" : structure)
                    + "“ passt zu keinem Nexura-Muster; es bleibt bei „" + current.site().postPattern()
                    + "“, die alten Adressen werden weitergeleitet");
        }
        text(options, "date_format").ifPresent(format -> report.remark(NOT_TAKEN,
                "Datumsformat „" + format + "“: Nexura formatiert Daten nach der Sprache der Website"));
    }

    private void put(ImportReport.Section report, String key, JsonNode value) {
        boolean changed = settings.put(key, value);
        report.count(changed ? "geändert" : "unverändert");
        if (changed) {
            report.remark(CHANGED, "`" + key + "` = " + value);
        }
    }

    private static Optional<String> timezone(Map<String, String> options, ImportReport.Section report) {
        Optional<String> name = text(options, "timezone_string");
        if (name.isPresent()) {
            try {
                return Optional.of(ZoneId.of(name.get()).getId());
            } catch (DateTimeException e) {
                report.remark(NOT_TAKEN, "Zeitzone „" + name.get() + "“ ist unbekannt");
                return Optional.empty();
            }
        }
        Optional<String> offset = text(options, "gmt_offset");
        if (offset.isEmpty()) {
            return Optional.empty();
        }
        try {
            double hours = Double.parseDouble(offset.get());
            if (hours == Math.rint(hours) && Math.abs(hours) <= 14) {
                int h = (int) hours;
                // POSIX style: Etc/GMT-1 is one hour ahead of UTC.
                return Optional.of(h == 0 ? "UTC" : "Etc/GMT" + (h > 0 ? "-" : "+") + Math.abs(h));
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        report.remark(NOT_TAKEN, "Zeitzone als Abstand „" + offset.get() + "“ ohne Ortsangabe;"
                + " bitte in Nexura eine Zeitzone wählen");
        return Optional.empty();
    }

    private static Optional<Integer> postsPerPage(Map<String, String> options, ImportReport.Section report) {
        Optional<String> value = text(options, "posts_per_page");
        if (value.isEmpty()) {
            return Optional.empty();
        }
        try {
            int n = Integer.parseInt(value.get());
            int clamped = Math.clamp(n, 1, 100);
            if (clamped != n) {
                report.remark("Hinweise", "Beiträge pro Seite: " + n + " auf " + clamped + " begrenzt");
            }
            return Optional.of(clamped);
        } catch (NumberFormatException e) {
            report.remark(NOT_TAKEN, "Beiträge pro Seite „" + value.get() + "“ ist keine Zahl");
            return Optional.empty();
        }
    }

    private Optional<String> frontPage(Map<String, String> options, ImportReport.Section report) {
        String show = options.getOrDefault("show_on_front", "posts");
        if (!"page".equals(show)) {
            return Optional.of("posts");
        }
        String page = options.getOrDefault("page_on_front", "0").strip();
        Optional<Mapping> mapping = page.equals("0") ? Optional.empty() : mappings.find(SYSTEM, "page", page);
        if (mapping.isEmpty()) {
            report.remark(NOT_TAKEN, "Startseite ist die WordPress-Seite " + page
                    + ", die (noch) nicht importiert ist; die Startseite bleibt unverändert");
            return Optional.empty();
        }
        if (redirects.publicPath(mapping.get().targetId()).isEmpty()) {
            report.remark("Hinweise", "Startseite ist die WordPress-Seite " + page + ", die Gäste nicht sehen; sie"
                    + " bekommen stattdessen die Beitragsliste (siehe --public-ids)");
        }
        return Optional.of(Long.toString(mapping.get().targetId()));
    }

    private static Optional<String> text(Map<String, String> options, String name) {
        String value = options.get(name);
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(value.strip());
    }
}
