package com.shunyalink.safety.scan;

import com.google.common.net.InetAddresses;
import com.google.common.net.InternetDomainName;
import com.shunyalink.safety.scan.UrlSignal.Strength;
import org.springframework.stereotype.Component;

import java.net.IDN;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Phishing-shaped facts about a URL, from the string alone: no network, microseconds, so it can run on the request
 * path before a link is created (plan PR 5, policy v1).
 *
 * <p>Parsing is deliberately lenient (a regex over scheme://authority), not {@link java.net.URI}: real links contain
 * characters a strict parser rejects, and a URL we can't parse must not become a false alarm. Registrable domains
 * come from the public suffix list (Guava {@link InternetDomainName}), so {@code evil.co.in} and {@code paypa1.com}
 * are understood correctly.
 *
 * <p>The brand list is small and curated on purpose: brands people in India are phished with. A lookalike is a
 * homoglyph or one-edit typo of a brand's name on a domain the brand doesn't own. Signals never carry the URL.
 */
@Component
public class UrlShapeSignals {

    /** Brand name → the registrable domains it really owns. */
    static final Map<String, Set<String>> BRANDS = Map.ofEntries(
            Map.entry("paypal", Set.of("paypal.com", "paypal.me")),
            Map.entry("google", Set.of("google.com", "google.co.in", "goo.gl", "youtube.com", "gmail.com")),
            Map.entry("microsoft", Set.of("microsoft.com", "live.com", "office.com", "outlook.com", "microsoftonline.com")),
            Map.entry("apple", Set.of("apple.com", "icloud.com")),
            Map.entry("amazon", Set.of("amazon.com", "amazon.in", "amazonaws.com")),
            Map.entry("facebook", Set.of("facebook.com", "fb.com", "meta.com")),
            Map.entry("instagram", Set.of("instagram.com")),
            Map.entry("whatsapp", Set.of("whatsapp.com", "wa.me")),
            Map.entry("netflix", Set.of("netflix.com")),
            Map.entry("github", Set.of("github.com")),
            Map.entry("linkedin", Set.of("linkedin.com")),
            Map.entry("sbi", Set.of("onlinesbi.sbi", "sbi.co.in", "sbi.bank.in")),
            Map.entry("hdfcbank", Set.of("hdfcbank.com")),
            Map.entry("icicibank", Set.of("icicibank.com")),
            Map.entry("paytm", Set.of("paytm.com")),
            Map.entry("phonepe", Set.of("phonepe.com")),
            // Added 9 Dec from the evaluation's dev split (never test): what the phishing feeds imitate beyond India
            Map.entry("ledger", Set.of("ledger.com")),
            Map.entry("trezor", Set.of("trezor.io")),
            Map.entry("metamask", Set.of("metamask.io")),
            Map.entry("coinbase", Set.of("coinbase.com")),
            Map.entry("binance", Set.of("binance.com")),
            Map.entry("kucoin", Set.of("kucoin.com")),
            Map.entry("opensea", Set.of("opensea.io")),
            Map.entry("santander", Set.of("santander.com", "santander.co.uk", "santander.com.br", "santander.es")),
            Map.entry("vodafone", Set.of("vodafone.com", "vodafone.co.uk", "vodafone.de", "vodafone.es")),
            Map.entry("onedrive", Set.of("onedrive.com", "live.com", "microsoft.com")),
            Map.entry("dropbox", Set.of("dropbox.com")),
            Map.entry("docusign", Set.of("docusign.com", "docusign.net")),
            Map.entry("spotify", Set.of("spotify.com")),
            Map.entry("roblox", Set.of("roblox.com")),
            Map.entry("dhl", Set.of("dhl.com", "dhl.de")),
            Map.entry("flipkart", Set.of("flipkart.com")),
            Map.entry("airtel", Set.of("airtel.in", "airtel.com")),
            Map.entry("axisbank", Set.of("axisbank.com")),
            Map.entry("kotak", Set.of("kotak.com")),
            Map.entry("irctc", Set.of("irctc.co.in")));

    /** Brands one edit from an ordinary word, matched only exactly or by look-alike characters: binance → finance. */
    static final Set<String> NO_TYPO_MATCH = Set.of("binance");

    /** Typo matching only for names this long: "apple" is one edit from "apply", "paypal" isn't one edit from a word. */
    static final int MIN_LENGTH_FOR_TYPO_MATCH = 6;

    static final Set<String> SHORTENERS = Set.of("bit.ly", "tinyurl.com", "t.co", "goo.gl", "ow.ly", "is.gd",
            "buff.ly", "cutt.ly", "rebrand.ly", "tiny.cc", "shorturl.at", "rb.gy", "s.id", "t.ly");

    static final Set<String> CREDENTIAL_WORDS = Set.of("login", "signin", "logon", "verify", "verification", "secure",
            "account", "accounts", "update", "wallet", "kyc", "password", "banking", "otp", "unlock", "suspended",
            "confirm", "recover");

    static final int DEEP_SUBDOMAIN_LABELS = 4;

    /** Characters that render like Latin letters: digits people swap in, and Cyrillic/Greek homoglyphs. */
    private static final Map<Character, Character> CONFUSABLES = confusables();

    private static final Pattern AUTHORITY = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*://([^/?#]*)([^?#]*)");

    public List<UrlSignal> of(String url) {
        Matcher m = AUTHORITY.matcher(url == null ? "" : url.strip());
        if (!m.find()) {
            return List.of();
        }
        String authority = m.group(1);
        String path = m.group(2);
        List<UrlSignal> signals = new ArrayList<>();

        int at = authority.lastIndexOf('@');
        if (at >= 0) {
            // http://paypal.com@evil.example/ goes to evil.example: the part before @ is only a "username"
            signals.add(signal("USERINFO_IN_URL", Strength.STRONG, Map.of()));
        }
        String host = hostOf(authority.substring(at + 1));
        if (host.isEmpty()) {
            return signals;
        }
        if (isIpLiteral(host)) {
            signals.add(signal("IP_LITERAL_HOST", Strength.STRONG, Map.of()));
            return signals;
        }
        String ascii;
        try {
            ascii = IDN.toASCII(host, IDN.ALLOW_UNASSIGNED).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException invalid) {
            return signals;
        }
        if (!InternetDomainName.isValid(ascii)) {
            return signals;
        }
        InternetDomainName domain = InternetDomainName.from(ascii);
        if (!domain.isUnderPublicSuffix()) {
            return signals; // e.g. localhost: nothing to compare with brands
        }
        String registrable = domain.topPrivateDomain().toString();
        List<String> labels = Arrays.asList(ascii.split("\\."));
        int registrableLabels = registrable.split("\\.").length;
        List<String> subdomains = labels.subList(0, labels.size() - registrableLabels);
        String nameLabel = unicode(registrable.split("\\.")[0]);

        scriptSignals(labels, signals);
        boolean official = BRANDS.values().stream().anyMatch(owned -> owned.contains(registrable));
        if (!official) {
            brandSignals(nameLabel, subdomains, signals);
            credentialWords(subdomains, nameLabel, path, signals);
        }
        if (subdomains.size() >= DEEP_SUBDOMAIN_LABELS) {
            signals.add(signal("DEEP_SUBDOMAINS", Strength.WEAK, Map.of("depth", subdomains.size())));
        }
        if (SHORTENERS.contains(registrable)) {
            // The real destination is behind a second hop, which its owner can change at any time
            signals.add(signal("SHORTENER_DESTINATION", Strength.WEAK, Map.of()));
        }
        return List.copyOf(signals);
    }

    /** The site a URL belongs to: the part of its host that someone registered, e.g. example.co.in. Empty if it has none. */
    public static String site(String url) {
        Matcher m = AUTHORITY.matcher(url == null ? "" : url.strip());
        if (!m.find()) {
            return "";
        }
        String host = hostOf(m.group(1).substring(m.group(1).lastIndexOf('@') + 1));
        try {
            InternetDomainName domain = InternetDomainName.from(IDN.toASCII(host, IDN.ALLOW_UNASSIGNED).toLowerCase(Locale.ROOT));
            return domain.isUnderPublicSuffix() ? domain.topPrivateDomain().toString() : domain.toString();
        } catch (IllegalArgumentException noDomain) {
            return host; // an IP address
        }
    }

    // ─── individual checks ───

    private static void scriptSignals(List<String> labels, List<UrlSignal> signals) {
        boolean punycode = false;
        for (String label : labels) {
            if (!label.startsWith("xn--")) {
                continue;
            }
            punycode = true;
            Set<Character.UnicodeScript> scripts = EnumSet.noneOf(Character.UnicodeScript.class);
            unicode(label).codePoints().filter(Character::isLetter).mapToObj(Character.UnicodeScript::of)
                    .filter(s -> s != Character.UnicodeScript.COMMON && s != Character.UnicodeScript.INHERITED)
                    .forEach(scripts::add);
            if (!plausibleMix(scripts)) {
                // Latin letters mixed with Cyrillic or Greek ones: the classic homograph attack
                signals.add(signal("MIXED_SCRIPT_HOST", Strength.STRONG, Map.of("scripts", scripts.size())));
                return;
            }
        }
        if (punycode) {
            // A whole-script IDN (a Hindi or Tamil domain, say) is legitimate, so on its own this is weak
            signals.add(signal("PUNYCODE_HOST", Strength.WEAK, Map.of()));
        }
    }

    /** The script sets a language writes normally: Japanese, Chinese and Korean mix several (UTS #39, section 5.1). */
    private static final List<Set<Character.UnicodeScript>> WRITTEN_TOGETHER = List.of(
            EnumSet.of(Character.UnicodeScript.LATIN, Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA,
                    Character.UnicodeScript.KATAKANA),
            EnumSet.of(Character.UnicodeScript.LATIN, Character.UnicodeScript.HAN, Character.UnicodeScript.BOPOMOFO),
            EnumSet.of(Character.UnicodeScript.LATIN, Character.UnicodeScript.HAN, Character.UnicodeScript.HANGUL));

    /**
     * Unicode's "moderately restrictive" profile (UTS #39), the one browsers use to decide whether to show a domain in
     * its own script: one script; a set a language writes together (Japanese kanji with kana, say); or Latin plus one
     * other script, except Cyrillic and Greek, whose letters can pass for Latin ones. A Japanese domain mixing katakana
     * and kanji was a false alarm in the evaluation; Latin with Cyrillic stays one.
     */
    static boolean plausibleMix(Set<Character.UnicodeScript> scripts) {
        if (scripts.size() <= 1 || WRITTEN_TOGETHER.stream().anyMatch(set -> set.containsAll(scripts))) {
            return true;
        }
        return scripts.size() == 2 && scripts.contains(Character.UnicodeScript.LATIN)
                && !scripts.contains(Character.UnicodeScript.CYRILLIC) && !scripts.contains(Character.UnicodeScript.GREEK);
    }

    private static void brandSignals(String nameLabel, List<String> subdomains, List<UrlSignal> signals) {
        Set<String> lookalike = new LinkedHashSet<>();
        Set<String> verbatim = new LinkedHashSet<>();
        Set<String> inSubdomain = new LinkedHashSet<>();
        List<String> tokens = Arrays.asList(nameLabel.split("-"));
        String joined = nameLabel.replace("-", "");
        for (String brand : BRANDS.keySet()) {
            for (String token : tokens) {
                if (token.equals(brand)) {
                    verbatim.add(brand);
                } else if (imitates(token, brand)) {
                    lookalike.add(brand);
                }
            }
            if (tokens.size() > 1 && joined.equals(brand)) {
                lookalike.add(brand); // pay-pal.com
            }
            for (String label : subdomains) {
                for (String token : unicode(label).split("-")) {
                    if (token.equals(brand) || skeleton(token).equals(brand)) {
                        inSubdomain.add(brand); // paypal.com.account-check.example
                    }
                }
            }
        }
        if (!lookalike.isEmpty()) {
            signals.add(signal("BRAND_LOOKALIKE", Strength.STRONG, Map.of("brands", List.copyOf(lookalike))));
        }
        if (!inSubdomain.isEmpty()) {
            signals.add(signal("BRAND_IN_SUBDOMAIN", Strength.STRONG, Map.of("brands", List.copyOf(inSubdomain))));
        }
        verbatim.removeAll(lookalike);
        if (!verbatim.isEmpty()) {
            // paypal-help.example: often phishing, but also fan sites and blogs, so weak on its own
            signals.add(signal("BRAND_IN_UNRELATED_DOMAIN", Strength.WEAK, Map.of("brands", List.copyOf(verbatim))));
        }
    }

    /** A homoglyph spelling of the brand, or (for long names) a one-edit typo of it. */
    static boolean imitates(String token, String brand) {
        String skeleton = skeleton(token);
        if (skeleton.equals(brand)) {
            return true;
        }
        return brand.length() >= MIN_LENGTH_FOR_TYPO_MATCH && !NO_TYPO_MATCH.contains(brand)
                && editDistanceAtMostOne(skeleton, brand);
    }

    private static void credentialWords(List<String> subdomains, String nameLabel, String path, List<UrlSignal> signals) {
        Set<String> found = new LinkedHashSet<>();
        List<String> words = new ArrayList<>();
        subdomains.forEach(label -> words.addAll(Arrays.asList(label.split("-"))));
        words.addAll(Arrays.asList(nameLabel.split("-")));
        words.addAll(Arrays.asList(path.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")));
        for (String word : words) {
            if (CREDENTIAL_WORDS.contains(word) && found.size() < 5) {
                found.add(word);
            }
        }
        if (!found.isEmpty()) {
            signals.add(signal("CREDENTIAL_WORDS", Strength.WEAK, Map.of("words", List.copyOf(found))));
        }
    }

    // ─── helpers ───

    private static String hostOf(String hostAndPort) {
        if (hostAndPort.startsWith("[")) {
            int end = hostAndPort.indexOf(']');
            return end > 0 ? hostAndPort.substring(0, end + 1) : hostAndPort;
        }
        int colon = hostAndPort.indexOf(':');
        String host = colon >= 0 ? hostAndPort.substring(0, colon) : hostAndPort;
        return host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
    }

    /** Dotted IPv4, bracketed IPv6, and the integer or hex forms browsers also accept (http://3232235777/). */
    static boolean isIpLiteral(String host) {
        if (host.startsWith("[")) {
            return true;
        }
        String lower = host.toLowerCase(Locale.ROOT);
        return InetAddresses.isInetAddress(lower) || lower.matches("\\d+") || lower.matches("0x[0-9a-f]+")
                || lower.matches("(0x[0-9a-f]+|\\d+)(\\.(0x[0-9a-f]+|\\d+)){1,3}");
    }

    private static String unicode(String label) {
        try {
            return IDN.toUnicode(label, IDN.ALLOW_UNASSIGNED).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return label;
        }
    }

    static String skeleton(String token) {
        StringBuilder out = new StringBuilder(token.length());
        for (char c : token.toLowerCase(Locale.ROOT).toCharArray()) {
            out.append(CONFUSABLES.getOrDefault(c, c));
        }
        return out.toString().replace("rn", "m").replace("vv", "w");
    }

    /** Optimal string alignment distance ≤ 1: one insertion, deletion, substitution or adjacent swap. */
    static boolean editDistanceAtMostOne(String a, String b) {
        if (a.equals(b) || Math.abs(a.length() - b.length()) > 1) {
            return a.equals(b);
        }
        int i = 0;
        while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        if (a.length() == b.length()) {
            String restA = a.substring(i + 1);
            String restB = b.substring(i + 1);
            boolean swap = i + 1 < a.length() && a.charAt(i) == b.charAt(i + 1) && a.charAt(i + 1) == b.charAt(i)
                    && a.substring(i + 2).equals(b.substring(i + 2));
            return restA.equals(restB) || swap;
        }
        return a.length() > b.length() ? a.substring(i + 1).equals(b.substring(i)) : b.substring(i + 1).equals(a.substring(i));
    }

    private static UrlSignal signal(String code, Strength strength, Map<String, Object> facts) {
        return new UrlSignal(code, strength, new LinkedHashMap<>(facts));
    }

    private static Map<Character, Character> confusables() {
        Map<Character, Character> map = new LinkedHashMap<>();
        String[][] pairs = {
                {"0", "o"}, {"1", "l"}, {"3", "e"}, {"4", "a"}, {"5", "s"}, {"7", "t"}, {"!", "i"},
                // Cyrillic
                {"а", "a"}, {"е", "e"}, {"о", "o"}, {"р", "p"}, {"с", "c"}, {"у", "y"}, {"х", "x"}, {"і", "i"},
                {"ј", "j"}, {"ѕ", "s"}, {"ԁ", "d"}, {"ӏ", "l"}, {"һ", "h"}, {"ո", "n"},
                // Greek
                {"ο", "o"}, {"α", "a"}, {"ι", "i"}, {"κ", "k"}, {"ν", "v"}, {"τ", "t"}, {"ρ", "p"},
                // Latin lookalikes
                {"ɡ", "g"}, {"ı", "i"}, {"ł", "l"}};
        for (String[] pair : pairs) {
            map.put(pair[0].charAt(0), pair[1].charAt(0));
        }
        return Map.copyOf(map);
    }
}
