package de.mwmrs.nexura.app.web;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A list of IP networks from configuration ({@code 10.0.0.0/8, 2001:db8::/32, 192.0.2.7}).
 * Accepts IP literals only and never resolves host names.
 */
public final class Networks {

    // IPv4 dotted quad or a string with a colon (IPv6): InetAddress then never does a DNS lookup.
    private static final Pattern IP_LITERAL = Pattern.compile(
            "^([0-9]{1,3}(\\.[0-9]{1,3}){3}|[0-9a-fA-F.]*:[0-9a-fA-F:.]{1,44})$");

    private final List<Cidr> entries;

    private Networks(List<Cidr> entries) {
        this.entries = entries;
    }

    /**
     * Parses a comma-separated list; blank entries are skipped.
     *
     * @param property named in the error message
     * @throws IllegalArgumentException for an entry that is not an IP address or CIDR
     */
    public static Networks parse(String list, String property) {
        List<Cidr> result = new ArrayList<>();
        for (String entry : list.split(",")) {
            String value = entry.strip();
            if (value.isEmpty()) {
                continue;
            }
            String[] parts = value.split("/", 2);
            InetAddress base = address(parts[0]);
            boolean validPrefix = parts.length == 1 || parts[1].matches("[0-9]{1,3}");
            if (base == null || !validPrefix) {
                throw new IllegalArgumentException(property + ": not an IP address or CIDR: " + value);
            }
            int max = base.getAddress().length * 8;
            int bits = parts.length == 2 ? Integer.parseInt(parts[1]) : max;
            if (bits > max) {
                throw new IllegalArgumentException(property + ": prefix longer than the address: " + value);
            }
            result.add(new Cidr(base.getAddress(), bits));
        }
        return new Networks(List.copyOf(result));
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /** Whether {@code ip} (an IP literal; anything else is never contained) lies in one of the networks. */
    public boolean contains(String ip) {
        InetAddress address = ip == null ? null : address(ip);
        return address != null && entries.stream().anyMatch(c -> c.contains(address));
    }

    /** Whether {@code value} is an IP literal. */
    static boolean isIp(String value) {
        return address(value) != null;
    }

    private static InetAddress address(String ip) {
        if (!IP_LITERAL.matcher(ip).matches()) {
            return null;
        }
        try {
            return InetAddress.getByName(ip);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    private record Cidr(byte[] base, int bits) {

        boolean contains(InetAddress address) {
            byte[] candidate = address.getAddress();
            if (candidate.length != base.length) {
                return false;
            }
            for (int i = 0; i < bits; i++) {
                int mask = 0x80 >> (i % 8);
                if ((candidate[i / 8] & mask) != (base[i / 8] & mask)) {
                    return false;
                }
            }
            return true;
        }
    }
}
