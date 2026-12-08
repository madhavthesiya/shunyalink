package com.shunyalink.safety;

import com.shunyalink.BaseIntegrationTest;
import com.shunyalink.url.UrlService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** Plan PR 9, against real PostgreSQL: links are checked again when they're due, and an owner hears about a block once. */
@AutoConfigureMockMvc
class LinkSafetyRecheckIntegrationTest extends BaseIntegrationTest {

    private static final String PAGE = "https://was-fine.example/page";

    @Autowired private LinkSafetyRecheck recheck;
    @Autowired private BlockedLinkNotice notice;
    @Autowired private UrlService urls;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc http;
    @MockitoBean private JavaMailSender mail;

    private final List<String> asked = new CopyOnWriteArrayList<>();
    private final Set<String> listed = new HashSet<>();
    private long owner;

    @BeforeEach
    void anOwnerWithALink() {
        clean();
        when(mail.createMimeMessage()).thenAnswer(call -> new MimeMessage(Session.getInstance(new Properties())));
        jdbc.update("UPDATE urls SET next_scan_at = now() + interval '1 day', owner_notice_due = NULL"); // other tests' links stay out of this
        owner = jdbc.queryForObject("INSERT INTO users (email, name, email_verified) VALUES ('owner@rc.example', 'O', TRUE) RETURNING id", Long.class);
        link("rc-page", PAGE);
        when(safeBrowsing.isEnabled()).thenReturn(true);
        when(safeBrowsing.findListed(anyList())).thenAnswer(call -> {
            List<String> batch = call.getArgument(0);
            asked.addAll(batch);
            return Optional.of(Set.copyOf(batch.stream().filter(listed::contains).toList()));
        });
    }

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM urls WHERE short_id LIKE 'rc-%'");
        jdbc.update("DELETE FROM users WHERE email = 'owner@rc.example'");
    }

    @Test
    void aPageThatTurnsBad_isFoundOnItsNextCheck_blocked_andItsOwnerIsToldOnce() {
        listed.add(PAGE);
        recheck.recheckDueLinks();
        assertThat(asked).as("a new link was just checked: it isn't due yet").isEmpty();

        due("rc-page");
        assertThat(recheck.recheckDueLinks()).isEqualTo(new LinkSafetyRecheck.Result(1, 1, true));
        assertThat(state("rc-page")).isEqualTo("BLOCKED");

        notice.tellOwners();
        notice.tellOwners();
        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mail, times(1)).send(sent.capture());
        assertThat(recipients(sent.getValue())).containsExactly("owner@rc.example");
        assertThat(text(sent.getValue())).contains("/rc-page", "/dashboard").doesNotContain("was-fine.example");
    }

    /**
     * Release check 8: the same journey, timed. The waits between the stages are schedules (a link is due every 6 h, the
     * re-check looks every 5 min, owners' emails go out every minute; docs/linkguard/failures.md adds them up). This
     * measures the work in each stage, against real PostgreSQL and Redis, from the moment Google lists the page.
     */
    @Test
    void aPageThatTurnsBad_timed_fromGoogleListingIt_toVisitorsStopped_andItsOwnerEmailed() throws Exception {
        assertThat(http.perform(get("/rc-page")).andReturn().getResponse().getHeader("Location"))
                .as("in use, so cached").isEqualTo(PAGE);
        due("rc-page");
        listed.add(PAGE);

        long start = System.nanoTime();
        recheck.recheckDueLinks();
        long blocked = sinceMillis(start);
        String location = http.perform(get("/rc-page")).andReturn().getResponse().getHeader("Location");
        long stopped = sinceMillis(start);
        notice.tellOwners();
        long emailed = sinceMillis(start);

        assertThat(state("rc-page")).isEqualTo("BLOCKED");
        assertThat(location).as("the cached redirect went with the block").endsWith("/blocked/rc-page");
        verify(mail).send(any(MimeMessage.class));
        System.out.println("LINK-TURNS-BAD (ms after Google lists the page): blocked=" + blocked + " visitorsStopped=" + stopped
                + " ownerEmailed=" + emailed);
        assertThat(emailed).as("the work itself; the schedules are what take time").isLessThan(5_000);
    }

    private static long sinceMillis(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }

    @Test
    void aLinkThatIsStillFine_isDueAgainInAboutSixHours_andAnExpiredOneIsLeftAlone() {
        link("rc-expired", "https://expired.example/");
        jdbc.update("UPDATE urls SET expiry_time = (now() AT TIME ZONE 'UTC') - interval '1 minute' WHERE short_id = 'rc-expired'");
        due("rc-page");
        due("rc-expired");

        recheck.recheckDueLinks();

        assertThat(asked).containsExactly(PAGE);
        assertThat(nextCheck("rc-page")).isCloseTo(Instant.now().plus(Duration.ofHours(6)), within(Duration.ofMinutes(40)));
        assertThat(state("rc-page")).isEqualTo("ALLOWED");
    }

    @Test
    void aPageThatStartsSendingVisitorsToAListedPage_isBlocked_thoughItsOwnAddressIsClean() {
        when(urlFetcher.landing(PAGE)).thenReturn(Optional.of("https://evil.example/login"));
        listed.add("https://evil.example/login");
        due("rc-page");

        assertThat(recheck.recheckDueLinks().blocked()).isEqualTo(1);
        assertThat(state("rc-page")).isEqualTo("BLOCKED");
    }

    @Test
    void sendingVisitorsToAnotherSite_getsOneFullCheck_perChange_andIsNotABlock() {
        runScanJobs();
        int before = scans("rc-page");
        for (String landing : List.of("https://was-fine.example/en", "https://new-owner.example/", "https://new-owner.example/2", "")) {
            when(urlFetcher.landing(PAGE)).thenReturn(Optional.of(landing).filter(to -> !to.isEmpty())); // last: the site is down
            due("rc-page");
            recheck.recheckDueLinks();
            runScanJobs();
        }
        assertThat(scans("rc-page") - before).isEqualTo(1);
        assertThat(state("rc-page")).isEqualTo("ALLOWED");
    }

    @Test
    void whenGoogleCantBeAsked_nothingIsDecided_andTheLinksComeBackSoon() {
        when(safeBrowsing.findListed(anyList())).thenReturn(Optional.empty());
        due("rc-page");

        assertThat(recheck.recheckDueLinks().complete()).isFalse();

        assertThat(state("rc-page")).isEqualTo("ALLOWED");
        assertThat(nextCheck("rc-page")).isCloseTo(Instant.now().plus(Duration.ofMinutes(15)), within(Duration.ofMinutes(1)));
    }

    @Test
    void aLinkWhoseChecksNeverFinished_getsAFullCheckAgain_butAnOldLinkIsNotJudgedAnew() {
        link("rc-old", "https://old.example/");
        runScanJobs();
        jdbc.update("UPDATE urls SET security_state = 'UNKNOWN' WHERE short_id = 'rc-page'");
        jdbc.update("UPDATE urls SET security_state = 'LEGACY' WHERE short_id = 'rc-old'");
        due("rc-page");
        due("rc-old");

        recheck.recheckDueLinks();
        runScanJobs();

        assertThat(state("rc-page")).isEqualTo("ALLOWED");
        assertThat(state("rc-old")).isEqualTo("LEGACY");
    }

    /** The first look: a new link is compared with its own site; a link from before LinkGuard with where it has led for months. */
    @Test
    void theFirstLook_comparesANewLinkWithItsOwnSite_butAnOldLinkWithWhereItLeadsToday() {
        link("rc-old", "https://old.example/");
        runScanJobs();
        jdbc.update("UPDATE urls SET security_state = 'LEGACY' WHERE short_id = 'rc-old'");
        int newBefore = scans("rc-page"), oldBefore = scans("rc-old");
        when(urlFetcher.landing(PAGE)).thenReturn(Optional.of("https://elsewhere.example/"));
        when(urlFetcher.landing("https://old.example/")).thenReturn(Optional.of("https://moved.example/"));
        due("rc-page");
        due("rc-old");

        recheck.recheckDueLinks();

        assertThat(scans("rc-page") - newBefore).isEqualTo(1);
        assertThat(scans("rc-old") - oldBefore).isZero();
    }

    @Test
    void anEmailThatFails_isTriedAgainLater() {
        due("rc-page");
        listed.add(PAGE);
        recheck.recheckDueLinks();
        doThrow(new MailSendException("down")).when(mail).send(any(MimeMessage.class));
        notice.tellOwners();
        doNothing().when(mail).send(any(MimeMessage.class));
        clearInvocations(mail);

        notice.tellOwners();
        verify(mail, never()).send(any(MimeMessage.class)); // not at once: 15 minutes later
        jdbc.update("UPDATE urls SET owner_notice_due = now() WHERE short_id = 'rc-page' AND owner_notice_due IS NOT NULL");
        notice.tellOwners();
        verify(mail, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void severalBlockedLinks_areOneEmail_andWhoeverSwitchedItOffGetsNone() {
        link("rc-two", PAGE);
        due("rc-page");
        due("rc-two");
        listed.add(PAGE);
        recheck.recheckDueLinks();
        assertThat(asked).as("two links to one page are one question").containsExactly(PAGE);

        jdbc.update("UPDATE users SET security_emails = FALSE WHERE id = ?", owner);
        notice.tellOwners();
        verify(mail, never()).send(any(MimeMessage.class));

        jdbc.update("UPDATE users SET security_emails = TRUE WHERE id = ?", owner);
        notice.tellOwners();
        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mail, times(1)).send(sent.capture());
        assertThat(text(sent.getValue())).contains("/rc-page", "/rc-two");
    }

    @Test
    void aLinkBlockedByItsFirstCheck_isInTheEmailToo() {
        String login = "https://was-fine.example.com/login"; // "login" under a real domain ending is a URL-shape signal: the AI is asked only about links with one (ADR 0060)
        link("rc-login", login);
        when(llmIntegrationService.phishingVerdict(login)).thenReturn(Optional.of(true));
        runScanJobs();
        assertThat(state("rc-login")).isEqualTo("BLOCKED");
        notice.tellOwners();
        verify(mail, times(1)).send(any(MimeMessage.class));
    }

    private static List<String> recipients(MimeMessage message) {
        try {
            return java.util.Arrays.stream(message.getAllRecipients()).map(Object::toString).toList();
        } catch (jakarta.mail.MessagingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Every text body of an email (its plain text and its HTML), joined. */
    private static String text(Part part) {
        try {
            Object content = part.getContent();
            if (content instanceof Multipart multipart) {
                StringBuilder all = new StringBuilder();
                for (int i = 0; i < multipart.getCount(); i++) {
                    all.append(text(multipart.getBodyPart(i))).append('\n');
                }
                return all.toString();
            }
            return content instanceof String s ? s : "";
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void link(String shortId, String url) {
        urls.shortenUrl(url, shortId, null, owner, "T", null, false, null);
    }

    private int scans(String shortId) {
        return jdbc.queryForObject("SELECT count(*) FROM link_scan_job j JOIN urls u ON u.id = j.url_id WHERE u.short_id = ?", Integer.class, shortId);
    }

    private void due(String shortId) {
        jdbc.update("UPDATE urls SET next_scan_at = now() WHERE short_id = ?", shortId);
    }

    private String state(String shortId) {
        return jdbc.queryForObject("SELECT security_state FROM urls WHERE short_id = ?", String.class, shortId);
    }

    private Instant nextCheck(String shortId) {
        return jdbc.queryForObject("SELECT next_scan_at FROM urls WHERE short_id = ?", OffsetDateTime.class, shortId).toInstant();
    }
}
