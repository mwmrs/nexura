package de.mwmrs.nexura.app.web;

import de.mwmrs.nexura.core.config.NexuraConfig;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.net.SocketAddress;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The client IP of a request (SPEC §13.4). Starts from the socket peer, not from Quarkus'
 * forwarded address, because Quarkus takes the leftmost {@code X-Forwarded-For} entry, which the
 * client controls. Forwarded headers count only if the peer is a trusted proxy:
 * {@code cf-connecting-ip} as is, {@code x-forwarded-for} from the right, skipping trusted proxies.
 */
@Singleton
public class ClientAddress {

    // IPv4 dotted quad or a string with a colon (IPv6): InetAddress then never does a DNS lookup.
    private static final Pattern IP_LITERAL = Pattern.compile(
            "^([0-9]{1,3}(\\.[0-9]{1,3}){3}|[0-9a-fA-F.]*:[0-9a-fA-F:.]{1,44})$");

    private final List<Cidr> trusted;
    private final String header;

    @Inject
    ClientAddress(NexuraConfig config) {
        this(config.trustedProxies(), config.clientIpHeader());
    }

    ClientAddress(String trustedProxies, String header) {
        this.trusted = parse(trustedProxies);
        this.header = header.toLowerCase(Locale.ROOT);
        if (!this.header.equals("x-forwarded-for") && !this.header.equals("cf-connecting-ip")) {
            throw new IllegalArgumentException("nexura.client-ip-header must be x-forwarded-for or cf-connecting-ip");
        }
    }

    public String of(HttpServerRequest request) {
        SocketAddress peer = request.connection() != null ? request.connection().remoteAddress() : null;
        String peerHost = peer != null ? peer.hostAddress() : null;
        return resolve(peerHost, request.getHeader(header));
    }

    String resolve(String peer, String headerValue) {
        if (peer == null || !isTrusted(peer) || headerValue == null) {
            return peer;
        }
        if (header.equals("cf-connecting-ip")) {
            String value = headerValue.strip();
            return isIp(value) ? value : peer;
        }
        String[] hops = headerValue.split(",");
        for (int i = hops.length - 1; i >= 0; i--) {
            String hop = hops[i].strip();
            if (!isIp(hop)) {
                return peer;
            }
            if (!isTrusted(hop)) {
                return hop;
            }
        }
        return peer;
    }

    private boolean isTrusted(String ip) {
        InetAddress address = address(ip);
        return address != null && trusted.stream().anyMatch(c -> c.contains(address));
    }

    private static boolean isIp(String value) {
        return IP_LITERAL.matcher(value).matches() && address(value) != null;
    }

    /** Parses IP literals only; never resolves host names. */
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

    private static List<Cidr> parse(String list) {
        List<Cidr> result = new ArrayList<>();
        for (String entry : list.split(",")) {
            String value = entry.strip();
            if (value.isEmpty()) {
                continue;
            }
            String[] parts = value.split("/", 2);
            InetAddress base = address(parts[0]);
            if (base == null) {
                throw new IllegalArgumentException("nexura.trusted-proxies: not an IP address or CIDR: " + value);
            }
            int bits = parts.length == 2 ? Integer.parseInt(parts[1]) : base.getAddress().length * 8;
            result.add(new Cidr(base.getAddress(), bits));
        }
        return List.copyOf(result);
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
