package com.shunyalink.auth;

import com.shunyalink.BaseIntegrationTest;
import com.shunyalink.security.JwtService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Plan PR 7b (ADR 0054): the session in HttpOnly cookies. Signing in sets them, they authenticate the API, a state-changing
 * request that relies on them must prove it came from our own pages, the refresh token is replaced on every use, a copied
 * one ends the whole session, and signing out ends it everywhere it matters.
 */
@AutoConfigureMockMvc
class SessionCookiesIntegrationTest extends BaseIntegrationTest {

    private static final String EMAIL = "cookie@session.example";
    private static final String PASSWORD = "correct horse battery";

    @Autowired private MockMvc http;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder passwords;
    @Autowired private SessionService sessions;
    @Autowired private JwtService jwt;

    private long user;

    @BeforeEach
    void anAccount() {
        removeTestData();
        user = jdbc.queryForObject("INSERT INTO users (email, name, password, email_verified) VALUES (?, 'C', ?, TRUE) RETURNING id",
                Long.class, EMAIL, passwords.encode(PASSWORD));
    }

    @AfterEach
    void removeTestData() {
        jdbc.update("DELETE FROM users WHERE email = ?", EMAIL);
    }

    @Test
    void signingIn_setsThreeCookies_andOnlyTheHintIsReadableByScripts() throws Exception {
        MockHttpServletResponse response = signIn();

        Map<String, String> set = setCookies(response);
        assertThat(set.get("sl_access")).contains("Path=/api;").contains("HttpOnly").contains("Secure").contains("SameSite=Lax")
                .contains("Max-Age=900");
        assertThat(set.get("sl_refresh")).contains("Path=/api/v1/auth;").contains("HttpOnly").contains("Secure")
                .contains("SameSite=Lax").contains("Max-Age=2592000");
        assertThat(set.get("sl_signed_in")).startsWith("sl_signed_in=1;").contains("Path=/;").doesNotContain("HttpOnly");
        assertThat(response.getContentAsString()).as("the body says who signed in, and holds no credential")
                .contains("\"email\":\"" + EMAIL + "\"").doesNotContain("token").doesNotContain(value(set, "sl_access"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM auth_refresh_token WHERE token_hash = ?", Integer.class,
                value(set, "sl_refresh"))).as("the token itself is never stored, only its hash").isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM auth_refresh_token WHERE token_hash = ?", Integer.class,
                RefreshTokens.hash(value(set, "sl_refresh")))).isOne();
    }

    @Test
    void theAccessCookie_authenticatesTheApi() throws Exception {
        Map<String, String> set = setCookies(signIn());

        http.perform(get("/api/v1/profile/me").cookie(cookie(set, "sl_access"))).andExpect(status().isOk());
        http.perform(get("/api/v1/profile/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void aChangeThatReliesOnTheCookies_needsTheHeaderOnlyOurPagesSend_butABearerTokenDoesnt() throws Exception {
        Map<String, String> set = setCookies(signIn());
        String settings = "{\"securityEmails\":false}";

        http.perform(post("/api/v1/profile/settings").cookie(cookie(set, "sl_access"))
                .contentType(MediaType.APPLICATION_JSON).content(settings)).andExpect(status().isForbidden());
        http.perform(post("/api/v1/profile/settings").cookie(cookie(set, "sl_access")).header("X-Requested-By", "shunyalink")
                .contentType(MediaType.APPLICATION_JSON).content(settings)).andExpect(status().isOk());
        http.perform(post("/api/v1/profile/settings").header("Authorization", "Bearer " + jwt.generateToken(user, EMAIL))
                .contentType(MediaType.APPLICATION_JSON).content(settings)).andExpect(status().isOk());
        http.perform(post("/api/v1/auth/refresh").cookie(cookie(set, "sl_refresh"))).andExpect(status().isForbidden());
    }

    @Test
    void refreshing_replacesTheRefreshToken_andGivesANewAccessToken() throws Exception {
        Map<String, String> first = setCookies(signIn());

        MockHttpServletResponse renewed = refresh(value(first, "sl_refresh"));

        assertThat(renewed.getStatus()).isEqualTo(204);
        Map<String, String> second = setCookies(renewed);
        assertThat(value(second, "sl_refresh")).isNotEqualTo(value(first, "sl_refresh"));
        http.perform(get("/api/v1/profile/me").cookie(cookie(second, "sl_access"))).andExpect(status().isOk());
        assertThat(refresh(value(second, "sl_refresh")).getStatus()).as("the new one works in turn").isEqualTo(204);
    }

    @Test
    void twoTabsRefreshingAtOnce_isNotTheft_theSecondIsToldToTryAgain() throws Exception {
        String original = value(setCookies(signIn()), "sl_refresh");
        String replacement = value(setCookies(refresh(original)), "sl_refresh");

        MockHttpServletResponse late = refresh(original); // the other tab, a moment later, with the token it had

        assertThat(late.getStatus()).isEqualTo(409);
        assertThat(late.getHeaders("Set-Cookie")).as("it doesn't touch the cookies the first tab got").isEmpty();
        assertThat(refresh(replacement).getStatus()).as("the session goes on").isEqualTo(204);
    }

    @Test
    void aReplacedTokenUsedAgainLater_meansItWasCopied_andEndsTheWholeSession() throws Exception {
        String stolen = value(setCookies(signIn()), "sl_refresh");
        String owners = value(setCookies(refresh(stolen)), "sl_refresh");
        jdbc.update("UPDATE auth_refresh_token SET used_at = now() - interval '5 minutes' WHERE token_hash = ?", RefreshTokens.hash(stolen));

        MockHttpServletResponse thief = refresh(stolen);

        assertThat(thief.getStatus()).isEqualTo(401);
        assertThat(setCookies(thief).get("sl_signed_in")).as("cleared").contains("Max-Age=0");
        assertThat(refresh(owners).getStatus()).as("the owner signs in again; so must the thief, who can't").isEqualTo(401);
    }

    @Test
    void signingOut_endsTheAccessToken_andTheRefreshToken_andClearsTheCookies() throws Exception {
        Map<String, String> set = setCookies(signIn());

        MockHttpServletResponse out = http.perform(post("/api/v1/auth/logout").header("X-Requested-By", "shunyalink")
                .cookie(cookie(set, "sl_access"), cookie(set, "sl_refresh"))).andReturn().getResponse();

        assertThat(out.getStatus()).isEqualTo(200);
        assertThat(setCookies(out).values()).hasSize(3).allSatisfy(header -> assertThat(header).contains("Max-Age=0"));
        http.perform(get("/api/v1/profile/me").cookie(cookie(set, "sl_access"))).andExpect(status().isUnauthorized());
        assertThat(refresh(value(set, "sl_refresh")).getStatus()).isEqualTo(401);
    }

    @Test
    void revokingEverything_endsEverySession_ofThatUserOnly() throws Exception {
        String mine = value(setCookies(signIn()), "sl_refresh");
        String myOtherDevice = value(setCookies(signIn()), "sl_refresh");

        sessions.revokeAll(user); // a password reset, or an account taken back from whoever registered it

        assertThat(refresh(mine).getStatus()).isEqualTo(401);
        assertThat(refresh(myOtherDevice).getStatus()).isEqualTo(401);
    }

    /*
     * The access cookie lasts 15 minutes, then the browser stops sending it. Shortening is open to strangers, so
     * without this the home page would make a logged-in person's link anonymous, and it would never reach their
     * dashboard. The page reads the header (RFC 6750), renews the session and asks again.
     */
    @Test
    void aSignedInBrowserWhoseAccessRanOut_isToldToRenew_evenOnAnOpenEndpoint() throws Exception {
        Cookie signedIn = new Cookie("sl_signed_in", "1");
        Cookie expired = new Cookie("sl_access", jwt.generateToken(user, EMAIL, Duration.ofSeconds(-60)));

        MockHttpServletResponse shorten = http.perform(post("/api/v1/url/shorten").cookie(signedIn)
                .header("Origin", "http://localhost:3000").header("X-Requested-By", "shunyalink")
                .contentType(MediaType.APPLICATION_JSON).content("{\"longUrl\":\"https://example.com\"}")).andReturn().getResponse();
        assertThat(shorten.getStatus()).isEqualTo(401);
        assertThat(shorten.getHeader("WWW-Authenticate")).contains("error=\"invalid_token\"");
        assertThat(shorten.getHeader("Access-Control-Expose-Headers")).as("or the page can't read it").contains("WWW-Authenticate");
        http.perform(get("/api/v1/profile/nobody-here").cookie(signedIn, expired)).andExpect(status().isUnauthorized());

        http.perform(get("/api/v1/profile/nobody-here")).andExpect(status().isNotFound()); // a stranger is still a stranger
        assertThat(http.perform(get("/Zz9nope").cookie(signedIn)).andReturn().getResponse().getStatus())
                .as("a short link isn't the API").isNotEqualTo(401);
        http.perform(post("/api/v1/auth/login").cookie(signedIn).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(EMAIL, PASSWORD))).andExpect(status().isOk()); // logging in again
    }

    @Test
    void noOrUnknownRefreshToken_isA401_thatClearsTheCookies() throws Exception {
        MockHttpServletResponse none = http.perform(post("/api/v1/auth/refresh")).andReturn().getResponse();
        assertThat(none.getStatus()).isEqualTo(401);
        assertThat(refresh("made-up").getStatus()).isEqualTo(401);
    }

    private MockHttpServletResponse signIn() throws Exception {
        return http.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(EMAIL, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse();
    }

    private MockHttpServletResponse refresh(String token) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/v1/auth/refresh").header("X-Requested-By", "shunyalink");
        return http.perform(request.cookie(new Cookie("sl_refresh", token))).andReturn().getResponse();
    }

    /** Set-Cookie headers by cookie name. */
    private static Map<String, String> setCookies(MockHttpServletResponse response) {
        List<String> headers = response.getHeaders("Set-Cookie");
        return headers.stream().collect(Collectors.toMap(h -> h.substring(0, h.indexOf('=')), h -> h, (a, b) -> b));
    }

    private static String value(Map<String, String> set, String name) {
        String header = set.get(name);
        return header.substring(header.indexOf('=') + 1, header.indexOf(';'));
    }

    private static Cookie cookie(Map<String, String> set, String name) {
        return new Cookie(name, value(set, name));
    }
}
