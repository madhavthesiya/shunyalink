package com.shunyalink.auth;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The answer to a sign-in: who signed in. The session itself is in cookies page scripts can't read (ADR 0054), so no
 * token is ever in this body.
 */
public class AuthResponse {

    @JsonIgnore
    private final Long userId;
    private final String email;
    private final String name;

    public AuthResponse(Long userId, String email, String name) {
        this.userId = userId;
        this.email = email;
        this.name = name;
    }

    @JsonIgnore
    @Schema(hidden = true)
    public Long getUserId() { return userId; }
    public String getEmail() { return email; }
    public String getName() { return name; }
}
