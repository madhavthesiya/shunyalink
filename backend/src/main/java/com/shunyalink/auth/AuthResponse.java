package com.shunyalink.auth;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The answer to a sign-in. The session itself is in cookies (ADR 0054). {@code token} is the old bearer token, still sent
 * while pages loaded before the cookies may be open; it goes once the site uses only cookies.
 */
public class AuthResponse {

    @JsonIgnore
    private final Long userId;
    private final String token;
    private final String email;
    private final String name;

    public AuthResponse(Long userId, String token, String email, String name) {
        this.userId = userId;
        this.token = token;
        this.email = email;
        this.name = name;
    }

    @JsonIgnore
    @Schema(hidden = true)
    public Long getUserId() { return userId; }
    @Schema(deprecated = true, description = "Bearer token for pages that predate the session cookies. Going away.")
    public String getToken() { return token; }
    public String getEmail() { return email; }
    public String getName() { return name; }
}
