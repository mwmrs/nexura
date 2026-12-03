package de.mwmrs.nexura.app.auth;

import io.quarkus.security.identity.request.BaseAuthenticationRequest;

/** The API token from the {@code Authorization: Bearer} header. */
public class ApiTokenAuthenticationRequest extends BaseAuthenticationRequest {

    private final String token;

    public ApiTokenAuthenticationRequest(String token) {
        this.token = token;
    }

    public String token() {
        return token;
    }
}
