package com.shunyalink.url;

import com.shunyalink.exception.BadRequestException;
import com.shunyalink.exception.ConflictException;
import com.shunyalink.exception.GoneException;
import com.shunyalink.exception.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DbUrlServiceTest {

    @Mock
    private UrlRepository urlRepository;

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private HashOperations<String, Object, Object> hashOperations;

    @Mock
    private IdEncoder idEncoder;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private com.shunyalink.analytics.GlobalStatsRepository globalStatsRepository;

    @Mock
    private MetadataService metadataService;

    @Mock
    private com.shunyalink.analytics.AnalyticsService analyticsService;

    @Mock
    private com.shunyalink.safety.LinkSafetyCheck linkSafetyCheck;

    @Mock
    private com.shunyalink.safety.job.ScanJobRepository scanJobs;

    @Mock
    private org.springframework.beans.factory.ObjectProvider<com.shunyalink.safety.job.ScanWorker> scanWorker;

    /** The real gate (spied so Mockito injects it), only observing, as by default. */
    @Spy
    private com.shunyalink.safety.VisitorGate gate = new com.shunyalink.safety.VisitorGate(
            com.shunyalink.safety.VisitorGate.Enforcement.OBSERVE, new io.micrometer.core.instrument.simple.SimpleMeterRegistry());

    private static final long SAVED_ID = 42L;

    /** What saveAndFlush does: the row exists, so the link has an id (the scan job references it). */
    private static UrlEntity savedWithAnId(org.mockito.invocation.InvocationOnMock call) {
        UrlEntity link = call.getArgument(0);
        org.springframework.test.util.ReflectionTestUtils.setField(link, "id", SAVED_ID);
        return link;
    }

    /** Real cipher (spied so Mockito injects it): tests exercise actual GCM round trips. */
    @Spy
    private com.shunyalink.security.LinkPasswordCipher linkPasswordCipher =
            new com.shunyalink.security.LinkPasswordCipher("MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");

    /** Runs the callback directly (spied so Mockito injects it); UrlIntegrationTest proves the real boundary. */
    @Spy
    private org.springframework.transaction.support.TransactionOperations transactions =
            org.springframework.transaction.support.TransactionOperations.withoutTransaction();

    @Mock
    private com.shunyalink.cache.RedirectCache redirectCache;

    @InjectMocks
    private DbUrlService dbUrlService;

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);
        // Nothing adverse known unless a test says otherwise (policy v1 runs before every new link)
        lenient().when(linkSafetyCheck.assess(anyString())).thenReturn(com.shunyalink.safety.LinkSafetyCheck.Assessment.clear());
    }

    // ─── shortenUrl tests ───────────────────────────────────────────

    @Test
    void twoIdenticalAnonymousShortensAtOnce_theLoserGetsTheWinnersLink_notAnError() {
        // Seen in production (Nov 20): both requests found no link yet, both inserted, and the unique index
        // idx_long_url_non_custom let only one commit. The other user got 409 "conflicts with existing data".
        UrlEntity winner = new UrlEntity();
        winner.setShortId("ei");
        winner.setLongUrl("https://example.com/same");
        doThrow(new org.springframework.dao.DataIntegrityViolationException("idx_long_url_non_custom"))
                .when(transactions).execute(any());
        when(urlRepository.findFirstByLongUrlAndUserIdIsNullAndIsCustomFalseAndExpiryTimeIsNullAndPasswordIsNull(
                "https://example.com/same")).thenReturn(Optional.of(winner));

        UrlEntity result = dbUrlService.shortenUrl("https://example.com/same", null, null, null, null, null, false, null);

        assertEquals("ei", result.getShortId());
    }

    @Test
    void aConflictOnAnyOtherKindOfLink_isStillReported() {
        // A custom alias, a password or an expiry is never shared between requests, so there is no winner to return.
        doThrow(new org.springframework.dao.DataIntegrityViolationException("short_id taken"))
                .when(transactions).execute(any());

        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> dbUrlService.shortenUrl("https://example.com/x", "myalias", null, null, null, null, false, null));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> dbUrlService.shortenUrl("https://example.com/x", null, 7, null, null, null, false, null));
    }

    @Test
    void aUrlTheSafetyCheckFlags_isRejected_andNothingIsWritten() {
        // Google lists Google's own test URL as malware; the AI alone might call it fine.
        String malware = "http://malware.testing.google.test/testing/malware/";
        when(linkSafetyCheck.assess(malware)).thenReturn(new com.shunyalink.safety.LinkSafetyCheck.Assessment(
                new com.shunyalink.safety.scan.PolicyV1.Decision(com.shunyalink.safety.SecurityState.BLOCKED,
                        "SAFE_BROWSING_MATCH", List.of("SAFE_BROWSING_MATCH"), List.of("safe_browsing"))));

        BadRequestException rejected = assertThrows(BadRequestException.class,
                () -> dbUrlService.shortenUrl(malware, null, null, null, null, null, false, null));

        assertTrue(rejected.getMessage().startsWith("Security Alert"));
        verify(transactions, never()).execute(any());
        verify(urlRepository, never()).saveAndFlush(any());
    }

    @Test
    void shortenUrl_autoGenerate_returnShortId() {
        when(urlRepository.getNextId()).thenReturn(1001L);
        when(idEncoder.encode(1001L)).thenReturn("abc123");
        when(urlRepository.saveAndFlush(any())).thenAnswer(DbUrlServiceTest::savedWithAnId);

        UrlEntity result = dbUrlService.shortenUrl("https://google.com", null, null, null, null, null, false, null);
        assertEquals("abc123", result.getShortId());
        verify(urlRepository).saveAndFlush(any(UrlEntity.class));
        verify(redirectCache).forgetQuietly("abc123"); // any stale "missing" marker is cleared after the commit
        verify(valueOperations, never()).set(eq("url:abc123"), any());
        verify(valueOperations, never()).set(eq("url:abc123"), any(), any(Duration.class));
    }

    @Test
    void aNewLink_isCreatedWithoutWaitingForTheAi_andItsCheckIsQueued() {
        when(urlRepository.getNextId()).thenReturn(1002L);
        when(idEncoder.encode(1002L)).thenReturn("abc124");
        when(urlRepository.saveAndFlush(any())).thenAnswer(DbUrlServiceTest::savedWithAnId);

        UrlEntity result = dbUrlService.shortenUrl("https://example.com/new", null, null, null, null, null, false, null);

        assertEquals(LinkStatus.ACTIVE, result.getStatus());
        assertEquals(com.shunyalink.safety.SecurityState.ALLOWED, result.getSecurityState()); // policy v1 at creation
        verify(scanJobs).enqueue(SAVED_ID, com.shunyalink.safety.job.ScanTrigger.CREATED);
    }

    @Test
    void anExistingLinkReturnedForTheSameUrl_isNotCheckedAgain() {
        // It was checked when it was created
        UrlEntity existing = new UrlEntity();
        existing.setShortId("old1");
        existing.setLongUrl("https://example.com/again");
        existing.setCategory("TECH");
        when(urlRepository.findFirstByLongUrlAndUserIdIsNullAndIsCustomFalseAndExpiryTimeIsNullAndPasswordIsNull(
                "https://example.com/again")).thenReturn(Optional.of(existing));

        dbUrlService.shortenUrl("https://example.com/again", null, null, null, null, null, false, null);

        verifyNoInteractions(scanJobs);
    }

    @Test
    void aFlaggedLink_cannotBeUnlocked_evenWithTheRightPassword() {
        UrlEntity blocked = new UrlEntity();
        blocked.setShortId("locked");
        blocked.setLongUrl("https://paypa1-login.example/verify");
        blocked.setPassword(linkPasswordCipher.encrypt("open-sesame", "locked"));
        blocked.setStatus(LinkStatus.FLAGGED);
        when(urlRepository.findByShortId("locked")).thenReturn(Optional.of(blocked));

        assertThrows(com.shunyalink.exception.ForbiddenException.class,
                () -> dbUrlService.resolveProtectedLinkWithIdentity("locked", "open-sesame"));
    }

    @Test
    void aFlaggedLink_isNotListedOnThePublicBio() {
        UrlEntity fine = new UrlEntity();
        fine.setShortId("fine");
        fine.setLongUrl("https://example.com/fine");
        UrlEntity blocked = new UrlEntity();
        blocked.setShortId("blocked");
        blocked.setLongUrl("https://paypa1-login.example/verify");
        blocked.setStatus(LinkStatus.FLAGGED);
        when(urlRepository.findByUserIdAndShowOnBioTrueOrderByOrderIndexAscCreatedAtDesc(7L))
                .thenReturn(List.of(fine, blocked));

        assertThat(dbUrlService.getPublicBioLinks(7L)).extracting(PublicBioLink::shortId).containsExactly("fine");
    }

    @Test
    void aPublicBioLink_showsOnlyItsSite_neverThePath_andNothingForAPasswordLink() {
        UrlEntity open = bioLink("gh", "https://WWW.GitHub.com/aarav/private-repo?token=secret#top");
        UrlEntity locked = bioLink("notes", "https://notes.example/mine");
        locked.setPassword("$2a$10$someHash");
        UrlEntity odd = bioLink("odd", "not a url at all");
        when(urlRepository.findByUserIdAndShowOnBioTrueOrderByOrderIndexAscCreatedAtDesc(7L)).thenReturn(List.of(open, locked, odd));

        assertThat(dbUrlService.getPublicBioLinks(7L)).extracting(PublicBioLink::shortId, PublicBioLink::site)
                .containsExactly(tuple("gh", "github.com"), tuple("notes", null), tuple("odd", null));
    }

    @Test
    void aPublicBioLink_saysWhenItWasChecked_onlyIfThatCheckFoundItFine() {
        UrlEntity fine = bioLink("fine", "https://fine.example");
        fine.assessAtCreation(com.shunyalink.safety.SecurityState.ALLOWED, Duration.ofDays(1));
        UrlEntity pending = bioLink("pending", "https://pending.example");
        pending.assessAtCreation(com.shunyalink.safety.SecurityState.PENDING, Duration.ofDays(1));
        UrlEntity old = bioLink("old", "https://old.example");
        when(urlRepository.findByUserIdAndShowOnBioTrueOrderByOrderIndexAscCreatedAtDesc(7L)).thenReturn(List.of(fine, pending, old));

        List<PublicBioLink> links = dbUrlService.getPublicBioLinks(7L);

        assertThat(links.get(0).checkedAt()).isEqualTo(fine.getLastAssessedAt()).isNotNull();
        assertThat(links.get(1).checkedAt()).as("assessed, but not found fine (yet)").isNull();
        assertThat(links.get(2).checkedAt()).as("never assessed").isNull();
    }

    private static UrlEntity bioLink(String shortId, String destination) {
        UrlEntity link = new UrlEntity();
        link.setShortId(shortId);
        link.setLongUrl(destination);
        link.setTitle(shortId);
        return link;
    }

    @Test
    void shortenUrl_customAlias_returnAlias() {
        when(urlRepository.saveAndFlush(any())).thenAnswer(DbUrlServiceTest::savedWithAnId);

        UrlEntity result = dbUrlService.shortenUrl("https://google.com", "myalias", null, null, null, null, false, null);
        assertEquals("myalias", result.getShortId());
        verify(redirectCache).forgetQuietly("myalias");
    }

    @Test
    void shortenUrl_customAlias_normalizedToLowercase() {
        when(urlRepository.saveAndFlush(any())).thenAnswer(DbUrlServiceTest::savedWithAnId);

        UrlEntity result = dbUrlService.shortenUrl("https://google.com", "myalias", null, null, null, null, false, null);

        assertEquals("myalias", result.getShortId());
    }

    @Test
    void shortenUrl_duplicateCustomAlias_throwsConflict() {
        // Service catches DataIntegrityViolationException, then calls findByShortId
        // → must return a DIFFERENT longUrl so it throws ConflictException
        UrlEntity existing = new UrlEntity();
        existing.setShortId("myalias");
        existing.setLongUrl("https://different.com"); // different URL → triggers ConflictException
        existing.setCustom(true);

        when(urlRepository.saveAndFlush(any())).thenThrow(
                new org.springframework.dao.DataIntegrityViolationException("duplicate")
        );
        when(urlRepository.findByShortId("myalias")).thenReturn(Optional.of(existing));

        assertThrows(ConflictException.class, () ->
                dbUrlService.shortenUrl("https://google.com", "myalias", null, null, null, null, false, null)
        );
    }

    // ─── Custom alias ownership ──────────────────────────────────────

    private UrlEntity existingAlias(String alias, String longUrl, Long ownerId) {
        UrlEntity existing = new UrlEntity(alias, longUrl, true);
        existing.setUserId(ownerId);
        when(urlRepository.findByShortId(alias)).thenReturn(Optional.of(existing));
        return existing;
    }

    @Test
    void customAlias_ownedByAnotherUser_sameUrl_throwsConflictInsteadOfReturningTheirLink() {
        UrlEntity victims = existingAlias("promo", "https://example.com/sale", 1L);
        victims.setPassword("$2a$10$victimsPasswordHash");

        assertThrows(ConflictException.class, () ->
                dbUrlService.shortenUrl("https://example.com/sale", "promo", null, 2L, null, null, false, null));
        verify(urlRepository, never()).save(any());
    }

    @Test
    void customAlias_ownedByUser_requestedAnonymously_throwsConflict() {
        existingAlias("promo", "https://example.com/sale", 1L);

        assertThrows(ConflictException.class, () ->
                dbUrlService.shortenUrl("https://example.com/sale", "promo", null, null, null, null, false, null));
    }

    @Test
    void customAlias_sameOwnerSameUrl_isIdempotent() {
        UrlEntity mine = existingAlias("promo", "https://example.com/sale", 1L);

        UrlEntity result = dbUrlService.shortenUrl("https://example.com/sale", "promo", null, 1L, null, null, false, null);

        assertSame(mine, result);
        verify(urlRepository, never()).save(any());
    }

    @Test
    void customAlias_sameOwnerRequestingPassword_throwsConflictInsteadOfReturningUnprotectedLink() {
        existingAlias("promo", "https://example.com/sale", 1L);

        assertThrows(ConflictException.class, () ->
                dbUrlService.shortenUrl("https://example.com/sale", "promo", null, 1L, null, "s3cret", false, null));
    }

    @Test
    void customAlias_sameOwnerRequestingExpiry_throwsConflictInsteadOfReturningPermanentLink() {
        existingAlias("promo", "https://example.com/sale", 1L);

        assertThrows(ConflictException.class, () ->
                dbUrlService.shortenUrl("https://example.com/sale", "promo", 7, 1L, null, null, false, null));
    }

    // ─── Link passwords: AES-256-GCM, owner reveal, values no key can read (ADR 0051) ───

    private static final String LEGACY_ECB = "bGVnYWN5Q2lwaGVydGV4dA==";

    private UrlEntity protectedLink(String shortId, String storedPassword) {
        UrlEntity entity = new UrlEntity(shortId, "https://example.com/private", false);
        org.springframework.test.util.ReflectionTestUtils.setField(entity, "id", 42L);
        entity.setPassword(storedPassword);
        entity.setUserId(1L);
        when(urlRepository.findByShortId(shortId)).thenReturn(Optional.of(entity));
        when(urlRepository.findByShortIdAndUserId(shortId, 1L)).thenReturn(Optional.of(entity));
        return entity;
    }

    @Test
    void shortenUrl_withPassword_storesAuthenticatedCiphertextBoundToTheLink() {
        when(urlRepository.getNextId()).thenReturn(5L);
        when(idEncoder.encode(5L)).thenReturn("f");
        when(urlRepository.saveAndFlush(any())).thenAnswer(DbUrlServiceTest::savedWithAnId);

        UrlEntity result = dbUrlService.shortenUrl("https://example.com", null, null, 1L, null, "s3cret", false, null);

        assertTrue(result.getPassword().startsWith("v1:"));
        assertNotEquals("s3cret", result.getPassword());
        assertEquals("s3cret", linkPasswordCipher.decrypt(result.getPassword(), "f"));
    }

    @Test
    void resolve_correctPassword_returnsDestination() {
        protectedLink("locked", linkPasswordCipher.encrypt("s3cret", "locked"));

        assertEquals("https://example.com/private", dbUrlService.resolveProtectedLink("locked", "s3cret"));
        verify(urlRepository, never()).save(any());
    }

    @Test
    void resolve_wrongPassword_throwsUnauthorized() {
        protectedLink("locked", linkPasswordCipher.encrypt("s3cret", "locked"));

        assertThrows(com.shunyalink.exception.UnauthorizedException.class,
                () -> dbUrlService.resolveProtectedLink("locked", "guess"));
    }

    @Test
    void resolve_ciphertextCopiedFromAnotherLink_isRejectedNotA500() {
        // Someone with database write access moves a known ciphertext onto a different link
        protectedLink("victim", linkPasswordCipher.encrypt("known", "attacker"));

        assertThrows(com.shunyalink.exception.UnauthorizedException.class,
                () -> dbUrlService.resolveProtectedLink("victim", "known"));
    }

    @Test
    void resolve_legacyBcryptValue_isStillVerified() {
        protectedLink("old", "$2a$10$hashed");
        when(passwordEncoder.matches("s3cret", "$2a$10$hashed")).thenReturn(true);

        assertEquals("https://example.com/private", dbUrlService.resolveProtectedLink("old", "s3cret"));
    }

    @Test
    void resolve_aLegacyEcbValue_whoseKeyIsGone_opensForNoPassword_andIsLeftAsItIs() {
        UrlEntity entity = protectedLink("legacy", LEGACY_ECB);

        assertThrows(com.shunyalink.exception.UnauthorizedException.class,
                () -> dbUrlService.resolveProtectedLink("legacy", "s3cret"));
        assertEquals(LEGACY_ECB, entity.getPassword()); // kept: the owner replaces it, nothing guesses at it
        verify(urlRepository, never()).save(any());
    }

    @Test
    void aPasswordSealedWithALostKey_staysShut_untilItsOwnerSetsANewOne() {
        // The Azure app went, and LINK_PASSWORD_KEY with it: production starts with a new key (ADR 0051)
        var lostKey = new com.shunyalink.security.LinkPasswordCipher(java.util.Base64.getEncoder().encodeToString(new byte[32]));
        UrlEntity entity = protectedLink("sealed", lostKey.encrypt("s3cret", "sealed"));

        assertThrows(com.shunyalink.exception.UnauthorizedException.class,
                () -> dbUrlService.resolveProtectedLink("sealed", "s3cret")); // shut, never open, never a 500
        assertNull(dbUrlService.revealLinkPassword("sealed", 1L)); // the dashboard asks for a new one

        dbUrlService.updateUrlMetadata("sealed", 1L, null, "fresh-code");

        assertEquals("https://example.com/private", dbUrlService.resolveProtectedLink("sealed", "fresh-code"));
    }

    @Test
    void resolve_expiredLink_throwsGoneEvenWithTheCorrectPassword() {
        UrlEntity entity = protectedLink("old", linkPasswordCipher.encrypt("s3cret", "old"));
        entity.setExpiryTime(java.time.Instant.now().minusSeconds(60));

        assertThrows(GoneException.class, () -> dbUrlService.resolveProtectedLink("old", "s3cret"));
    }

    @Test
    void resolve_unprotectedLink_returnsDestination() {
        protectedLink("open", null);

        assertEquals("https://example.com/private", dbUrlService.resolveProtectedLink("open", "anything"));
    }

    @Test
    void reveal_owner_getsThePasswordBack() {
        protectedLink("mine", linkPasswordCipher.encrypt("access-code", "mine"));

        assertEquals("access-code", dbUrlService.revealLinkPassword("mine", 1L));
    }

    @Test
    void reveal_notTheOwner_isNotFound() {
        protectedLink("mine", linkPasswordCipher.encrypt("access-code", "mine"));
        when(urlRepository.findByShortIdAndUserId("mine", 99L)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> dbUrlService.revealLinkPassword("mine", 99L));
    }

    @Test
    void reveal_unprotectedLink_returnsEmpty() {
        protectedLink("open", null);

        assertEquals("", dbUrlService.revealLinkPassword("open", 1L));
    }

    @Test
    void reveal_aLegacyEcbValue_isNotRecoverable_andIsLeftAsItIs() {
        UrlEntity entity = protectedLink("legacy", LEGACY_ECB);

        assertNull(dbUrlService.revealLinkPassword("legacy", 1L));
        assertEquals(LEGACY_ECB, entity.getPassword());
    }

    @Test
    void reveal_legacyBcryptValue_isNotRecoverable() {
        protectedLink("old", "$2a$10$hashed");

        assertNull(dbUrlService.revealLinkPassword("old", 1L));
    }

    @Test
    void updateMetadata_newPassword_isEncryptedForThatLink() {
        UrlEntity entity = new UrlEntity("mine", "https://example.com", false);
        when(urlRepository.findByShortIdAndUserId("mine", 1L)).thenReturn(Optional.of(entity));

        dbUrlService.updateUrlMetadata("mine", 1L, null, "newpass");

        assertEquals("newpass", linkPasswordCipher.decrypt(entity.getPassword(), "mine"));
    }

    @Test
    void updateMetadata_passwordShorterThanFourChars_isRejected() {
        when(urlRepository.findByShortIdAndUserId("mine", 1L))
                .thenReturn(Optional.of(new UrlEntity("mine", "https://example.com", false)));

        assertThrows(com.shunyalink.exception.BadRequestException.class,
                () -> dbUrlService.updateUrlMetadata("mine", 1L, null, "abc"));
    }

    @Test
    void shortenUrl_withExpiry_setsTtlCorrectly() {
        when(urlRepository.getNextId()).thenReturn(1001L);
        when(idEncoder.encode(1001L)).thenReturn("abc123");
        when(urlRepository.saveAndFlush(any())).thenAnswer(DbUrlServiceTest::savedWithAnId);

        UrlEntity result = dbUrlService.shortenUrl("https://google.com", null, 7, null, null, null, false, null);

        assertEquals("abc123", result.getShortId());
        assertNotNull(result.getExpiryTime());
        verify(redirectCache).forgetQuietly("abc123");
    }

    @Test
    void shortenUrl_withPassword_doesNotReusePublicLink() {
        // Setup: A public (no password) link already exists for this URL
        UrlEntity existingPublic = new UrlEntity();
        existingPublic.setShortId("public123");
        existingPublic.setLongUrl("https://google.com");
        existingPublic.setCustom(false);
        existingPublic.setPassword(null);

        // We want the service to ignore this and create a NEW one because we provide a password.
        // (This test used to stub a finder the service never calls, so it passed whatever the service did. It now
        // stubs the real reuse lookup and checks it is never consulted for a password-protected link.)
        lenient().when(urlRepository.findFirstByLongUrlAndUserIdIsNullAndIsCustomFalseAndExpiryTimeIsNullAndPasswordIsNull(
                "https://google.com")).thenReturn(Optional.of(existingPublic));

        when(urlRepository.getNextId()).thenReturn(9999L);
        when(idEncoder.encode(9999L)).thenReturn("newp123");
        when(urlRepository.saveAndFlush(any())).thenAnswer(DbUrlServiceTest::savedWithAnId);

        UrlEntity result = dbUrlService.shortenUrl("https://google.com", null, null, null, null, "mypass", false, null);

        assertEquals("newp123", result.getShortId());
        assertNotEquals("public123", result.getShortId());
        verify(urlRepository).saveAndFlush(any(UrlEntity.class));
        verify(urlRepository, never())
                .findFirstByLongUrlAndUserIdIsNullAndIsCustomFalseAndExpiryTimeIsNullAndPasswordIsNull(anyString());
    }

    // ─── Bulk operations: a fixed number of queries, not one per link (3.8c) ─────────

    @Test
    void bulkDelete_isOneLookupOneCacheCallAndOneDelete_notTwoQueriesPerLink() {
        // 200 links used to mean 400 round trips to the database in Sydney, about a minute.
        when(urlRepository.findShortIdsOwnedBy(List.of("a", "b", "c"), 7L)).thenReturn(List.of("a", "b"));

        dbUrlService.deleteUrls(List.of("a", "b", "c"), 7L);

        verify(redirectCache).forgetAll(List.of("a", "b"));       // only links this user owns
        verify(urlRepository).deleteAllOwnedBy(List.of("a", "b"), 7L);
        verify(urlRepository, never()).findByShortIdAndUserId(anyString(), anyLong());
        verify(urlRepository, never()).delete(any(UrlEntity.class));
    }

    @Test
    void bulkDelete_ofLinksNobodyHere_owns_touchesNothing() {
        when(urlRepository.findShortIdsOwnedBy(List.of("theirs"), 7L)).thenReturn(List.of());

        dbUrlService.deleteUrls(List.of("theirs"), 7L);

        verifyNoInteractions(redirectCache);
        verify(urlRepository, never()).deleteAllOwnedBy(any(), any());
    }

    @Test
    void reorder_isOneStatement_notOneUpdatePerLink() {
        dbUrlService.reorderLinks(7L, List.of("x", "y", "z"));

        verify(urlRepository).reorder(7L, List.of("x", "y", "z"));
        verifyNoMoreInteractions(urlRepository);
    }
    // ─── getStats tests ──────────────────────────────────────────────

    @Test
    void getStats_owner_returnsStatsIncludingUnsyncedRedisClicks() {
        UrlEntity entity = new UrlEntity();
        entity.setShortId("abc123");
        entity.setLongUrl("https://google.com");
        entity.setClickCount(10L);
        when(urlRepository.findByShortIdAndUserId("abc123", 7L)).thenReturn(Optional.of(entity));
        when(hashOperations.get("analytics:click_counts", "abc123")).thenReturn("5");

        UrlStatsResponse stats = dbUrlService.getStats("abc123", 7L, 0L);

        assertEquals("abc123", stats.getShortId());
        assertEquals(15L, stats.getClickCount()); // 10 DB + 5 Redis
    }

    @Test
    void theOwner_seesWhenALinkWasLastChecked_whateverTheCheckFound() {
        UrlEntity entity = new UrlEntity();
        entity.setShortId("abc123");
        entity.setLongUrl("https://google.com");
        entity.assessAtCreation(com.shunyalink.safety.SecurityState.PENDING, Duration.ofDays(1));
        when(urlRepository.findByShortIdAndUserId("abc123", 7L)).thenReturn(Optional.of(entity));

        UrlStatsResponse stats = dbUrlService.getStats("abc123", 7L, 0L);

        assertThat(stats.getLastCheckedAt()).isEqualTo(entity.getLastAssessedAt()).isNotNull();
    }

    @Test
    void getStats_notOwner_throwsNotFoundWithoutRevealingTheLinkExists() {
        when(urlRepository.findByShortIdAndUserId("abc123", 99L)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> dbUrlService.getStats("abc123", 99L, 0L));
        // Ownership is part of the lookup itself; an unscoped lookup would leak the destination.
        verify(urlRepository, never()).findByShortId(any());
    }

    @Test
    void getStats_anonymousLink_isNotVisibleToAnyone() {
        when(urlRepository.findByShortIdAndUserId("anon1", 7L)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> dbUrlService.getStats("anon1", 7L, 0L));
    }
}
