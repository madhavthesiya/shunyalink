package com.shunyalink.cp;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.client.MockRestServiceServer;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** What the coding profile's LeetCode parts are made from, read from one reply shaped like LeetCode's. */
@SpringJUnitConfig(PlatformFailuresAreNotCachedTest.Platforms.class)
class LeetCodeServiceTest {

    @Autowired private CacheManager caches;
    @Autowired private MockRestServiceServer upstream;
    @Autowired private LeetCodeService leetCode;

    @BeforeEach
    void freshCachesAndUpstream() {
        caches.getCacheNames().forEach(name -> caches.getCache(name).clear());
        upstream.reset();
    }

    @Test
    void theRatingChart_getsOnlyTheContestsAttended_withTheirNamesAndDates() {
        upstream.expect(requestTo("https://leetcode.com/graphql")).andRespond(withSuccess("""
                {"data":{
                  "matchedUser":{"submitStats":{"acSubmissionNum":[{"difficulty":"All","count":3},{"difficulty":"Easy","count":3}]},
                                 "submissionCalendar":"{}",
                                 "tagProblemCounts":{"fundamental":[{"tagName":"Array","problemsSolved":3}],"intermediate":[],"advanced":[]}},
                  "userContestRanking":{"rating":1612.7,"globalRanking":90000,"attendedContestsCount":2,"topPercentage":21.5,"badge":null},
                  "userContestRankingHistory":[
                    {"attended":false,"rating":1500,"contest":{"title":"Weekly Contest 399","startTime":1717300000}},
                    {"attended":true,"rating":1548.6,"contest":{"title":"Weekly Contest 400","startTime":1717900000}},
                    {"attended":true,"rating":1612.7,"contest":{"title":"Biweekly Contest 133","startTime":1718500000}}]}}""",
                APPLICATION_JSON));

        Map<String, Object> stats = leetCode.getStats("lc");

        assertThat(stats.get("ratingHistory")).isEqualTo(List.of(
                Map.of("contestName", "Weekly Contest 400", "time", 1717900000, "rating", 1549L),
                Map.of("contestName", "Biweekly Contest 133", "time", 1718500000, "rating", 1613L)));
        assertThat(stats).containsEntry("contests", 2).containsEntry("topPercentage", 21.5).containsEntry("maxRating", 1613L);
        assertThat(stats.get("topics")).isEqualTo(Map.of("Array", 3));
        upstream.verify();
    }
}
