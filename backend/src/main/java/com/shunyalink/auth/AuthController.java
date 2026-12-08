package com.shunyalink.auth;

import com.shunyalink.exception.BadRequestException;
import com.shunyalink.rate.RateLimiterService;
import com.shunyalink.security.ClientIpResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Endpoints for user registration, login, data recovery, and email verification")
public class AuthController {

    private final AuthService authService;
    private final RateLimiterService rateLimiterService;
    private final SessionService sessions;
    private final ClientIpResolver clientIpResolver;

    @org.springframework.beans.factory.annotation.Value("${app.frontend-url}")
    private String frontendUrl;

    public AuthController(AuthService authService, RateLimiterService rateLimiterService, SessionService sessions,
                          ClientIpResolver clientIpResolver) {
        this.authService = authService;
        this.rateLimiterService = rateLimiterService;
        this.sessions = sessions;
        this.clientIpResolver = clientIpResolver;
    }

    @Operation(summary = "Register a new user", description = "Creates a new user account and sends a verification email.")
    @PostMapping("/register")
    public AuthResponse register(@Valid @RequestBody RegisterRequest request, HttpServletRequest httpRequest,
                                 HttpServletResponse httpResponse) {
        String ip = clientIpResolver.rateLimitSubject(httpRequest);
        rateLimiterService.checkLimit("rate:register:" + ip, 5, 60);
        return signedIn(authService.register(request), httpResponse);
    }

    @Operation(summary = "Authenticate user", description = "Starts a session in HttpOnly cookies if the credentials are valid.")
    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest,
                              HttpServletResponse httpResponse) {
        String ip = clientIpResolver.rateLimitSubject(httpRequest);
        rateLimiterService.checkLimit("rate:login:" + ip, 10, 60);
        return signedIn(authService.login(request), httpResponse);
    }

    @Operation(summary = "Google OAuth login", description = "Authenticates user using a Google ID Token.")
    @PostMapping("/google")
    public AuthResponse googleLogin(@Valid @RequestBody GoogleTokenRequest request, HttpServletResponse httpResponse) {
        return signedIn(authService.googleLogin(request.getIdToken()), httpResponse);
    }

    /**
     * Exchanges the refresh cookie for new session cookies (ADR 0054). 204 when renewed. 409 when another tab renewed this
     * session a moment ago: the browser already holds the new cookies, so the caller just tries its request again. 401
     * when there is no session to renew, and the cookies are cleared.
     */
    @Operation(summary = "Renew the session", description = "Rotates the refresh cookie and issues a new access cookie.")
    @PostMapping("/refresh")
    public ResponseEntity<Void> refresh(HttpServletRequest request, HttpServletResponse response) {
        return switch (sessions.refresh(request, response)) {
            case ROTATED -> ResponseEntity.noContent().build();
            case RACE -> ResponseEntity.status(HttpStatus.CONFLICT).build();
            case INVALID -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        };
    }

    private AuthResponse signedIn(AuthResponse answer, HttpServletResponse response) {
        sessions.start(response, answer.getUserId(), answer.getEmail());
        return answer;
    }

    @Operation(summary = "Verify email address", description = "Activates user account using the token sent via email.")
    @GetMapping("/verify")
    public ResponseEntity<Void> verifyEmail(@RequestParam String token) {
        boolean verified = true;
        try {
            authService.verifyEmail(token);
        } catch (BadRequestException e) {
            verified = false; // too old, or already used: mail scanners open links too. The page explains what to do
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(frontendUrl + "/login?verified=" + verified))
                .build();
    }

    @Operation(summary = "Resend verification email", description = "Trigger a new verification email for a non-verified account.")
    @PostMapping("/resend-verification")
    public ResponseEntity<Void> resendVerification(@Valid @RequestBody EmailRequest request, HttpServletRequest httpRequest) {
        limitEmailSending("resend", request.email(), httpRequest);
        authService.resendVerificationEmail(request.email());
        return ResponseEntity.ok().build();
    }

    @Operation(summary = "Request password reset", description = "Sends a password reset link if an account exists. The response is identical either way.")
    @PostMapping("/forgot-password")
    public String forgotPassword(@Valid @RequestBody EmailRequest request, HttpServletRequest httpRequest) {
        limitEmailSending("forgot", request.email(), httpRequest);
        return authService.requestPasswordReset(request.email());
    }

    @Operation(summary = "Reset password", description = "Updates password using the secret token from the reset email and signs out all existing sessions.")
    @PostMapping("/reset-password")
    public String resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        return authService.resetPassword(request.token(), request.newPassword());
    }

    /**
     * Endpoints that send email: limited per client (one caller spamming many addresses) and per
     * address (many callers flooding one inbox), protecting both users and the mail quota.
     */
    private void limitEmailSending(String action, String email, HttpServletRequest httpRequest) {
        rateLimiterService.checkLimit("rate:" + action + ":ip:" + clientIpResolver.rateLimitSubject(httpRequest), 5, 3600);
        rateLimiterService.checkLimit("rate:" + action + ":email:" + AuthService.normalizeEmail(email), 3, 3600);
    }

    @Operation(summary = "Logout user", description = "Ends the session: the access token is refused from now on, its refresh tokens stop working, and the cookies are cleared.", security = @SecurityRequirement(name = "Bearer Authentication"))
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        sessions.end(request, response);
        return ResponseEntity.ok().build();
    }
}
