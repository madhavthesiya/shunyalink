package com.shunyalink.url;

import com.shunyalink.BaseIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The dashboard's two orders against real PostgreSQL. The search query is SELECT DISTINCT over a join with the tags,
 * and PostgreSQL refuses an ORDER BY that DISTINCT can't see; a mocked repository would never show that.
 */
class MyLinksOrderIntegrationTest extends BaseIntegrationTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private DbUrlService urlService;

    private long userId;

    @BeforeEach
    void links() {
        userId = jdbc.queryForObject("INSERT INTO users (email, password, name) VALUES ('order@example.com', 'x', 'Order') RETURNING id", Long.class);
        link("ord-old", 50, "2026-11-01T00:00:00Z", "campaign", "camp-2");
        link("ord-mid", 900, "2026-11-15T00:00:00Z", "campaign");
        link("ord-new", 50, "2026-12-01T00:00:00Z");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM urls WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
    }

    private void link(String shortId, long clicks, String createdAt, String... tags) {
        long id = jdbc.queryForObject("INSERT INTO urls (short_id, long_url, is_custom, click_count, created_at, user_id) "
                + "VALUES (?, 'https://example.com/' || ?, false, ?, ?::timestamptz, ?) RETURNING id",
                Long.class, shortId, shortId, clicks, createdAt, userId);
        for (String tag : tags) jdbc.update("INSERT INTO url_tags (url_id, tag) VALUES (?, ?)", id, tag);
    }

    private java.util.List<String> order(String search, String order) {
        return urlService.getMyLinks(userId, search, false, PageRequest.of(0, 10, UrlController.linkOrder(order)))
                .map(UrlStatsResponse::getShortId).getContent();
    }

    @Test
    void newestFirst_withAndWithoutASearch() {
        assertThat(order(null, "newest")).containsExactly("ord-new", "ord-mid", "ord-old");
        assertThat(order("ord", "newest")).containsExactly("ord-new", "ord-mid", "ord-old");
    }

    @Test
    void mostClickedFirst_aTieGoesToTheNewer_andTwoMatchingTagsDontRepeatALink() {
        assertThat(order(null, "clicks")).containsExactly("ord-mid", "ord-new", "ord-old");
        assertThat(order("camp", "clicks")).containsExactly("ord-mid", "ord-old");
    }
}
