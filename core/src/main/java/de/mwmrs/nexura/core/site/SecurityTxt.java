package de.mwmrs.nexura.core.site;

import de.mwmrs.nexura.core.config.NexuraConfig;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * {@code /.well-known/security.txt} after RFC 9116, from {@code nexura.security-txt.*}. Fields
 * are written in the order of the RFC; {@code Expires} moves along day by day, so the file never
 * goes stale and its ETag changes at most once a day.
 */
public final class SecurityTxt {

    public static final String PATH = "/.well-known/security.txt";

    private SecurityTxt() {
    }

    /** Configuration errors; checked at startup in every mode, so a typo never ships. */
    public static List<String> check(NexuraConfig.SecurityTxt config) {
        List<String> violations = new ArrayList<>();
        for (String contact : config.contact().orElse(List.of())) {
            if (!isUri(contact, "mailto") && !isUri(contact, "https")) {
                violations.add("nexura.security-txt.contact must be mailto: or https: URIs: " + contact);
            }
        }
        config.policy().filter(policy -> !isUri(policy, "https"))
                .ifPresent(policy -> violations.add("nexura.security-txt.policy must be an https: URL"));
        if (!config.preferredLanguages().matches("[A-Za-z0-9-]+(\\s*,\\s*[A-Za-z0-9-]+)*")) {
            violations.add("nexura.security-txt.preferred-languages must be a comma-separated list of language tags");
        }
        if (config.expiresDays() < 1 || config.expiresDays() > 365) {
            violations.add("nexura.security-txt.expires-days must lie between 1 and 365");
        }
        return violations;
    }

    /** The file; empty without a contact. {@code canonical} is its absolute URL. */
    public static Optional<String> render(NexuraConfig.SecurityTxt config, String canonical, Clock clock) {
        List<String> contacts = config.contact().orElse(List.of());
        if (contacts.isEmpty()) {
            return Optional.empty();
        }
        Instant expires = Instant.now(clock).truncatedTo(ChronoUnit.DAYS).plus(config.expiresDays(), ChronoUnit.DAYS);
        StringBuilder out = new StringBuilder();
        contacts.forEach(contact -> out.append("Contact: ").append(contact).append('\n'));
        out.append("Expires: ").append(DateTimeFormatter.ISO_INSTANT.format(expires)).append('\n');
        config.policy().ifPresent(policy -> out.append("Policy: ").append(policy).append('\n'));
        out.append("Preferred-Languages: ").append(config.preferredLanguages().replaceAll("\\s*,\\s*", ", "))
                .append('\n');
        out.append("Canonical: ").append(canonical).append('\n');
        return Optional.of(out.toString());
    }

    private static boolean isUri(String value, String scheme) {
        if (value.chars().anyMatch(c -> c <= ' ' || c == 0x7f)) {
            return false;
        }
        try {
            URI uri = new URI(value);
            return scheme.equalsIgnoreCase(uri.getScheme())
                    && (scheme.equals("mailto") ? uri.getSchemeSpecificPart().contains("@") : uri.getHost() != null);
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
