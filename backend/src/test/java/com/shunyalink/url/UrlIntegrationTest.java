package com.shunyalink.url;

import tools.jackson.databind.ObjectMapper;
import com.shunyalink.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The core product path (shorten, then redirect) against real PostgreSQL and Redis. */
@AutoConfigureMockMvc
class UrlIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UrlRepository urlRepository;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Autowired
    private UrlService urlService;

    @Autowired
    private StringRedisTemplate redis;

    @Test
    void shorten_persistsTheLinkToPostgres() throws Exception {
        shorten("https://shunyalink.me/test-integration", "it-persist", "Integration Test Title", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shortId").value("it-persist"));

        var entity = urlRepository.findByShortId("it-persist");
        assertThat(entity).isPresent();
        assertThat(entity.get().getLongUrl()).isEqualTo("https://shunyalink.me/test-integration");
        assertThat(entity.get().getTitle()).isEqualTo("Integration Test Title");
    }

    @Test
    void shortLink_redirectsFromDatabaseThenFromRedisCache() throws Exception {
        shorten("https://example.com/landing", "it-redirect", null, null).andExpect(status().isOk());

        // First hit: cache miss, read from PostgreSQL, then cached as a Redis hash
        mockMvc.perform(get("/it-redirect"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "https://example.com/landing"));
        assertThat(redis.<String, String>opsForHash().get("url:entity:it-redirect", "longUrl"))
                .isEqualTo("https://example.com/landing");

        // Second hit: served from the cache with the same result
        mockMvc.perform(get("/it-redirect"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "https://example.com/landing"));
    }

    @Test
    void protectedLink_neverRevealsItsDestination() throws Exception {
        shorten("https://example.com/secret", "it-locked", null, "open-sesame").andExpect(status().isOk());

        // Humans go to the password page, not the destination
        mockMvc.perform(get("/it-locked"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", org.hamcrest.Matchers.endsWith("/p/it-locked")));

        // A client claiming to be a link-preview bot gets a preview without the destination
        String preview = mockMvc.perform(get("/it-locked").header("User-Agent", "facebookexternalhit/1.1"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(preview).doesNotContain("example.com/secret");

        // The stored value is the AES-GCM envelope, never the plaintext
        assertThat(urlRepository.findByShortId("it-locked").orElseThrow().getPassword())
                .startsWith("v1:")
                .doesNotContain("open-sesame");
    }

    @Test
    void safetyChecks_neverRunInsideATransaction_orHoldAConnection() throws Exception {
        // The pool has 2 connections. A slow external call holding one would starve redirects that miss the cache.
        // Safe Browsing runs before the transaction; the AI check runs as a queued job, between the queue's claim and
        // publish transactions, never inside one (ADR 0031).
        var states = new java.util.concurrent.ConcurrentHashMap<String, String>();
        java.util.function.Function<String, Object> record = check -> {
            states.put(check, org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                    + " " + org.springframework.transaction.support.TransactionSynchronizationManager.getResourceMap());
            return null;
        };
        org.mockito.Mockito.when(safeBrowsing.check(org.mockito.ArgumentMatchers.anyString())).thenAnswer(call -> {
            record.apply("safe browsing");
            return com.shunyalink.safety.SafeBrowsingClient.Verdict.CLEAR;
        });
        org.mockito.Mockito.when(llmIntegrationService.phishingVerdict(org.mockito.ArgumentMatchers.anyString())).thenAnswer(call -> {
            record.apply("ai");
            return java.util.Optional.of(false);
        });

        // "login" under a real domain ending is a URL-shape signal: the AI is asked only about links with one (ADR 0060)
        shorten("https://example.com/login/checked-first", "it-checked", null, null).andExpect(status().isOk());
        runScanJobs();

        assertThat(states).as("transaction active, and resources bound, during each check")
                .containsEntry("safe browsing", "false {}")
                .containsEntry("ai", "false {}");
        assertThat(urlRepository.findByShortId("it-checked")).isPresent();
    }

    @Test
    void errorResponses_carryTheSameRequestIdAsTheHeader_soAUserReportCanBeFoundInTheLogs() throws Exception {
        var response = mockMvc.perform(post("/api/v1/url/shorten")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse();

        String id = response.getHeader("X-Request-Id");
        assertThat(id).isNotBlank();
        assertThat(objectMapper.readTree(response.getContentAsString()).path("requestId").asString()).isEqualTo(id);
    }

    @Test
    void unknownShortLink_returns404() throws Exception {
        mockMvc.perform(get("/it-missing")).andExpect(status().isNotFound());
    }

    @Test
    void anonymousShorten_isRateLimitedPerClient() throws Exception {
        // The limit is 10 per minute per client IP, enforced by the Lua script in real Redis
        for (int i = 0; i < 10; i++) {
            shorten("https://example.com", null, null, null).andExpect(status().isOk());
        }
        shorten("https://example.com", null, null, null).andExpect(status().isTooManyRequests());
    }

    @Test
    void anonymousShorten_rotatingIpv6AddressesInOneSlash64_isStillOneClient() throws Exception {
        // One IPv6 subscriber typically gets a whole /64 (2^64 addresses), so a per-address key is no limit
        // at all: every request can come from a new address. The /64 is the client, as one IPv4 address is.
        for (int i = 1; i <= 10; i++) {
            shortenFrom("2001:db8:1:2::" + Integer.toHexString(i)).andExpect(status().isOk());
        }
        shortenFrom("2001:db8:1:2:ffff:ffff:ffff:ff").andExpect(status().isTooManyRequests());
        // The neighbouring /64 is a different subscriber and keeps its own budget
        shortenFrom("2001:db8:1:3::1").andExpect(status().isOk());
    }

    @Test
    void linksCreatedInARow_getCodesThatRevealNeitherOrderNorCount() throws Exception {
        // Sequential codes (b, c, d, ...) let anyone walk every link and read its destination (threat T13)
        java.util.List<String> codes = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) {
            ShortenRequest request = new ShortenRequest();
            request.setLongUrl("https://example.com/in-a-row/" + i + "/" + System.nanoTime()); // distinct: no reuse
            String body = mockMvc.perform(post("/api/v1/url/shorten")
                            .header("X-Forwarded-For", "198.51.100." + (20 + i)) // a fresh client, clear of the limit
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            codes.add(objectMapper.readTree(body).path("shortId").asString());
        }

        assertThat(codes).doesNotHaveDuplicates().allSatisfy(code -> assertThat(code)
                .as("7 characters, starting with an uppercase letter, so it can never equal a lowercase custom alias")
                .matches("[A-Z][A-Za-z0-9]{6}"));
        // Consecutive links share no common prefix beyond chance: their codes look unrelated
        assertThat(codes.get(0).substring(0, 3)).isNotEqualTo(codes.get(1).substring(0, 3));
        assertThat(codes.get(1).substring(0, 3)).isNotEqualTo(codes.get(2).substring(0, 3));
    }

    private ResultActions shortenFrom(String clientIp) throws Exception {
        ShortenRequest request = new ShortenRequest();
        request.setLongUrl("https://example.com/v6");
        return mockMvc.perform(post("/api/v1/url/shorten")
                .header("X-Forwarded-For", clientIp)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));
    }

    @Test
    void twoIdenticalAnonymousShortensAtOnce_bothGetTheSameLink_andNoPreviewIsQueuedForALinkThatWasRolledBack()
            throws Exception {
        // Production, Nov 20: two requests for the same URL both saw "no link yet". The unique index rejected the
        // second insert (409), and that request had already queued a link preview for a short ID that never existed.
        // The pool has 2 connections, like production, so exactly two requests race here; a few rounds make the
        // collision near-certain on the old code.
        String prefix = "https://race.example/" + java.util.UUID.randomUUID() + "/page-";
        try {
            for (int round = 0; round < 5; round++) {
                String url = prefix + round;
                var together = new java.util.concurrent.CyclicBarrier(2);
                // Safe Browsing is the check that runs before the insert (the AI check now runs after the commit)
                org.mockito.Mockito.when(safeBrowsing.check(url)).thenAnswer(call -> {
                    together.await(10, java.util.concurrent.TimeUnit.SECONDS); // both pass the check at the same moment
                    return com.shunyalink.safety.SafeBrowsingClient.Verdict.CLEAR;
                });
                var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
                try {
                    var first = pool.submit(() -> shorten(url, null, null, null).andReturn().getResponse());
                    var second = pool.submit(() -> shorten(url, null, null, null).andReturn().getResponse());
                    var a = first.get(30, java.util.concurrent.TimeUnit.SECONDS);
                    var b = second.get(30, java.util.concurrent.TimeUnit.SECONDS);

                    assertThat(a.getStatus()).as("round %d, first", round).isEqualTo(200);
                    assertThat(b.getStatus()).as("round %d, second", round).isEqualTo(200);
                    assertThat(objectMapper.readTree(a.getContentAsString()).path("shortId").asString())
                            .isEqualTo(objectMapper.readTree(b.getContentAsString()).path("shortId").asString());
                } finally {
                    pool.shutdownNow();
                }
            }

            var previewed = org.mockito.ArgumentCaptor.forClass(String.class);
            org.mockito.Mockito.verify(metadataService, org.mockito.Mockito.atLeastOnce()).fetchAndProcessMetadataAsync(
                    previewed.capture(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyBoolean());
            assertThat(previewed.getAllValues()).as("previews queued for links that exist")
                    .allSatisfy(id -> assertThat(urlRepository.findByShortId(id)).isPresent());
        } finally {
            jdbc.update("DELETE FROM urls WHERE long_url LIKE ?", prefix + "%");
        }
    }

    @Test
    void timestamps_areUtcInstants_inTheApiAndInTheDatabase_whateverTheServersTimeZone() throws Exception {
        // The API sent createdAt without a zone ("2026-11-20T14:38:32.64"); browsers read that as local time, so in
        // India every time was 5½ hours off. And LocalDateTime.now() wrote the JVM's local time: UTC in production,
        // IST on a developer's machine.
        String alias = "it-utc-" + java.util.UUID.randomUUID().toString().substring(0, 6);
        try {
            String body = shorten("https://utc.example/" + alias, alias, null, null)
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            String createdAt = objectMapper.readTree(body).path("createdAt").asString();

            assertThat(createdAt).as("createdAt carries its zone").endsWith("Z");
            assertThat(java.time.Duration.between(java.time.Instant.parse(createdAt), java.time.Instant.now()).abs())
                    .isLessThan(java.time.Duration.ofMinutes(1));
            Double secondsFromUtcNow = jdbc.queryForObject("SELECT abs(extract(epoch FROM (created_at - "
                    + "(now() AT TIME ZONE 'UTC')))) FROM urls WHERE short_id = ?", Double.class, alias);
            assertThat(secondsFromUtcNow).as("stored as UTC wall-clock time, as production always has").isLessThan(60);
        } finally {
            jdbc.update("DELETE FROM urls WHERE short_id = ?", alias);
        }
    }

    @Test
    void bulkDeleteAndReorder_onRealPostgres_touchOnlyTheOwnersLinks() {
        // The batch SQL (one DELETE with IN, one UPDATE over unnest) runs here against real PostgreSQL.
        String run = java.util.UUID.randomUUID().toString().substring(0, 6);
        long owner = jdbc.queryForObject("INSERT INTO users (email, name) VALUES (?, 'Bulk test') RETURNING id",
                Long.class, "bulk-owner-" + run + "@example.com");
        long someoneElse = jdbc.queryForObject("INSERT INTO users (email, name) VALUES (?, 'Other') RETURNING id",
                Long.class, "bulk-other-" + run + "@example.com");
        java.util.function.BiConsumer<String, Long> link = (id, user) -> jdbc.update(
                "INSERT INTO urls (short_id, long_url, is_custom, click_count, created_at, user_id) "
                        + "VALUES (?, ?, true, 0, CURRENT_TIMESTAMP, ?)", id, "https://bulk.example/" + id, user);
        String a = "b" + run + "a", b = "b" + run + "b", c = "b" + run + "c", e = "b" + run + "e", f = "b" + run + "f";
        String theirs = "b" + run + "d";
        for (String id : List.of(a, b, c, e, f)) link.accept(id, owner);
        link.accept(theirs, someoneElse);
        jdbc.update("INSERT INTO url_tags (url_id, tag) SELECT id, 'work' FROM urls WHERE short_id = ?", a);
        try {
            urlService.deleteUrls(List.of(a, b, theirs), owner);

            assertThat(urlRepository.findByShortId(a)).isEmpty();
            assertThat(urlRepository.findByShortId(b)).isEmpty();
            assertThat(urlRepository.findByShortId(theirs)).as("someone else's link").isPresent();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM url_tags t LEFT JOIN urls u ON u.id = t.url_id "
                    + "WHERE u.id IS NULL", Integer.class)).as("orphaned tags").isZero();

            urlService.reorderLinks(owner, List.of(f, c, e, theirs, c)); // c listed twice: its last position wins

            assertThat(urlRepository.findByShortId(f).orElseThrow().getOrderIndex()).isEqualTo(0);
            assertThat(urlRepository.findByShortId(e).orElseThrow().getOrderIndex()).isEqualTo(2);
            assertThat(urlRepository.findByShortId(c).orElseThrow().getOrderIndex()).isEqualTo(4);
            assertThat(urlRepository.findByShortId(theirs).orElseThrow().getOrderIndex()).as("not the owner's").isZero();
        } finally {
            jdbc.update("DELETE FROM urls WHERE user_id IN (?, ?)", owner, someoneElse);
            jdbc.update("DELETE FROM users WHERE id IN (?, ?)", owner, someoneElse);
        }
    }

    private ResultActions shorten(String longUrl, String alias, String title, String password) throws Exception {
        ShortenRequest request = new ShortenRequest();
        request.setLongUrl(longUrl);
        request.setCustomAlias(alias);
        request.setTitle(title);
        request.setPassword(password);
        return mockMvc.perform(post("/api/v1/url/shorten")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));
    }
}
