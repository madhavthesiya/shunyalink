package com.shunyalink.url;

import java.time.Instant;
import java.util.Set;

public class ShortenResponse {

    private String shortId;
    private String shortUrl;
    private String longUrl;
    private Instant createdAt;
    private String title;
    private boolean passwordProtected;
    // Deliberately no password field: link passwords are never sent back to clients.
    private String category;
    private Set<String> tags;
    /** How the checks before creation came out: ALLOWED, PENDING, REVIEW or UNKNOWN (a link that would be BLOCKED isn't made). */
    private com.shunyalink.safety.SecurityState securityState;

    public ShortenResponse(String shortId, String shortUrl, String longUrl, Instant createdAt, String title, boolean passwordProtected, String category, Set<String> tags, com.shunyalink.safety.SecurityState securityState) {
        this.shortId = shortId;
        this.shortUrl = shortUrl;
        this.longUrl = longUrl;
        this.createdAt = createdAt;
        this.title = title;
        this.passwordProtected = passwordProtected;
        this.category = category;
        this.tags = tags;
        this.securityState = securityState;
    }

    public String getTitle() {
        return title;
    }

    public String getShortId() {
        return shortId;
    }

    public String getShortUrl() {return shortUrl;}

    public String getLongUrl()        { return longUrl; }

    public Instant getCreatedAt() { return createdAt; }

    public boolean isPasswordProtected() { return passwordProtected; }

    public String getCategory() { return category; }
    
    public Set<String> getTags() { return tags; }

    public com.shunyalink.safety.SecurityState getSecurityState() { return securityState; }

}
