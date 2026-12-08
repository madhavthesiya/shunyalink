package com.shunyalink.safety.scan;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.google.common.net.InternetDomainName;
import com.shunyalink.cp.LlmIntegrationService;
import com.shunyalink.safety.SafeBrowsingClient;
import com.shunyalink.safety.SafeBrowsingClient.Verdict;
import com.shunyalink.safety.job.ScanFailedException;
import com.shunyalink.safety.job.ScanStage;
import com.shunyalink.safety.job.ScanTrigger;
import com.shunyalink.safety.job.ScanVerdict;
import com.shunyalink.safety.scan.LinkScanPipeline.AiMode;
import com.shunyalink.upstream.Upstreams;
import com.shunyalink.url.SafeUrlFetcher;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Writer;
import java.net.IDN;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * LinkGuard's evaluation (plan PR 11; how to run it: {@code eval/linkguard/README.md}). Not a unit test: the build never
 * runs it (surefire only picks up names ending in Test), and it does one step when asked:
 * <pre>mvnw test -Dtest=LinkGuardEvaluation -Dlinkguard.eval=prepare|collect|score</pre>
 * <ul>
 *   <li><b>prepare</b>: downloads the lists, samples the cases into {@code data/cases.jsonl} (local, never committed:
 *       the licences and live phishing links) and writes {@code manifest.json}, which is committed.</li>
 *   <li><b>collect</b>: asks Safe Browsing and the AI about each case once, with the owner's keys, and records the
 *       answers and how long they took in {@code data/evidence.jsonl}. Resumable.</li>
 *   <li><b>score</b>: replays the recorded answers through the real {@link LinkScanPipeline} in each variant and writes
 *       {@code results/<date>-<what ran>.md}: counts only, no URLs except our own synthetic ones.</li>
 * </ul>
 * <p>{@code -Dlinkguard.eval.provider=gemini} (or {@code groq}) asks only that AI, and {@code -Dlinkguard.eval.label=…}
 * names a set of answers (a new prompt, say). Either keeps the answers apart, in {@code data/evidence-gemini-prompt-v2.jsonl}
 * for both; score then writes {@code results/<date>-sb-ai-gemini-prompt-v2.md}. Safe Browsing's answers are taken from
 * {@code data/evidence.jsonl} where it has them, so two runs differ only in the AI. A results file is never overwritten.
 * No case URL is ever fetched: the pipeline gets a fetcher that finds no landing page, and the lists are only read.
 */
class LinkGuardEvaluation {

    static final Path DIR = Path.of("..", "eval", "linkguard").toAbsolutePath().normalize();
    static final Path DATA = DIR.resolve("data");
    static final Path CASES = DATA.resolve("cases.jsonl");
    static final Path EVIDENCE = DATA.resolve("evidence.jsonl");

    /** Blank: the production order (Gemini, then Groq) into evidence.jsonl. Otherwise one provider, in its own file. */
    static String provider() {
        String provider = System.getProperty("linkguard.eval.provider", "").strip();
        if (!Set.of("", "gemini", "groq").contains(provider)) {
            throw new IllegalArgumentException("-Dlinkguard.eval.provider is gemini or groq, not " + provider);
        }
        return provider;
    }

    /** A name for a set of answers, such as the prompt that produced them: lower-case letters, digits and dashes. */
    static String label() {
        String label = System.getProperty("linkguard.eval.label", "").strip();
        if (!label.matches("[a-z0-9-]*")) {
            throw new IllegalArgumentException("-Dlinkguard.eval.label is lower-case letters, digits and dashes, not " + label);
        }
        return label;
    }

    /** "-gemini-prompt-v2", or "" for the main run. */
    static String answerSet() {
        return (provider().isEmpty() ? "" : "-" + provider()) + (label().isEmpty() ? "" : "-" + label());
    }

    static Path evidenceFile() {
        return answerSet().isEmpty() ? EVIDENCE : DATA.resolve("evidence" + answerSet() + ".jsonl");
    }
    static final Path SYNTHETIC = DIR.resolve("cases").resolve("synthetic.jsonl");

    static final String PHISHING_DATABASE =
            "https://raw.githubusercontent.com/Phishing-Database/Phishing.Database/master/phishing-links-ACTIVE.txt";
    static final String PHISHUNT = "https://phishunt.io/feed.txt";
    static final int PER_STRATUM = 250;
    static final int POPULAR_RANKS = 10_000;

    // The value gate, fixed before any run with the AI (docs/linkguard/evaluation.md).
    static final double MIN_RECALL_GAIN = 0.05;
    static final double MAX_FPR_RISE = 0.01;
    static final double ALPHA = 0.05;

    /** ≈ the phishing prompt's length ÷ 4, plus the URL and a one-line reply. An estimate: thinking tokens aren't counted. */
    static final int ESTIMATED_TOKENS_PER_CALL = 420;

    /** This many unanswered AI questions in a row means a used-up quota: collect stops and resumes on the next run. */
    static final int QUOTA_WALL = 10;

    private static final JsonMapper JSON = JsonMapper.shared();
    private static final Pattern AUTHORITY = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*://([^/?#]*)");

    record Case(String id, String label, String url, String source) {
        boolean adverse() { return label.equals("adverse"); }
    }

    /** provider: who answered the AI question (gemini or groq), empty if nobody did. */
    record Evidence(String id, String safeBrowsing, long safeBrowsingMs, String ai, long aiMs, String provider) { }

    @Test
    void run() throws Exception {
        String step = System.getProperty("linkguard.eval", "");
        switch (step) {
            case "prepare" -> prepare();
            case "collect" -> collect();
            case "score" -> score();
            default -> throw new IllegalArgumentException("Say which step: -Dlinkguard.eval=prepare, collect or score");
        }
    }

    // ─── prepare ───

    void prepare() throws Exception {
        long seed = Long.getLong("linkguard.eval.seed", 20261208L);
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        Files.createDirectories(DATA);
        HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(20)).build();

        String trancoId = new String(get(http, "https://tranco-list.eu/top-1m-id"), StandardCharsets.UTF_8).strip();
        if (!trancoId.matches("[A-Z0-9]{3,8}")) {
            throw new IllegalStateException("Unexpected Tranco list ID");
        }
        Path tranco = save(http, "https://tranco-list.eu/download/" + trancoId + "/1000000", "tranco-" + trancoId + ".csv");
        Path phishunt = save(http, PHISHUNT, "phishunt-" + today + ".txt");
        Path phishingDatabase = save(http, PHISHING_DATABASE, "phishing-database-active-" + today + ".txt");

        List<String> domains = new ArrayList<>();
        for (String line : lines(tranco)) {
            int comma = line.indexOf(',');
            if (comma > 0) {
                domains.add(line.substring(comma + 1).strip().toLowerCase(Locale.ROOT));
            }
        }
        Random random = new Random(seed);
        List<Case> cases = new ArrayList<>();
        int n = 0;
        for (String domain : sample(domains.subList(0, POPULAR_RANKS), random)) {
            cases.add(new Case("tr-%04d".formatted(++n), "benign", "https://" + domain + "/", "tranco-top-10k"));
        }
        for (String domain : sample(domains.subList(POPULAR_RANKS, domains.size()), random)) {
            cases.add(new Case("tr-%04d".formatted(++n), "benign", "https://" + domain + "/", "tranco-long-tail"));
        }

        Set<String> taken = new LinkedHashSet<>();
        Map<String, String> phishuntBySite = onePerSite(lines(phishunt), taken);
        n = 0;
        for (String url : sample(new ArrayList<>(phishuntBySite.values()), random)) {
            cases.add(new Case("ph-%04d".formatted(++n), "adverse", url, "phishunt"));
            taken.add(UrlShapeSignals.site(url));
        }
        Map<String, String> databaseBySite = onePerSite(lines(phishingDatabase), taken);
        n = 0;
        for (String url : sample(new ArrayList<>(databaseBySite.values()), random)) {
            cases.add(new Case("pd-%04d".formatted(++n), "adverse", url, "phishing-database"));
        }

        try (Writer out = Files.newBufferedWriter(CASES, StandardCharsets.UTF_8)) {
            for (Case c : cases) {
                out.write(JSON.writeValueAsString(Map.of("id", c.id(), "label", c.label(), "url", c.url(),
                        "source", c.source())) + "\n");
            }
        }
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("prepared", today);
        manifest.put("seed", seed);
        manifest.put("sampling", "250 random domains from Tranco ranks 1-10,000 and 250 from the rest, as https://<domain>/;"
                + " http(s) URLs only, one per registrable domain, 250 from phishunt, then 250 from Phishing.Database"
                + " on sites phishunt didn't supply");
        manifest.put("split", "by registrable domain: dev if the first byte of SHA-256(domain) is below 77 (about 30%),"
                + " test otherwise; synthetic cases are reported on their own");
        manifest.put("sources", List.of(
                source("Tranco list " + trancoId, "https://tranco-list.eu/list/" + trancoId + "/1000000",
                        "no licence stated; built from Majestic (CC BY 3.0), CrUX (CC BY-SA 4.0), Cloudflare Radar"
                                + " (CC BY-NC 4.0) and Cisco Umbrella; cited, not redistributed", tranco),
                source("phishunt.io feed", PHISHUNT, "CC0 1.0; a listing is 'suspicion, not verdict'", phishunt),
                source("Phishing.Database ACTIVE", PHISHING_DATABASE, "MIT, (c) 2018-2025 Mitchell Krog, Nissar"
                        + " Chababy and the Phishing.Database contributors", phishingDatabase)));
        manifest.put("counts", cases.stream().collect(Collectors.groupingBy(Case::source, TreeMap::new, Collectors.counting())));
        Files.writeString(DIR.resolve("manifest.json"),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(manifest) + "\n", StandardCharsets.UTF_8);
        System.out.printf("Prepared %d cases (%s); manifest.json written%n", cases.size(), manifest.get("counts"));
    }

    private static List<String> sample(List<String> from, Random random) {
        List<String> copy = new ArrayList<>(from);
        Collections.shuffle(copy, random);
        return copy.subList(0, Math.min(PER_STRATUM, copy.size()));
    }

    /** The first http(s) URL of each registrable domain, skipping domains already used. Never fetched. */
    private static Map<String, String> onePerSite(List<String> lines, Set<String> taken) {
        Map<String, String> bySite = new LinkedHashMap<>();
        for (String line : lines) {
            String url = line.strip();
            if (!(url.startsWith("http://") || url.startsWith("https://")) || url.length() > 2048 || url.contains(" ")) {
                continue;
            }
            String site = UrlShapeSignals.site(url);
            if (!site.isEmpty() && !taken.contains(site)) {
                bySite.putIfAbsent(site, url);
            }
        }
        return bySite;
    }

    private static Map<String, Object> source(String name, String url, String licence, Path file) throws Exception {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("name", name);
        s.put("url", url);
        s.put("licence", licence);
        s.put("file", file.getFileName().toString());
        s.put("sha256", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file))));
        s.put("lines", lines(file).size());
        return s;
    }

    private static byte[] get(HttpClient http, String url) throws Exception {
        HttpResponse<byte[]> response = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(5))
                .header("User-Agent", "ShunyaLink-eval/1.0").build(), HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("Download failed: " + url + " answered " + response.statusCode());
        }
        return response.body();
    }

    private static Path save(HttpClient http, String url, String name) throws Exception {
        Path file = DATA.resolve(name);
        if (!Files.exists(file)) {
            Files.write(file, get(http, url));
        }
        return file;
    }

    /** Lines of a list, decoding leniently: feeds contain the odd invalid byte. */
    private static List<String> lines(Path file) throws IOException {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(Files.newInputStream(file), StandardCharsets.UTF_8))) {
            return in.lines().toList();
        }
    }

    // ─── collect ───

    void collect() throws Exception {
        Map<String, String> keys = keys();
        MeterRegistry metrics = new SimpleMeterRegistry();
        Upstreams upstreams = new Upstreams(RestClient.builder(),
                new DefaultListableBeanFactory().getBeanProvider(MeterRegistry.class));
        SafeBrowsingClient safeBrowsing = new SafeBrowsingClient(upstreams, keys.getOrDefault("SAFE_BROWSING_API_KEY", ""), metrics);
        String gemini = provider().equals("groq") ? "" : keys.getOrDefault("GEMINI_API_KEY", "");
        String groq = provider().equals("gemini") ? "" : keys.getOrDefault("GROQ_API_KEY", "");
        // A separate answer set shares the main run's Safe Browsing answers, so only the AI differs between them
        Map<String, Evidence> shared = answerSet().isEmpty() ? Map.of() : evidence(EVIDENCE);
        boolean aiOn = !gemini.isBlank() || !groq.isBlank();
        if (!safeBrowsing.isEnabled() && !aiOn && shared.isEmpty()) {
            throw new IllegalStateException("No keys found: put them in eval/linkguard/keys.env (see the README)."
                    + " The score step works without them.");
        }
        LlmIntegrationService ai = new LlmIntegrationService(upstreams, gemini, groq,
                keys.getOrDefault("GEMINI_MODEL", "gemini-3.8-flash"), keys.getOrDefault("GROQ_MODEL", "openai/gpt-oss-20b"),
                metrics);
        long pauseMs = Long.getLong("linkguard.eval.pause", 4500L);
        System.out.printf("Collecting: Safe Browsing %s, AI %s (pause %d ms between AI calls)%n",
                safeBrowsing.isEnabled() ? "on" : "off", aiOn ? "on" : "off", pauseMs);

        ListAppender<ILoggingEvent> aiLog = new ListAppender<>();
        aiLog.start();
        ((ch.qos.logback.classic.Logger) LoggerFactory.getLogger(LlmIntegrationService.class)).addAppender(aiLog);
        List<String> unanswered = new ArrayList<>(); // consecutive cases the AI didn't answer, not yet written

        Map<String, Evidence> done = evidence(evidenceFile());
        List<Case> cases = cases();
        int asked = 0;
        int i = 0;
        for (Case c : cases) {
            i++;
            Evidence before = done.get(c.id());
            boolean redo = before == null || before.safeBrowsing().equals("UNAVAILABLE")
                    || (safeBrowsing.isEnabled() && before.safeBrowsing().equals("DISABLED"))
                    || (aiOn && before.ai().equals("NOT_RUN"));
            if (!redo) {
                continue;
            }
            long start = System.nanoTime();
            Evidence recorded = shared.get(c.id());
            boolean reuse = recorded != null && Set.of("CLEAR", "UNSAFE").contains(recorded.safeBrowsing());
            Verdict verdict = reuse ? Verdict.valueOf(recorded.safeBrowsing()) : safeBrowsing.check(c.url());
            for (int attempt = 1; verdict == Verdict.UNAVAILABLE && attempt < 3; attempt++) {
                Thread.sleep(2000L * attempt); // the job queue retries the same way, more slowly
                verdict = safeBrowsing.check(c.url());
            }
            long safeBrowsingMs = reuse ? recorded.safeBrowsingMs() : millisSince(start);
            String opinion = "NOT_RUN";
            String provider = "";
            long aiMs = 0;
            if (aiOn && verdict == Verdict.UNSAFE) {
                opinion = "NOT_ASKED"; // the pipeline never asks once Safe Browsing has matched
            } else if (aiOn) {
                if (asked++ > 0) {
                    Thread.sleep(pauseMs); // stay inside the free tier's requests per minute
                }
                aiLog.list.clear();
                start = System.nanoTime();
                Optional<Boolean> phishing = ai.phishingVerdict(c.url());
                aiMs = millisSince(start);
                opinion = phishing.map(flagged -> flagged ? "FLAGGED" : "CLEAR").orElse("UNAVAILABLE");
                // The service tries Gemini, then Groq, and warns when Gemini fails: that says who answered
                boolean geminiFailed = aiLog.list.stream().anyMatch(e -> e.getFormattedMessage().startsWith("Phishing check: gemini"));
                provider = phishing.isEmpty() ? "" : !gemini.isBlank() && !geminiFailed ? "gemini" : "groq";
            }
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("id", c.id());
            line.put("safeBrowsing", verdict.name());
            line.put("safeBrowsingMs", safeBrowsingMs);
            line.put("ai", opinion);
            line.put("aiMs", aiMs);
            line.put("provider", provider);
            unanswered.add(JSON.writeValueAsString(line) + "\n");
            if (!opinion.equals("UNAVAILABLE")) {
                for (String pending : unanswered) {
                    Files.writeString(evidenceFile(), pending, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                }
                unanswered.clear();
            } else if (unanswered.size() >= QUOTA_WALL) {
                // Ten in a row is a used-up daily quota, not the AI's real availability: don't record those as answers
                System.out.printf("Stopped: the AI didn't answer %d times in a row, probably a daily quota. Run collect"
                        + " again later; it carries on from case %d.%n", QUOTA_WALL, i - QUOTA_WALL + 1);
                return;
            }
            if (i % 25 == 0) {
                System.out.printf("%d of %d cases%n", i, cases.size());
            }
        }
        for (String pending : unanswered) { // fewer than ten at the end: real unavailability
            Files.writeString(evidenceFile(), pending, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
        System.out.printf("Collected; %s%n", metrics.getMeters().stream().filter(m -> m instanceof Counter)
                .map(m -> m.getId().getName() + " " + m.getId().getTag("outcome") + "=" + (long) ((Counter) m).count())
                .collect(Collectors.joining(", ")));
    }

    /** Keys from eval/linkguard/keys.env (git-ignored), else the environment. Never printed. */
    private static Map<String, String> keys() throws IOException {
        Map<String, String> keys = new LinkedHashMap<>();
        for (String name : List.of("SAFE_BROWSING_API_KEY", "GEMINI_API_KEY", "GROQ_API_KEY", "GEMINI_MODEL", "GROQ_MODEL")) {
            String value = System.getenv(name);
            if (value != null && !value.isBlank()) {
                keys.put(name, value.strip());
            }
        }
        Path file = DIR.resolve("keys.env");
        if (Files.exists(file)) {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                int eq = line.indexOf('=');
                if (eq > 0 && !line.strip().startsWith("#")) {
                    String value = line.substring(eq + 1).strip().replaceAll("^\"|\"$", "");
                    if (!value.isEmpty()) {
                        keys.put(line.substring(0, eq).strip(), value);
                    }
                }
            }
        }
        return keys;
    }

    private static long millisSince(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }

    // ─── score ───

    enum Outcome { FLAGGED, ALLOWED, ABSTAINED }

    record Result(Case c, String group, String hosting, Outcome outcome, String rule, List<String> signals, boolean aiAsked,
                  long latencyMs) { }

    record Variant(String key, String name, AiMode mode) { }

    void score() throws Exception {
        List<Case> cases = cases();
        Map<String, Evidence> recorded = evidence(evidenceFile());
        Set<String> popular = popularSites();
        boolean safeBrowsingRan = recorded.values().stream().anyMatch(e -> !e.safeBrowsing().equals("DISABLED"));
        boolean aiRan = recorded.values().stream().anyMatch(e -> Set.of("FLAGGED", "CLEAR", "UNAVAILABLE").contains(e.ai()));

        List<Variant> variants = new ArrayList<>();
        variants.add(new Variant("B", safeBrowsingRan ? "B: deterministic (Safe Browsing + URL-shape rules)"
                : "B: URL-shape rules only (Safe Browsing not run)", AiMode.OFF));
        if (aiRan) {
            variants.add(new Variant("A", "A: AI on every link (ai.mode=ALL)", AiMode.ALL));
            variants.add(new Variant("C", "C: AI on ambiguous links (ai.mode=AMBIGUOUS)", AiMode.AMBIGUOUS));
        }

        Map<String, Evidence> byUrl = new LinkedHashMap<>();
        for (Case c : cases) {
            byUrl.putIfAbsent(c.url(), recorded.getOrDefault(c.id(), new Evidence(c.id(), "DISABLED", 0, "NOT_RUN", 0, "")));
        }
        AtomicInteger aiCalls = new AtomicInteger();
        AtomicInteger missingAi = new AtomicInteger();
        SafeBrowsingClient safeBrowsing = mock(SafeBrowsingClient.class);
        when(safeBrowsing.check(anyString())).thenAnswer(call -> Verdict.valueOf(byUrl.get(call.<String>getArgument(0)).safeBrowsing()));
        LlmIntegrationService ai = mock(LlmIntegrationService.class);
        when(ai.phishingVerdict(anyString())).thenAnswer(call -> {
            aiCalls.incrementAndGet();
            return switch (byUrl.get(call.<String>getArgument(0)).ai()) {
                case "FLAGGED" -> Optional.of(true);
                case "CLEAR" -> Optional.of(false);
                case "UNAVAILABLE" -> Optional.empty();
                default -> {
                    missingAi.incrementAndGet(); // asked, but no answer was recorded: counted as unavailable
                    yield Optional.empty();
                }
            };
        });
        SafeUrlFetcher noFetching = mock(SafeUrlFetcher.class); // finds no landing page: nothing is ever fetched

        LinkScanPipeline warmUp = new LinkScanPipeline(safeBrowsing, new UrlShapeSignals(), ai,
                new PolicyV1(), noFetching, AiMode.OFF);
        for (Case c : cases) { // so the timings below are steady-state, not class loading and the JIT
            try {
                warmUp.scan(new ScanStage.Target(0, c.url(), 1, ScanTrigger.CREATED));
            } catch (ScanFailedException ignored) {
                // timed properly below
            }
        }
        Map<String, List<Result>> results = new LinkedHashMap<>();
        for (Variant v : variants) {
            LinkScanPipeline pipeline = new LinkScanPipeline(safeBrowsing, new UrlShapeSignals(), ai,
                    new PolicyV1(), noFetching, v.mode());
            List<Result> list = new ArrayList<>();
            for (Case c : cases) {
                Evidence e = byUrl.get(c.url());
                aiCalls.set(0);
                long start = System.nanoTime();
                Outcome outcome;
                String rule;
                List<String> signals = List.of();
                try {
                    ScanVerdict verdict = pipeline.scan(new ScanStage.Target(0, c.url(), 1, ScanTrigger.CREATED));
                    outcome = switch (verdict.decision()) {
                        case BLOCKED, REVIEW -> Outcome.FLAGGED;
                        case ALLOWED -> Outcome.ALLOWED;
                        default -> Outcome.ABSTAINED;
                    };
                    String decidedBy = String.valueOf(verdict.evidence().get("rule"));
                    rule = decidedBy;
                    // the URL-shape signal codes, without the rule's own code and the reputation and AI ones
                    signals = verdict.reasonCodes().stream().filter(code -> !code.equals(decidedBy)
                            && !code.startsWith("SAFE_BROWSING") && !code.startsWith("AI_")
                            && !code.equals("NO_ADVERSE_EVIDENCE")).sorted().toList();
                } catch (ScanFailedException unavailable) {
                    outcome = Outcome.ABSTAINED;
                    rule = "SAFE_BROWSING_UNAVAILABLE";
                }
                long computeMs = millisSince(start);
                boolean asked = aiCalls.get() > 0;
                long latency = computeMs + (safeBrowsingRan ? e.safeBrowsingMs() : 0) + (asked ? e.aiMs() : 0);
                list.add(new Result(c, group(c), hosting(c.url(), popular), outcome, rule, signals, asked, latency));
            }
            results.put(v.key(), list);
        }

        Map<String, Long> reputations = recorded.values().stream()
                .collect(Collectors.groupingBy(Evidence::safeBrowsing, TreeMap::new, Collectors.counting()));
        Map<String, Long> answers = recorded.values().stream().filter(e -> !e.ai().equals("NOT_RUN"))
                .collect(Collectors.groupingBy(Evidence::ai, TreeMap::new, Collectors.counting()));
        Map<String, Long> providers = recorded.values().stream().filter(e -> !e.provider().isEmpty())
                .collect(Collectors.groupingBy(Evidence::provider, TreeMap::new, Collectors.counting()));
        String recordedAnswers = recorded.isEmpty() ? ""
                : "Recorded answers, all cases: Safe Browsing " + reputations + "; AI " + answers + ", answered by " + providers + ".";
        String report = report(variants, results, cases.size(), safeBrowsingRan, aiRan, missingAi.get(), popular.isEmpty(),
                recordedAnswers);
        if (Files.isDirectory(DATA)) { // per case, for looking into the numbers; local like the rest of data/
            try (Writer out = Files.newBufferedWriter(DATA.resolve("per-case.jsonl"), StandardCharsets.UTF_8)) {
                for (var entry : results.entrySet()) {
                    for (Result r : entry.getValue()) {
                        out.write(JSON.writeValueAsString(Map.of("variant", entry.getKey(), "id", r.c().id(),
                                "group", r.group(), "hosting", r.hosting(), "outcome", r.outcome().name(), "rule", r.rule(),
                                "signals", r.signals())) + "\n");
                    }
                }
            }
        }
        Files.createDirectories(DIR.resolve("results"));
        String stem = LocalDate.now(ZoneOffset.UTC) + "-" + (safeBrowsingRan ? "sb" : "no-sb") + "-" + (aiRan ? "ai" : "no-ai")
                + answerSet();
        String name = stem + ".md";
        for (int n = 2; Files.exists(DIR.resolve("results").resolve(name)); n++) {
            name = stem + "-" + n + ".md"; // a committed result is never overwritten by a later score
        }
        Files.writeString(DIR.resolve("results").resolve(name), report, StandardCharsets.UTF_8);
        System.out.println(report);
        System.out.println("Written: eval/linkguard/results/" + name);
    }

    static String group(Case c) {
        if (c.source().equals("synthetic")) {
            return "synthetic";
        }
        try {
            byte first = MessageDigest.getInstance("SHA-256").digest(
                    UrlShapeSignals.site(c.url()).getBytes(StandardCharsets.UTF_8))[0];
            return (first & 0xff) < 77 ? "dev" : "test";
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Where a link lives: its own domain, a hosting platform's subdomain (x.vercel.app), a popular site, or an IP. */
    static String hosting(String url, Set<String> popular) {
        Matcher m = AUTHORITY.matcher(url);
        if (!m.find()) {
            return "other";
        }
        String authority = m.group(1).substring(m.group(1).lastIndexOf('@') + 1);
        if (authority.startsWith("[")) {
            return "ip-address";
        }
        String host = authority.contains(":") ? authority.substring(0, authority.indexOf(':')) : authority;
        try {
            InternetDomainName domain = InternetDomainName.from(IDN.toASCII(host, IDN.ALLOW_UNASSIGNED).toLowerCase(Locale.ROOT));
            if (!domain.isUnderPublicSuffix()) {
                return "other";
            }
            if (!domain.publicSuffix().equals(domain.registrySuffix())) {
                return "hosting-platform";
            }
            return popular.contains(domain.topDomainUnderRegistrySuffix().toString()) ? "popular-site" : "own-domain";
        } catch (IllegalArgumentException | IllegalStateException notADomain) {
            return UrlShapeSignals.isIpLiteral(host) ? "ip-address" : "other";
        }
    }

    private static Set<String> popularSites() throws IOException {
        if (!Files.isDirectory(DATA)) {
            return Set.of();
        }
        try (var files = Files.list(DATA)) {
            Optional<Path> tranco = files.filter(p -> p.getFileName().toString().startsWith("tranco-")).findFirst();
            if (tranco.isEmpty()) {
                return Set.of();
            }
            return lines(tranco.get()).stream().limit(POPULAR_RANKS).map(line -> line.substring(line.indexOf(',') + 1).strip())
                    .collect(Collectors.toSet());
        }
    }

    // ─── the report ───

    record Tally(int caught, int missed, int adverseAbstained, int falseAlarms, int cleared, int benignAbstained,
                 int aiCalls, int scans, long p95) {
        int adverse() { return caught + missed + adverseAbstained; }
        int benign() { return falseAlarms + cleared + benignAbstained; }
        double recall() { return ratio(caught, adverse()); }
        double fpr() { return ratio(falseAlarms, benign()); }
    }

    static Tally tally(List<Result> results) {
        int[] t = new int[7];
        List<Long> latencies = new ArrayList<>();
        for (Result r : results) {
            int base = r.c().adverse() ? 0 : 3;
            t[base + r.outcome().ordinal()]++; // FLAGGED, ALLOWED, ABSTAINED
            t[6] += r.aiAsked() ? 1 : 0;
            latencies.add(r.latencyMs());
        }
        Collections.sort(latencies);
        long p95 = latencies.isEmpty() ? 0 : latencies.get((int) Math.ceil(0.95 * latencies.size()) - 1);
        return new Tally(t[0], t[1], t[2], t[3], t[4], t[5], t[6], results.size(), p95);
    }

    static String report(List<Variant> variants, Map<String, List<Result>> results, int total, boolean safeBrowsingRan,
                         boolean aiRan, int missingAi, boolean noTranco, String recordedAnswers) {
        StringBuilder out = new StringBuilder();
        out.append("# LinkGuard evaluation run, ").append(LocalDate.now(ZoneOffset.UTC)).append("\n\n");
        out.append("Rules at commit `").append(commit()).append("`. ").append(total).append(" cases. Safe Browsing: ")
                .append(safeBrowsingRan ? "answers recorded" : "**not run**").append(". AI: ")
                .append(aiRan ? "answers recorded" : "**not run**").append(".");
        if (missingAi > 0) {
            out.append(" ").append(missingAi).append(" AI questions had no recorded answer and count as unavailable.");
        }
        if (!recordedAnswers.isEmpty()) {
            out.append(" ").append(recordedAnswers);
        }
        if (noTranco) {
            out.append(" The Tranco file isn't here, so \"popular-site\" hosting can't be told apart.");
        }
        out.append("\n\nFlagged = BLOCKED or REVIEW; abstained = UNKNOWN, or Safe Browsing unreachable. Recall counts an"
                + " abstention as not caught. Intervals are Wilson 95%. Latency adds the recorded Safe Browsing and AI"
                + " times to the measured rule time. AI calls are the scans that asked the AI.\n");

        for (String group : List.of("test", "dev", "synthetic")) {
            String title = switch (group) {
                case "test" -> "Test split: the headline";
                case "dev" -> "Dev split: for tuning, so not evidence";
                default -> "Synthetic cases: written by the rules' author, so not evidence";
            };
            out.append("\n## ").append(title).append("\n\n");
            out.append("| Variant | Adverse caught | Recall (95% CI) | False alarms | False-positive rate (95% CI) | Precision"
                    + " | Abstained | AI calls per scan | ≈ tokens per scan | p95 ms |\n");
            out.append("|---|---|---|---|---|---|---|---|---|---|\n");
            for (Variant v : variants) {
                Tally t = tally(results.get(v.key()).stream().filter(r -> r.group().equals(group)).toList());
                double[] recall = wilson(t.caught(), t.adverse());
                double[] fpr = wilson(t.falseAlarms(), t.benign());
                double perScan = ratio(t.aiCalls(), t.scans());
                out.append("| ").append(v.name()).append(" | ").append(t.caught()).append(" / ").append(t.adverse())
                        .append(" | ").append(pct(t.recall())).append(" (").append(pct(recall[0])).append("–").append(pct(recall[1]))
                        .append(") | ").append(t.falseAlarms()).append(" / ").append(t.benign())
                        .append(" | ").append(pct(t.fpr())).append(" (").append(pct(fpr[0])).append("–").append(pct(fpr[1]))
                        .append(") | ").append(pct(ratio(t.caught(), t.caught() + t.falseAlarms())))
                        .append(" | ").append(t.adverseAbstained() + t.benignAbstained())
                        .append(" | ").append(fmt(perScan)).append(" | ").append(Math.round(perScan * ESTIMATED_TOKENS_PER_CALL))
                        .append(" | ").append(t.p95()).append(" |\n");
            }
        }

        if (aiRan) {
            out.append("\n## Against B, test split\n\n");
            out.append("Paired: the same cases under both variants. McNemar's exact test on the adverse cases they"
                    + " disagree about.\n\n");
            out.append("| Variant | Extra catches | Catches lost | McNemar p | Extra false alarms | False alarms removed |\n");
            out.append("|---|---|---|---|---|---|\n");
            for (String key : List.of("A", "C")) {
                Paired p = paired(results.get("B"), results.get(key), "test");
                out.append("| ").append(key).append(" | ").append(p.gained()).append(" | ").append(p.lost()).append(" | ")
                        .append(fmt(p.p())).append(" | ").append(p.newFalseAlarms()).append(" | ")
                        .append(p.removedFalseAlarms()).append(" |\n");
            }
        }

        out.append("\n## The value gate\n\n").append(gate(results, aiRan, safeBrowsingRan)).append("\n");

        out.append("\n## By source (test and dev)\n\n| Source | n |");
        variants.forEach(v -> out.append(" ").append(v.key()).append(" flagged |"));
        out.append("\n|---|---|").append("---|".repeat(variants.size())).append("\n");
        Map<String, List<Result>> bySource = results.get("B").stream().filter(r -> !r.group().equals("synthetic"))
                .collect(Collectors.groupingBy(r -> r.c().source() + " (" + r.c().label() + ")", TreeMap::new, Collectors.toList()));
        bySource.forEach((source, list) -> {
            out.append("| ").append(source).append(" | ").append(list.size()).append(" |");
            Set<String> ids = list.stream().map(r -> r.c().id()).collect(Collectors.toSet());
            for (Variant v : variants) {
                long flagged = results.get(v.key()).stream().filter(r -> ids.contains(r.c().id()) && r.outcome() == Outcome.FLAGGED).count();
                out.append(" ").append(flagged).append(" (").append(pct(ratio((int) flagged, list.size()))).append(") |");
            }
            out.append("\n");
        });

        out.append("\n## Adverse cases by where they're hosted (test and dev)\n\n| Hosting | n |");
        variants.forEach(v -> out.append(" ").append(v.key()).append(" caught |"));
        out.append("\n|---|---|").append("---|".repeat(variants.size())).append("\n");
        Map<String, List<Result>> byHosting = results.get("B").stream().filter(r -> !r.group().equals("synthetic") && r.c().adverse())
                .collect(Collectors.groupingBy(Result::hosting, TreeMap::new, Collectors.toList()));
        byHosting.forEach((hosting, list) -> {
            out.append("| ").append(hosting).append(" | ").append(list.size()).append(" |");
            Set<String> ids = list.stream().map(r -> r.c().id()).collect(Collectors.toSet());
            for (Variant v : variants) {
                long caught = results.get(v.key()).stream().filter(r -> ids.contains(r.c().id()) && r.outcome() == Outcome.FLAGGED).count();
                out.append(" ").append(caught).append(" (").append(pct(ratio((int) caught, list.size()))).append(") |");
            }
            out.append("\n");
        });

        out.append("\n## Which rule decided (test and dev)\n\n| Variant | Rule | Adverse | Benign |\n|---|---|---|---|\n");
        for (Variant v : variants) {
            Map<String, int[]> byRule = new TreeMap<>();
            results.get(v.key()).stream().filter(r -> !r.group().equals("synthetic"))
                    .forEach(r -> byRule.computeIfAbsent(r.rule(), k -> new int[2])[r.c().adverse() ? 0 : 1]++);
            byRule.forEach((rule, n) -> out.append("| ").append(v.key()).append(" | ").append(rule).append(" | ")
                    .append(n[0]).append(" | ").append(n[1]).append(" |\n"));
        }

        String last = variants.get(variants.size() - 1).key();
        out.append("\n## Adverse cases ").append(last).append(" still misses, by the URL-shape signals they had (test and dev)\n\n");
        out.append("What a smarter step (the PR 8 agent) would have to work from.\n\n| Signals | n |\n|---|---|\n");
        Map<String, Long> missedBySignals = results.get(last).stream()
                .filter(r -> !r.group().equals("synthetic") && r.c().adverse() && r.outcome() != Outcome.FLAGGED)
                .collect(Collectors.groupingBy(r -> r.signals().isEmpty() ? "none" : String.join(" + ", r.signals()),
                        TreeMap::new, Collectors.counting()));
        missedBySignals.forEach((signals, n) -> out.append("| ").append(signals).append(" | ").append(n).append(" |\n"));

        out.append("\n## Synthetic cases each variant got wrong\n\nOur own invented URLs, so they can be listed.\n\n");
        for (Variant v : variants) {
            List<String> wrong = results.get(v.key()).stream().filter(r -> r.group().equals("synthetic"))
                    .filter(r -> r.c().adverse() ? r.outcome() != Outcome.FLAGGED : r.outcome() == Outcome.FLAGGED)
                    .map(r -> "`" + r.c().id() + "` " + (r.c().adverse() ? "missed" : "false alarm") + " (" + r.rule() + ")")
                    .toList();
            out.append("- ").append(v.key()).append(": ").append(wrong.isEmpty() ? "none" : String.join(", ", wrong)).append("\n");
        }
        return out.toString();
    }

    record Paired(int gained, int lost, double p, int newFalseAlarms, int removedFalseAlarms) { }

    static Paired paired(List<Result> base, List<Result> other, String group) {
        int gained = 0, lost = 0, newFalse = 0, removedFalse = 0;
        for (int i = 0; i < base.size(); i++) {
            Result b = base.get(i);
            Result o = other.get(i);
            if (!b.group().equals(group)) {
                continue;
            }
            boolean bFlag = b.outcome() == Outcome.FLAGGED;
            boolean oFlag = o.outcome() == Outcome.FLAGGED;
            if (b.c().adverse()) {
                gained += !bFlag && oFlag ? 1 : 0;
                lost += bFlag && !oFlag ? 1 : 0;
            } else {
                newFalse += !bFlag && oFlag ? 1 : 0;
                removedFalse += bFlag && !oFlag ? 1 : 0;
            }
        }
        return new Paired(gained, lost, mcnemar(gained, lost), newFalse, removedFalse);
    }

    /** The pre-registered decision (docs/linkguard/evaluation.md), applied to the test split. */
    static String gate(Map<String, List<Result>> results, boolean aiRan, boolean safeBrowsingRan) {
        if (!aiRan) {
            return "Not evaluated: no AI answers were recorded, so there is nothing to compare B with.";
        }
        String caveat = safeBrowsingRan ? "" : " **Safe Browsing wasn't run, so this B isn't production's B: don't act on it.**";
        boolean a = passes(results.get("B"), results.get("A"));
        boolean c = passes(results.get("B"), results.get("C"));
        String decision;
        if (!a && !c) {
            decision = "Neither AI variant passes. Decision: `ai.mode=OFF`; the AI leaves the scan path and the claims,"
                    + " and the agent (PR 8) isn't built.";
        } else if (c && !a) {
            decision = "C passes and A doesn't. Decision: `ai.mode=AMBIGUOUS`.";
        } else if (a && !c) {
            decision = "A passes and C doesn't. Decision: `ai.mode=ALL`.";
        } else {
            decision = passes(results.get("C"), results.get("A"))
                    ? "Both pass, and A also passes against C. Decision: `ai.mode=ALL`."
                    : "Both pass; A doesn't pass against C, so the cheaper one. Decision: `ai.mode=AMBIGUOUS`.";
        }
        return "A variant passes against a baseline when, on the test split, its recall is at least "
                + pct(MIN_RECALL_GAIN) + " points higher, McNemar's p is below " + ALPHA
                + ", and its false-positive rate is at most " + pct(MAX_FPR_RISE) + " points higher. " + decision + caveat;
    }

    static boolean passes(List<Result> base, List<Result> other) {
        Tally b = tally(base.stream().filter(r -> r.group().equals("test")).toList());
        Tally o = tally(other.stream().filter(r -> r.group().equals("test")).toList());
        Paired p = paired(base, other, "test");
        return o.recall() - b.recall() >= MIN_RECALL_GAIN && p.p() < ALPHA && o.fpr() - b.fpr() <= MAX_FPR_RISE;
    }

    // ─── statistics ───

    static double ratio(int k, int n) {
        return n == 0 ? Double.NaN : (double) k / n;
    }

    /** Wilson score interval, 95%: honest at small n and near 0 or 1, where the normal approximation isn't. */
    static double[] wilson(int k, int n) {
        if (n == 0) {
            return new double[]{Double.NaN, Double.NaN};
        }
        double z = 1.959964;
        double p = (double) k / n;
        double denominator = 1 + z * z / n;
        double centre = (p + z * z / (2.0 * n)) / denominator;
        double half = z * Math.sqrt(p * (1 - p) / n + z * z / (4.0 * n * n)) / denominator;
        return new double[]{Math.max(0, centre - half), Math.min(1, centre + half)};
    }

    /** McNemar's exact test, two-sided: the binomial test on the b + c pairs where the two variants disagree. */
    static double mcnemar(int b, int c) {
        int n = b + c;
        if (n == 0) {
            return 1.0;
        }
        double[] logFactorial = new double[n + 1];
        for (int i = 1; i <= n; i++) {
            logFactorial[i] = logFactorial[i - 1] + Math.log(i);
        }
        double tail = 0;
        for (int i = 0; i <= Math.min(b, c); i++) {
            tail += Math.exp(logFactorial[n] - logFactorial[i] - logFactorial[n - i] - n * Math.log(2));
        }
        return Math.min(1.0, 2 * tail);
    }

    private static String pct(double value) {
        return Double.isNaN(value) ? "–" : String.format(Locale.ROOT, "%.1f%%", value * 100);
    }

    private static String fmt(double value) {
        return Double.isNaN(value) ? "–" : String.format(Locale.ROOT, "%.3f", value);
    }

    private static String commit() {
        try {
            Process git = new ProcessBuilder("git", "rev-parse", "--short", "HEAD").directory(DIR.toFile()).start();
            String hash = new String(git.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            return git.waitFor() == 0 && !hash.isEmpty() ? hash : "unknown";
        } catch (Exception e) {
            return "unknown";
        }
    }

    // ─── files ───

    static List<Case> cases() throws IOException {
        List<Case> cases = new ArrayList<>();
        for (String line : Files.readAllLines(SYNTHETIC, StandardCharsets.UTF_8)) {
            if (!line.isBlank()) {
                JsonNode n = JSON.readTree(line);
                cases.add(new Case(n.get("id").asString(), n.get("label").asString(), n.get("url").asString(), "synthetic"));
            }
        }
        if (Files.exists(CASES)) {
            for (String line : Files.readAllLines(CASES, StandardCharsets.UTF_8)) {
                if (!line.isBlank()) {
                    JsonNode n = JSON.readTree(line);
                    cases.add(new Case(n.get("id").asString(), n.get("label").asString(), n.get("url").asString(),
                            n.get("source").asString()));
                }
            }
        }
        return cases;
    }

    static Map<String, Evidence> evidence(Path file) throws IOException {
        Map<String, Evidence> evidence = new LinkedHashMap<>();
        if (Files.exists(file)) {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (!line.isBlank()) {
                    JsonNode n = JSON.readTree(line);
                    evidence.put(n.get("id").asString(), new Evidence(n.get("id").asString(), n.get("safeBrowsing").asString(),
                            n.get("safeBrowsingMs").asLong(), n.get("ai").asString(), n.get("aiMs").asLong(),
                            n.has("provider") ? n.get("provider").asString() : ""));
                }
            }
        }
        return evidence; // a later line for the same case replaces an earlier one
    }
}
