package de.mwmrs.nexura.app.auth;

import io.quarkus.security.identity.request.BaseAuthenticationRequest;

/** The session token from the cookie. */
public class SessionAuthenticationRequest extends BaseAuthenticationRequest {

    private final String token;

    public SessionAuthenticationRequest(String token) {
        this.token = token;
    }

    public String token() {
        return token;
    }
}
