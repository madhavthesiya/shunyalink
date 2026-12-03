package com.shunyalink.url;

import com.shunyalink.exception.BadRequestException;
import com.shunyalink.exception.ConflictException;
import com.shunyalink.exception.GoneException;
import com.shunyalink.exception.NotFoundException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.stereotype.Service;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.shunyalink.exception.UnauthorizedException;
import com.shunyalink.safety.VisitorGate;
import com.shunyalink.security.LinkPasswordCipher;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.shunyalink.util.UtcTimes;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import com.shunyalink.analytics.AnalyticsService;

@Service
public class DbUrlService implements UrlService {
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.shunyalink.analytics.DurableAnalyticsReader durableAnalyticsReader;

    private final UrlRepository urlRepository;
    private final IdEncoder idEncoder;
    private final RedisTemplate<String, String> redisTemplate;
    private static final Logger log = LoggerFactory.getLogger(DbUrlService.class);
    private static final Map<VisitorGate.Visit, String> STOPPED = Map.of(
            VisitorGate.Visit.BLOCKED, "This link was blocked: our safety checks flagged its destination as unsafe.",
            VisitorGate.Visit.CHECKING, "We're checking that this link's destination is safe. Try again in a few minutes.",
            VisitorGate.Visit.DELAYED, "We couldn't finish checking this link's destination. Try again later.");
    private final com.shunyalink.analytics.GlobalStatsRepository globalStatsRepository;
    private final MetadataService metadataService;
    private final com.shunyalink.util.EncryptionUtils encryptionUtils;
    private final AnalyticsService analyticsService;
    private final com.shunyalink.safety.LinkSafetyCheck linkSafetyCheck;
    private final PasswordEncoder passwordEncoder;
    private final LinkPasswordCipher linkPasswordCipher;
    private final TransactionOperations transactions;
    private final com.shunyalink.cache.RedirectCache redirectCache;
    private final com.shunyalink.safety.job.ScanJobRepository scanJobs;
    private final VisitorGate gate;
    private final org.springframework.beans.factory.ObjectProvider<com.shunyalink.safety.job.ScanWorker> scanWorker;

    public DbUrlService(UrlRepository urlRepository,
                        IdEncoder idEncoder,
                        RedisTemplate<String, String> redisTemplate,
                        com.shunyalink.analytics.GlobalStatsRepository globalStatsRepository,
                        MetadataService metadataService,
                        com.shunyalink.util.EncryptionUtils encryptionUtils,
                        AnalyticsService analyticsService,
                        com.shunyalink.safety.LinkSafetyCheck linkSafetyCheck,
                        PasswordEncoder passwordEncoder,
                        LinkPasswordCipher linkPasswordCipher,
                        TransactionOperations transactions,
                        com.shunyalink.cache.RedirectCache redirectCache,
                        com.shunyalink.safety.job.ScanJobRepository scanJobs, VisitorGate gate,
                        org.springframework.beans.factory.ObjectProvider<com.shunyalink.safety.job.ScanWorker> scanWorker) {
        this.scanJobs = scanJobs;
        this.gate = gate;
        this.scanWorker = scanWorker;
        this.transactions = transactions;
        this.redirectCache = redirectCache;
        this.urlRepository = urlRepository;
        this.idEncoder = idEncoder;
        this.redisTemplate = redisTemplate;
        this.globalStatsRepository = globalStatsRepository;
        this.metadataService = metadataService;
        this.encryptionUtils = encryptionUtils;
        this.analyticsService = analyticsService;
        this.linkSafetyCheck = linkSafetyCheck;
        this.passwordEncoder = passwordEncoder;
        this.linkPasswordCipher = linkPasswordCipher;
    }

    /**
     * Link passwords are shared access codes the owner may need to look up again, so they are
     * encrypted (AES-256-GCM, bound to this link) rather than hashed. See LinkPasswordCipher.
     */
    private String encryptLinkPassword(String rawPassword, String shortId) {
        if (rawPassword.length() < 4 || rawPassword.length() > 20) {
            throw new BadRequestException("Password must be 4-20 characters");
        }
        return linkPasswordCipher.encrypt(rawPassword, shortId);
    }

    /** Some of the oldest links were stored as BCrypt hashes: verifiable, never recoverable. */
    private static boolean isBcryptHash(String stored) {
        return stored.startsWith("$2a$") || stored.startsWith("$2b$") || stored.startsWith("$2y$");
    }

    private void validateAlias(String alias) {
        if (!alias.matches("^[a-z0-9]([a-z0-9-]{1,18}[a-z0-9])?$")) {
            throw new BadRequestException(
                    "Alias must be 3-20 characters, using letters, numbers, or hyphens. " +
                            "Cannot start or end with a hyphen.");
        }
    }

    /**
     * The synchronous checks run first, before the transaction (Safe Browsing and URL shape, policy v1, plan PR 5), so
     * a slow provider never holds one of the pool's two connections; only the database work below is transactional.
     * (An annotation could not express this: the check would sit inside the transaction.) A listed URL is refused; any
     * other link starts with policy v1's provisional verdict. The full scan, with the AI, is queued in the same
     * transaction as the link and runs on the scan queue's worker (plan PR 4).
     */
    @Override
    public UrlEntity shortenUrl(String longUrl, String customAlias, Integer expiryDays, Long userId, String title, String password, boolean useAutoTitle, java.util.Set<String> tags) {
        com.shunyalink.safety.LinkSafetyCheck.Assessment assessment = linkSafetyCheck.assess(longUrl);
        if (assessment.refused()) {
            throw new BadRequestException("Security Alert: This URL has been flagged as malicious or phishing.");
        }
        UrlEntity link;
        try {
            link = transactions.execute(status -> createLink(longUrl, customAlias, expiryDays, userId, title, password, useAutoTitle, tags, assessment));
        } catch (org.springframework.dao.DataIntegrityViolationException raced) {
            link = winnerOfARace(longUrl, customAlias, expiryDays, userId, password).orElseThrow(() -> raced);
        }
        // After the commit, so the link exists before a "missing" marker for its ID is cleared.
        redirectCache.forgetQuietly(link.getShortId());
        return link;
    }

    /**
     * Plain anonymous links are shared: one URL, one link, enforced by the unique index {@code idx_long_url_non_custom}.
     * Two identical requests at the same moment can both find no link and both insert; the index lets one commit.
     * The other request gets the link that won, exactly as if it had arrived a moment later, instead of a 409.
     * Any other conflict (an alias, a password or an expiry is never shared) is still reported.
     */
    private Optional<UrlEntity> winnerOfARace(String longUrl, String customAlias, Integer expiryDays, Long userId, String password) {
        boolean shared = userId == null && (customAlias == null || customAlias.isBlank())
                && expiryDays == null && (password == null || password.isBlank());
        return shared
                ? urlRepository.findFirstByLongUrlAndUserIdIsNullAndIsCustomFalseAndExpiryTimeIsNullAndPasswordIsNull(longUrl)
                : Optional.empty();
    }

    /**
     * Runs a task only once the link is committed. Queued inside the transaction, a rolled-back link still got a
     * preview (seen in production for a link that lost a race), and a task could start before its row was visible.
     * Without a transaction (unit tests) it runs at once.
     */
    private static void afterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /** A preview is optional, so a full queue never fails link creation. */
    private void previewAfterCommit(String shortId, String longUrl, boolean useAutoTitle) {
        afterCommit(() -> {
            try {
                metadataService.fetchAndProcessMetadataAsync(shortId, longUrl, useAutoTitle);
            } catch (RuntimeException rejected) {
                log.warn("Link preview not queued for shortId={}: {}", com.shunyalink.logging.LogSafe.value(shortId),
                        rejected.getClass().getSimpleName());
            }
        });
    }

    /**
     * New links only: an existing link returned for the same URL was checked when it was created.
     *
     * <p>The check is a row in the scan queue, inserted in this transaction (ADR 0031). The link and its check commit
     * together or not at all, and a restart can't lose the check (it used to be an in-memory task: threat T11). After
     * the commit, the local worker is nudged so the check starts within about a second instead of at the next poll.
     */
    private void queueFirstCheck(UrlEntity link) {
        scanJobs.enqueue(link.getId(), com.shunyalink.safety.job.ScanTrigger.CREATED);
        afterCommit(() -> scanWorker.ifAvailable(com.shunyalink.safety.job.ScanWorker::nudge));
    }

    private UrlEntity createLink(String longUrl, String customAlias, Integer expiryDays, Long userId, String title, String password, boolean useAutoTitle, java.util.Set<String> tags,
                                 com.shunyalink.safety.LinkSafetyCheck.Assessment assessment) {
        
        if (customAlias != null && !customAlias.isBlank()) {
            String normalized = customAlias.toLowerCase().trim();
            validateAlias(normalized);
            Optional<UrlEntity> existing = urlRepository.findByShortId(normalized);
            if (existing.isPresent()) {
                UrlEntity ext = existing.get();
                // An alias belongs to its creator. Any other caller gets the same answer whether or
                // not the URL matches, so the response never reveals someone else's link.
                if (!Objects.equals(ext.getUserId(), userId) || !ext.getLongUrl().equals(longUrl)) {
                    throw new ConflictException("Alias '" + normalized + "' is already in use");
                }
                // Idempotent only for plain links: silently returning the existing link would leave
                // the caller believing it is password-protected or expiring when it is not.
                boolean wantsPassword = password != null && !password.isBlank();
                if (wantsPassword || expiryDays != null || ext.getPassword() != null || ext.getExpiryTime() != null) {
                    throw new ConflictException("Alias '" + normalized
                            + "' already exists. Edit that link to change its password or expiry.");
                }
                if (ext.getCategory() == null || ext.getCategory().isBlank() || "GENERAL".equals(ext.getCategory())) {
                    previewAfterCommit(ext.getShortId(), longUrl, useAutoTitle);
                }
                return ext;
            }
            UrlEntity entity = new UrlEntity();
            entity.setLongUrl(longUrl);
            entity.setShortId(normalized);
            entity.setCustom(true);
            entity.setUserId(userId);
            entity.setTitle(title);
            if (tags != null && !tags.isEmpty()) {
                entity.setTags(tags);
            }
            if (expiryDays != null) {
                entity.setExpiryTime(Instant.now().plus(Duration.ofDays(expiryDays)));
            }
            if (password != null && !password.isBlank()) {
                entity.setPassword(encryptLinkPassword(password, normalized));
            }
            entity.assessAtCreation(assessment.initialState(), com.shunyalink.safety.scan.PolicyV1.ALLOWED_FOR);
            UrlEntity saved = urlRepository.saveAndFlush(entity); // flushed: the scan job below references the row
            queueFirstCheck(saved);

            // Trigger Unified Smart AI Fetching (Async) - Always for categorization
            previewAfterCommit(normalized, longUrl, useAutoTitle);
            return saved;
        }
        // Rule: Only reuse existing links if NO password and NO expiry is requested.
        // This ensures private/temporary links always get a unique ID.
        if (expiryDays == null && (password == null || password.isBlank())) {
            Optional<UrlEntity> existing = (userId != null)
                    ? urlRepository.findFirstByLongUrlAndUserIdAndIsCustomFalseAndExpiryTimeIsNullAndPasswordIsNull(longUrl, userId)
                    : urlRepository.findFirstByLongUrlAndUserIdIsNullAndIsCustomFalseAndExpiryTimeIsNullAndPasswordIsNull(longUrl);
            if (existing.isPresent()) {
                UrlEntity ext = existing.get();
                if (ext.getCategory() == null || ext.getCategory().isBlank() || "GENERAL".equals(ext.getCategory())) {
                    previewAfterCommit(ext.getShortId(), longUrl, useAutoTitle);
                }
                return ext;
            }
        }
        Long nextId = urlRepository.getNextId();
        String shortId = idEncoder.encode(nextId);
        UrlEntity entity = new UrlEntity();
        entity.setLongUrl(longUrl);
        entity.setShortId(shortId);
        entity.setCustom(false);
        entity.setUserId(userId);
        entity.setTitle(title);
        if (tags != null && !tags.isEmpty()) {
            entity.setTags(tags);
        }
        if (expiryDays != null) {
            entity.setExpiryTime(Instant.now().plus(Duration.ofDays(expiryDays)));
        }
        if (password != null && !password.isBlank()) {
            entity.setPassword(encryptLinkPassword(password, shortId));
        }
        entity.assessAtCreation(assessment.initialState(), com.shunyalink.safety.scan.PolicyV1.ALLOWED_FOR);
        UrlEntity saved = urlRepository.saveAndFlush(entity); // flushed: the scan job below references the row
        queueFirstCheck(saved);
        globalStatsRepository.incrementLinks();

        // Trigger Unified Smart AI Fetching (Async) - Always for categorization
        previewAfterCommit(shortId, longUrl, useAutoTitle);
        return saved;
    }

    @Override
    @Transactional
    public void updateUrlMetadata(String shortId, Long userId, String title, String password) {
        UrlEntity entity = urlRepository.findByShortIdAndUserId(shortId, userId)
                .orElseThrow(() -> new NotFoundException("URL not found or not owned by you"));
        
        if (title != null) {
            if (title.trim().length() > 100) {
                throw new BadRequestException("Title cannot exceed 100 characters");
            }
            entity.setTitle(title.trim().isEmpty() ? null : title.trim());
        }

        if (password != null) {
            if (password.trim().isEmpty()) {
                entity.setPassword(null);
            } else {
                entity.setPassword(encryptLinkPassword(password, shortId));
            }
        }

        urlRepository.save(entity);
        // Password or title may have changed
        redirectCache.forget(shortId);
    }

    @Override
    @Transactional
    public String resolveProtectedLink(String shortId, String rawPassword) {
        return resolveProtectedLinkWithIdentity(shortId, rawPassword).longUrl();
    }

    @Override
    @Transactional
    public ResolvedLink resolveProtectedLinkWithIdentity(String shortId, String rawPassword) {
        UrlEntity entity = urlRepository.findByShortId(shortId)
                .orElseThrow(() -> new NotFoundException("URL not found"));
        if (entity.getExpiryTime() != null && entity.getExpiryTime().isBefore(Instant.now())) {
            throw new GoneException("Short URL has expired");
        }
        // The right password must not lead past the safety decision either (3.4c, ADR 0038)
        String stopped = STOPPED.get(gate.visit(entity.getStatus(), entity.getSecurityState()));
        if (stopped != null) {
            throw new com.shunyalink.exception.ForbiddenException(stopped);
        }

        String stored = entity.getPassword();
        if (stored == null) {
            return new ResolvedLink(entity.getId(), entity.getLongUrl());
        }
        if (rawPassword == null || !matchesStoredPassword(entity, stored, rawPassword)) {
            throw new UnauthorizedException("Incorrect password");
        }
        return new ResolvedLink(entity.getId(), entity.getLongUrl());
    }

    @Override
    @Transactional
    public String revealLinkPassword(String shortId, Long userId) {
        UrlEntity entity = urlRepository.findByShortIdAndUserId(shortId, userId)
                .orElseThrow(() -> new NotFoundException("URL not found or not owned by you"));
        String stored = entity.getPassword();
        if (stored == null) {
            return "";
        }
        String plaintext = decryptLinkPassword(entity, stored);
        if (plaintext != null && !LinkPasswordCipher.isCurrentFormat(stored)) {
            upgradeLegacyPassword(entity, plaintext);
        }
        log.info("Link password revealed to owner: shortId={} userId={}", com.shunyalink.logging.LogSafe.value(shortId), userId);
        return plaintext; // null: stored as a one-way hash by an older version, so not recoverable
    }

    /**
     * Comparison is constant-time. A legacy value is upgraded to the current format only after a
     * correct password, so wrong guesses never cause writes.
     */
    private boolean matchesStoredPassword(UrlEntity entity, String stored, String rawPassword) {
        if (isBcryptHash(stored)) {
            return passwordEncoder.matches(rawPassword, stored);
        }
        String plaintext = decryptLinkPassword(entity, stored);
        boolean matches = plaintext != null && MessageDigest.isEqual(
                plaintext.getBytes(StandardCharsets.UTF_8), rawPassword.getBytes(StandardCharsets.UTF_8));
        if (matches && !LinkPasswordCipher.isCurrentFormat(stored)) {
            upgradeLegacyPassword(entity, plaintext);
        }
        return matches;
    }

    /**
     * Current values are decrypted with the link-bound GCM key; legacy AES/ECB values with the old
     * key. Null when the value can't be read: tampered, bound to another link, or a BCrypt hash.
     */
    private String decryptLinkPassword(UrlEntity entity, String stored) {
        if (LinkPasswordCipher.isCurrentFormat(stored)) {
            try {
                return linkPasswordCipher.decrypt(stored, entity.getShortId());
            } catch (IllegalStateException e) {
                log.error("Link password failed authentication for shortId={} (tampered or moved)", entity.getShortId());
                return null;
            }
        }
        return isBcryptHash(stored) ? null : encryptionUtils.decrypt(stored);
    }

    private void upgradeLegacyPassword(UrlEntity entity, String plaintext) {
        entity.setPassword(linkPasswordCipher.encrypt(plaintext, entity.getShortId()));
        urlRepository.save(entity);
        log.info("Upgraded legacy link password to AES-GCM for shortId={}", entity.getShortId());
    }

    @Override
    @Transactional
    public void updateTags(String shortId, Long userId, java.util.Set<String> tags) {
        UrlEntity entity = urlRepository.findByShortIdAndUserId(shortId, userId)
                .orElseThrow(() -> new NotFoundException("URL not found or not owned by you"));
        if (tags != null) {
            entity.setTags(tags);
        } else {
            entity.getTags().clear(); // To effectively remove all tags
        }
        urlRepository.save(entity);
    }

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public UrlStatsResponse getStats(String shortId, Long userId, long lookbackMs) {
        // Ownership is part of the lookup: other users' (and anonymous) links are
        // indistinguishable from links that don't exist.
        UrlEntity entity = urlRepository.findByShortIdAndUserId(shortId, userId)
                .orElseThrow(() -> new NotFoundException("Short URL not found"));
        if (durableAnalyticsReader != null) return withStatus(durableAnalyticsReader.read(entity, lookbackMs), entity);
        long dbClicks = entity.getClickCount();
        Object redisClicksObj = redisTemplate.opsForHash().get("analytics:click_counts", shortId);
        long redisClicks = 0;
        if (redisClicksObj != null) {
            redisClicks = Long.parseLong(redisClicksObj.toString());
        }
        long totalClicks = dbClicks + redisClicks;
        Instant lastAccessed = entity.getLastAccessedTime();
        String redisTimestamp = redisTemplate.opsForValue().get("last_access:" + shortId);
        if (redisTimestamp != null) {
            try {
                Instant redisTime = UtcTimes.parse(redisTimestamp); // written as UTC wall-clock text
                if (lastAccessed == null || redisTime.isAfter(lastAccessed)) {
                    lastAccessed = redisTime;
                }
            } catch (Exception e) {
                log.warn("Could not parse Redis timestamp for shortId={}", com.shunyalink.logging.LogSafe.value(shortId));
            }
        }

        // 2. Fetch Time-Series Click Data
        Map<String, Long> timeSeries = analyticsService.getClickStats(shortId, lookbackMs);
        
        // 3. Fetch Geo-Distribution Data (time-filtered)
        Map<String, Long> countries = analyticsService.getGeoDistribution(shortId, lookbackMs);

        // 4. Fetch Referrer & Device Distribution (time-filtered)
        Map<String, Long> referrers = analyticsService.getReferrerDistribution(shortId, lookbackMs);
        Map<String, Long> devices = analyticsService.getDeviceDistribution(shortId, lookbackMs);

        return withStatus(new UrlStatsResponse(
                entity.getShortId(),
                entity.getLongUrl(),
                totalClicks,
                lastAccessed,
                entity.getCreatedAt(),
                entity.isShowOnBio(),
                entity.getTitle(),
                entity.getPassword() != null,
                timeSeries,
                countries,
                referrers,
                devices,
                entity.getOrderIndex(),
                entity.getCategory(),
                entity.getTags()), entity);
    }

    /** The owner sees a blocked link, marked as such (3.4c). A missing summary stays missing, as before. */
    private static UrlStatsResponse withStatus(UrlStatsResponse response, UrlEntity entity) {
        if (response != null) {
            response.setStatus(entity.getStatus());
            response.setSecurityState(entity.getSecurityState());
        }
        return response;
    }

    @Override
    public Page<UrlStatsResponse> getMyLinks(Long userId, String search, boolean onlyBlocked, Pageable pageable) {
        List<LinkStatus> statuses = onlyBlocked ? List.of(LinkStatus.FLAGGED) : List.of(LinkStatus.values());
        Page<UrlEntity> entities;
        if (search != null && !search.trim().isEmpty()) {
            entities = urlRepository.searchByUserIdAndKeyword(userId, search.trim(), statuses, pageable);
        } else {
            entities = urlRepository.findByUserIdAndStatusIn(userId, statuses, pageable);
        }
        if (durableAnalyticsReader != null) {
            var summaries = durableAnalyticsReader.summaries(entities.getContent());
            return entities.map(entity -> withStatus(summaries.get(entity.getId()), entity));
        }
        return entities.map(entity -> {
            long dbClicks = entity.getClickCount();
            long redisClicks = 0;
            Object redisClicksObj = redisTemplate.opsForHash().get("analytics:click_counts", entity.getShortId());
            if (redisClicksObj != null) {
                redisClicks = Long.parseLong(redisClicksObj.toString());
            }
            long totalClicks = dbClicks + redisClicks;

            Instant lastAccessed = entity.getLastAccessedTime();
            String redisTimestamp = redisTemplate.opsForValue().get("last_access:" + entity.getShortId());
            if (redisTimestamp != null) {
                try {
                    Instant redisTime = UtcTimes.parse(redisTimestamp); // written as UTC wall-clock text
                    if (lastAccessed == null || redisTime.isAfter(lastAccessed)) {
                        lastAccessed = redisTime;
                    }
                } catch (Exception e) {}
            }

            return withStatus(new UrlStatsResponse(
                    entity.getShortId(),
                    entity.getLongUrl(),
                    totalClicks,
                    lastAccessed,
                    entity.getCreatedAt(),
                    entity.isShowOnBio(),
                    entity.getTitle(),
                    entity.getPassword() != null,
                    new HashMap<>(), // No time-series
                    new HashMap<>(), // No geo-distribution
                    new HashMap<>(), // No referrers
                    new HashMap<>(), // No devices
                    entity.getOrderIndex(),
                    entity.getCategory(),
                    entity.getTags()
            ), entity);
        });
    }


    @Override
    public List<UrlStatsResponse> getBioLinks(Long userId) {
        // A public page: a link visitors can't open is not listed (its owner still sees it, marked, in the dashboard)
        List<UrlEntity> entities = urlRepository.findByUserIdAndShowOnBioTrueOrderByOrderIndexAscCreatedAtDesc(userId)
                .stream()
                .filter(link -> gate.decide(link.getStatus(), link.getSecurityState()) == VisitorGate.Visit.OPEN).toList();
        if (durableAnalyticsReader != null) {
            return List.copyOf(durableAnalyticsReader.summaries(entities).values());
        }
        return entities.stream().map(entity -> {
            long dbClicks = entity.getClickCount();
            long redisClicks = 0;
            Object redisClicksObj = redisTemplate.opsForHash().get("analytics:click_counts", entity.getShortId());
            if (redisClicksObj != null) {
                redisClicks = Long.parseLong(redisClicksObj.toString());
            }
            long totalClicks = dbClicks + redisClicks;
            return new UrlStatsResponse(
                    entity.getShortId(),
                    entity.getLongUrl(),
                    totalClicks,
                    entity.getLastAccessedTime(),
                    entity.getCreatedAt(),
                    entity.isShowOnBio(),
                    entity.getTitle(),
                    entity.getPassword() != null,
                    new HashMap<>(),
                    new HashMap<>(),
                    new HashMap<>(),
                    new HashMap<>(),
                    entity.getOrderIndex(),
                    entity.getCategory(),
                    entity.getTags()
            );
        }).toList();
    }

    @Override
    @Transactional
    public void deleteUrl(String shortId, Long userId) {
        UrlEntity entity = urlRepository.findByShortIdAndUserId(shortId, userId)
                .orElseThrow(() -> new NotFoundException("URL not found or not owned by you"));
        redirectCache.forget(shortId);
        urlRepository.delete(entity);
    }

    /**
     * One query to find which of these links the user owns, one Redis command to drop their cache entries, one DELETE.
     * It used to be a lookup and a delete per link: 200 links meant 400 round trips to the database in Sydney.
     * As in {@link #deleteUrl}, the cache is cleared first and strictly: if Redis fails, nothing is deleted.
     */
    @Override
    @Transactional
    public void deleteUrls(List<String> shortIds, Long userId) {
        List<String> owned = urlRepository.findShortIdsOwnedBy(shortIds, userId);
        if (owned.isEmpty()) {
            return;
        }
        redirectCache.forgetAll(owned);
        urlRepository.deleteAllOwnedBy(owned, userId);
    }

    @Override
    @Transactional
    public void toggleShowOnBio(String shortId, Long userId, boolean showOnBio) {
        UrlEntity entity = urlRepository.findByShortIdAndUserId(shortId, userId)
                .orElseThrow(() -> new NotFoundException("URL not found or not owned by you"));
        entity.setShowOnBio(showOnBio);
        urlRepository.save(entity);
    }

    /** One UPDATE for the whole list (see {@link UrlRepositoryCustomImpl}), not one per link. */
    @Override
    public void reorderLinks(Long userId, List<String> shortIds) {
        urlRepository.reorder(userId, shortIds);
    }
}
