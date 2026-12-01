package de.mwmrs.nexura.core.media;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A {@code Range} request header (RFC 9110, section 14) for a file of known size. Only a single
 * byte range is served; several ranges or another unit count as no range, which is allowed.
 */
public sealed interface ByteRange {

    /** No usable range: send the whole file. */
    record Whole() implements ByteRange {
    }

    /** Bytes {@code from} to {@code to}, both included. */
    record Part(long from, long to) implements ByteRange {

        public long length() {
            return to - from + 1;
        }

        public String contentRange(long size) {
            return "bytes " + from + "-" + to + "/" + size;
        }
    }

    /** Starts behind the end of the file: 416. */
    record Unsatisfiable() implements ByteRange {
    }

    // At most 18 digits, so that every number fits into a long.
    Pattern SINGLE = Pattern.compile("bytes=(\\d{0,18})-(\\d{0,18})", Pattern.CASE_INSENSITIVE);

    /**
     * @param limit the longest part to answer with; a client asks again for the rest
     */
    static ByteRange parse(String header, long size, long limit) {
        Matcher matcher = header == null ? null : SINGLE.matcher(header.strip());
        if (matcher == null || !matcher.matches()) {
            return new Whole();
        }
        String first = matcher.group(1);
        String last = matcher.group(2);
        if (first.isEmpty() && last.isEmpty()) {
            return new Whole();
        }
        long from;
        long to;
        if (first.isEmpty()) {
            long suffix = Long.parseLong(last);
            if (suffix == 0) {
                return new Unsatisfiable();
            }
            from = Math.max(0, size - suffix);
            to = size - 1;
        } else {
            from = Long.parseLong(first);
            to = last.isEmpty() ? size - 1 : Long.parseLong(last);
            if (to < from && !last.isEmpty()) {
                return new Whole(); // invalid, hence ignored
            }
            if (from >= size) {
                return new Unsatisfiable();
            }
            to = Math.min(to, size - 1);
        }
        return new Part(from, Math.min(to, from + limit - 1));
    }
}
