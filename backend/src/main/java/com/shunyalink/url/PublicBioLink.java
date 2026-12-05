package com.shunyalink.url;

import com.shunyalink.safety.SecurityState;

import java.net.URI;
import java.time.Instant;
import java.util.Locale;

/**
 * A link as a public bio page shows it: an allowlist, not the owner's full stats.
 *
 * @param site      the destination's host ({@code github.com}), so a visitor sees where a link goes before opening it.
 *                  Never the path or query, which can carry tokens, and nothing for a password-protected link: its
 *                  destination stays behind the password (ADR 0047). Opening the link reveals the same host anyway.
 * @param checkedAt when LinkGuard last looked at it, only if that look found it fine; null otherwise
 */
public record PublicBioLink(String shortId, String title, String category, String site, Instant checkedAt) {

    public static PublicBioLink of(UrlEntity link) {
        boolean fine = link.getSecurityState() == SecurityState.ALLOWED;
        return new PublicBioLink(link.getShortId(), link.getTitle(), link.getCategory(),
                link.getPassword() == null ? siteOf(link.getLongUrl()) : null, fine ? link.getLastAssessedAt() : null);
    }

    static String siteOf(String destination) {
        try {
            String host = URI.create(destination).getHost();
            if (host == null || host.isBlank()) {
                return null;
            }
            host = host.toLowerCase(Locale.ROOT);
            return host.startsWith("www.") ? host.substring(4) : host;
        } catch (IllegalArgumentException notAUri) {
            return null;
        }
    }
}
