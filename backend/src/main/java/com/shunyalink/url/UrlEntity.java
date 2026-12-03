package com.shunyalink.url;

import com.shunyalink.safety.SecurityState;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Set;
import java.util.HashSet;

@Entity
@Table(name = "urls")
public class UrlEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "url_seq")
    @SequenceGenerator(name = "url_seq", sequenceName = "url_id_seq", allocationSize = 1)
    private Long id;

    @Column(unique = true)
    private String shortId;

    @Column(nullable = false, length = 2048)
    private String longUrl;

    @Column(nullable = false)
    private boolean isCustom;

    @Column(nullable = false)
    private long clickCount = 0;

    private Instant lastAccessedTime;

    @Column
    private Instant expiryTime;

    @Column(nullable = true, length = 100)
    private String title;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = true)
    private String password;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "show_on_bio", nullable = false)
    private boolean showOnBio = false;

    @Column(name = "order_index", nullable = false)
    private int orderIndex = 0;

    @Column(length = 20)
    private String category = "GENERAL";

    /** ACTIVE redirects; FLAGGED shows a warning page (roadmap 3.4c). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16, updatable = false)
    private LinkStatus status = LinkStatus.ACTIVE;

    // ─── LinkGuard (V20, ADR 0033): security state, separate from lifecycle status ───
    // Not updatable, like status above: only LinkGuard's own SQL changes these. Saving an entity writes every column, so an owner's
    // edit that loaded the link just before a block would otherwise put the old state back.

    @Enumerated(EnumType.STRING)
    @Column(name = "security_state", nullable = false, length = 16, updatable = false)
    private SecurityState securityState = SecurityState.LEGACY;

    /** +1 on every change that matters for enforcement; cache writes are fenced by it (plan PR 6). */
    @Column(name = "security_version", nullable = false, updatable = false)
    private long securityVersion = 0;

    /** +1 when the destination changes; a scan of an older destination is never published (plan PR 3). */
    @Column(name = "destination_version", nullable = false, updatable = false)
    private int destinationVersion = 1;

    // timestamptz columns: mapped explicitly, because Instants default to plain timestamp here (ADR 0027)
    @JdbcTypeCode(SqlTypes.TIMESTAMP_UTC)
    @Column(name = "last_assessed_at", updatable = false)
    private Instant lastAssessedAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP_UTC)
    @Column(name = "verdict_valid_until", updatable = false)
    private Instant verdictValidUntil;

    @JdbcTypeCode(SqlTypes.TIMESTAMP_UTC)
    @Column(name = "next_scan_at", insertable = false, updatable = false) // V22 gives a new link its first time
    private Instant nextScanAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "url_tags", joinColumns = @JoinColumn(name = "url_id"))
    @Column(name = "tag")
    private Set<String> tags = new HashSet<>();

    @PrePersist
    protected void onCreate() {
        this.createdAt = Instant.now();
    }

    public UrlEntity() {
    }

    public UrlEntity(String shortId, String longUrl, boolean isCustom) {
        this.shortId = shortId;
        this.longUrl = longUrl;
        this.isCustom = isCustom;
    }

    public Long getId() {
        return id;
    }

    public String getShortId() {
        return shortId;
    }

    public void setShortId(String shortId) {
        this.shortId = shortId;
    }

    public String getLongUrl() {
        return longUrl;
    }

    public void setLongUrl(String longUrl) {
        this.longUrl = longUrl;
    }

    public boolean isCustom() {
        return isCustom;
    }

    public void setCustom(boolean Custom) {
        this.isCustom = Custom;
    }

    public long getClickCount() {
        return clickCount;
    }

    public void setClickCount(long clickCount) {
        this.clickCount = clickCount;
    }

    public Instant getLastAccessedTime() {
        return lastAccessedTime;
    }

    public void setLastAccessedTime(Instant lastAccessedTime) {
        this.lastAccessedTime = lastAccessedTime;
    }

    public Instant getExpiryTime() {
        return expiryTime;
    }

    public void setExpiryTime(Instant expiryTime) {
        this.expiryTime = expiryTime;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public boolean isShowOnBio() {
        return showOnBio;
    }

    public void setShowOnBio(boolean showOnBio) {
        this.showOnBio = showOnBio;
    }

    public String getPassword() { return password; }

    public void setPassword(String password) { this.password = password; }

    public int getOrderIndex() { return orderIndex; }

    public void setOrderIndex(int orderIndex) { this.orderIndex = orderIndex; }

    public String getCategory() { return category; }

    public void setCategory(String category) { this.category = category; }

    public LinkStatus getStatus() { return status; }

    public void setStatus(LinkStatus status) { this.status = status; }

    public SecurityState getSecurityState() { return securityState; }

    /**
     * A new link's provisional verdict, from the checks that run before creation (policy v1 on Safe Browsing and URL
     * shape, plan PR 5). Only for a link being created: afterwards the security state changes only through the scan
     * queue's fenced publication or {@link UrlRepository#block}. Never BLOCKED: a link that would be is not created.
     */
    public void assessAtCreation(SecurityState initial, java.time.Duration allowedFor) {
        if (id != null) {
            throw new IllegalStateException("Only a new link is assessed at creation");
        }
        if (initial == SecurityState.BLOCKED || initial == SecurityState.LEGACY) {
            throw new IllegalArgumentException("A new link can't start " + initial);
        }
        Instant now = Instant.now();
        this.securityState = initial;
        this.lastAssessedAt = now;
        this.verdictValidUntil = initial == SecurityState.ALLOWED ? now.plus(allowedFor) : null;
    }

    public long getSecurityVersion() { return securityVersion; }

    public int getDestinationVersion() { return destinationVersion; }

    public Instant getLastAssessedAt() { return lastAssessedAt; }

    public Instant getVerdictValidUntil() { return verdictValidUntil; }

    public Instant getNextScanAt() { return nextScanAt; }

    public Set<String> getTags() { return tags; }

    public void setTags(Set<String> tags) { this.tags = tags; }

}