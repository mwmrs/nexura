package de.mwmrs.nexura.app.web;

import de.mwmrs.nexura.core.config.NexuraConfig;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.net.SocketAddress;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.Locale;

/**
 * The client IP of a request (SPEC §13.4). Starts from the socket peer, not from Quarkus'
 * forwarded address, because Quarkus takes the leftmost {@code X-Forwarded-For} entry, which the
 * client controls. Forwarded headers count only if the peer is a trusted proxy:
 * {@code cf-connecting-ip} as is, {@code x-forwarded-for} from the right, skipping trusted proxies.
 */
@Singleton
public class ClientAddress {

    private final Networks trusted;
    private final String header;

    @Inject
    ClientAddress(NexuraConfig config) {
        this(config.trustedProxies(), config.clientIpHeader());
    }

    ClientAddress(String trustedProxies, String header) {
        this.trusted = Networks.parse(trustedProxies, "nexura.trusted-proxies");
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
        return trusted.contains(ip);
    }

    private static boolean isIp(String value) {
        return Networks.isIp(value);
    }
}
