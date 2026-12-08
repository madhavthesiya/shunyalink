package com.shunyalink.cp;

import com.shunyalink.upstream.Upstream;
import com.shunyalink.upstream.Upstreams;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import java.util.Map;
import java.util.HashMap;

@Service
public class GithubService {

    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT = new ParameterizedTypeReference<>() {};

    private final Upstream github;
    private final String token;

    /**
     * @param token optional. Without one, GitHub allows 60 requests an hour per IP address, and a cloud host shares its
     *              address with other tenants, who can use all 60 before we ask (Dec 8: production's GitHub calls were
     *              failing while every other platform answered). A token raises that to 5,000 an hour for us alone. It
     *              needs no scopes: a fine-grained token with "public repositories, read-only" is enough.
     */
    @Autowired
    public GithubService(Upstreams upstreams, @Value("${GITHUB_TOKEN:}") String token) {
        this.github = upstreams.github();
        this.token = token == null ? "" : token.strip();
    }

    GithubService(Upstreams upstreams) {
        this(upstreams, "");
    }

    /**
     * Cached for an hour, including "no such user": an unknown user must not cost a request per view. Any other
     * failure, a rate limit included, is thrown, so it is never cached and the next view asks again.
     */
    @Cacheable(value = "github-stats", key = "#username")
    public Map<String, Object> getStats(String username) {
        try {
            Map<String, Object> response = github.call(client -> client.get()
                    .uri("/users/{username}", username)
                    .headers(headers -> {
                        headers.set(HttpHeaders.ACCEPT, "application/vnd.github+json");
                        headers.set("X-GitHub-Api-Version", "2022-11-28");
                        if (!token.isEmpty()) {
                            headers.setBearerAuth(token);
                        }
                    })
                    .retrieve().body(JSON_OBJECT));
            if (response == null) {
                throw new IllegalStateException("empty reply");
            }
            return parseResponse(response);
        } catch (HttpClientErrorException.NotFound noSuchUser) {
            return Map.of("error", "GitHub user not found");
        } catch (RuntimeException e) {
            throw new PlatformUnavailableException("GitHub", e);
        }
    }

    private Map<String, Object> parseResponse(Map<String, Object> response) {
        Map<String, Object> result = new HashMap<>();
        result.put("publicRepos", response.get("public_repos"));
        result.put("followers", response.get("followers"));
        result.put("following", response.get("following"));
        result.put("avatarUrl", response.get("avatar_url"));
        return result;
    }
}
