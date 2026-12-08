package com.shunyalink.security;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/** The cookie domain the site and the API share (ADR 0054), worked out from their two addresses. */
class SessionCookiesTest {

    @Test
    void theSiteAndTheApi_shareTheirParentDomain() {
        assertThat(new SessionCookies("", "https://shunyalink.madhavv.me", "https://sl.madhavv.me").domain()).isEqualTo("madhavv.me");
    }

    @Test
    void addressesWithNothingInCommon_getHostOnlyCookies() {
        assertThat(SessionCookies.sharedDomain("shunyalink.vercel.app", "shunyalink.onrender.com")).isNull();
        assertThat(SessionCookies.sharedDomain("localhost", "localhost")).as("one label is no domain").isNull();
        assertThat(SessionCookies.sharedDomain("10.0.0.1", "10.0.0.2")).isNull();
        assertThat(new SessionCookies("", "http://localhost:3000", "http://localhost:8080").domain()).isNull();
    }

    @Test
    void aConfiguredDomain_wins() {
        assertThat(new SessionCookies("example.org", "https://a.madhavv.me", "https://b.madhavv.me").domain()).isEqualTo("example.org");
    }

    @Test
    void aHostOnlyCookie_namesNoDomain() {
        SessionCookies local = new SessionCookies("", "http://localhost:3000", "http://localhost:8080");
        assertThat(local.header("sl_access", "t", "/api", Duration.ofMinutes(15), true))
                .doesNotContain("Domain=").contains("HttpOnly").contains("Secure").contains("SameSite=Lax");
        assertThat(new SessionCookies("", "https://shunyalink.madhavv.me", "https://sl.madhavv.me")
                .header("sl_signed_in", "1", "/", Duration.ofDays(30), false)).contains("Domain=madhavv.me").doesNotContain("HttpOnly");
    }
}
