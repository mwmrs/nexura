package de.mwmrs.nexura.app.api;

import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.editing.StaleVersionException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.Response;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jboss.resteasy.reactive.RestResponse;

/** Optimistic locking ({@code ETag}/{@code If-Match}, SPEC §14) and enum query parameters for the API. */
final class ApiParams {

    private static final Pattern VERSION_TAG = Pattern.compile("^(?:W/)?\"(\\d{1,18})\"$");

    private ApiParams() {
    }

    /** The version from {@code If-Match}: missing → 428; anything but a version tag cannot match → 409. */
    static long version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) {
            throw new WebApplicationException(Response.status(428, "Precondition Required").build());
        }
        Matcher matcher = VERSION_TAG.matcher(ifMatch.strip());
        if (!matcher.matches()) {
            throw new StaleVersionException();
        }
        return Long.parseLong(matcher.group(1));
    }

    static EntityTag tag(long version) {
        return new EntityTag(Long.toString(version));
    }

    static <T> RestResponse<T> withTag(T entity, long version) {
        return RestResponse.ResponseBuilder.ok(entity).tag(tag(version)).build();
    }

    static <T> T required(T body) {
        if (body == null) {
            throw new InvalidInputException("body", "is required");
        }
        return body;
    }

    /** A lower-case enum code; null for an empty value. */
    /** {@code true}, {@code false} or nothing; anything else is a 422 for the field. */
    static Boolean bool(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return switch (value) {
            case "true" -> Boolean.TRUE;
            case "false" -> Boolean.FALSE;
            default -> throw new InvalidInputException(field, "must be true or false");
        };
    }

    static <E extends Enum<E>> E parse(Class<E> type, String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        for (E constant : type.getEnumConstants()) {
            if (constant.name().toLowerCase(Locale.ROOT).equals(value)) {
                return constant;
            }
        }
        throw new InvalidInputException(field, "has an unknown value");
    }
}
