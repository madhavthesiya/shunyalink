package com.shunyalink.auth;

import org.springframework.web.util.HtmlUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * One email's content, written once and rendered twice: as HTML in the site's colours, and as plain text for clients that
 * don't show HTML (and for spam filters, which trust a message with both more). Every value is escaped in the HTML, because
 * names and addresses come from users.
 *
 * <p>The HTML is what email clients understand: tables for layout, styles inline, no images (many clients hide them until
 * asked), no scripts and no web fonts. Colours are the site's (docs/ui/design-system.md): deep green for the band, orange for
 * the one action, as on the site.
 */
final class MailContent {

    static final String DEEP = "#0d3b2e";
    static final String DEEP_INK = "#f3f8f4";
    static final String INK = "#10211b";
    static final String INK_SOFT = "#51635b";
    static final String WASH = "#edf2ee";
    static final String SIGNAL = "#d63a08";
    static final String BLOCKED_INK = "#b02c04";
    static final String BLOCKED_WASH = "#ffe8de";
    private static final String FONT = "'Segoe UI',Roboto,'Helvetica Neue',Arial,sans-serif";

    /** A part of the message body, in the order it was added. */
    private sealed interface Part permits Paragraph, Action, Items, Note {
    }

    private record Paragraph(String text) implements Part {
    }

    private record Action(String label, String url) implements Part {
    }

    /** A boxed list. {@code alarm}: in the blocked colours, for links that were blocked. */
    private record Items(List<String> items, boolean alarm) implements Part {
    }

    private record Note(String text) implements Part {
    }

    private final String subject;
    private final String preview;
    private final String heading;
    private final List<Part> parts = new ArrayList<>();
    private String footer = "";
    private String footerLinkLabel;
    private String footerLinkUrl;

    /**
     * @param preview what an inbox shows after the subject, before the email is opened
     */
    MailContent(String subject, String preview, String heading) {
        this.subject = subject;
        this.preview = preview;
        this.heading = heading;
    }

    String subject() {
        return subject;
    }

    MailContent paragraph(String text) {
        parts.add(new Paragraph(text));
        return this;
    }

    /** The email's one main action, as a button. Its address is also written out below it, for clients that drop buttons. */
    MailContent action(String label, String url) {
        parts.add(new Action(label, url));
        return this;
    }

    MailContent items(List<String> items) {
        parts.add(new Items(List.copyOf(items), false));
        return this;
    }

    MailContent alarmItems(List<String> items) {
        parts.add(new Items(List.copyOf(items), true));
        return this;
    }

    /** Small print in the body, such as how long a link works. */
    MailContent note(String text) {
        parts.add(new Note(text));
        return this;
    }

    /** Why the reader got this email, with an optional link (such as how to stop these emails). */
    MailContent footer(String text, String linkLabel, String linkUrl) {
        this.footer = text;
        this.footerLinkLabel = linkLabel;
        this.footerLinkUrl = linkUrl;
        return this;
    }

    // ─── plain text ───

    String text() {
        StringBuilder out = new StringBuilder(heading).append("\n\n");
        for (Part part : parts) {
            switch (part) {
                case Paragraph p -> out.append(p.text()).append("\n\n");
                case Action a -> out.append(a.label()).append(":\n").append(a.url()).append("\n\n");
                case Items i -> {
                    i.items().forEach(item -> out.append("  ").append(item).append('\n'));
                    out.append('\n');
                }
                case Note n -> out.append(n.text()).append("\n\n");
            }
        }
        out.append("--\n").append(footer);
        if (footerLinkUrl != null) {
            out.append("\n").append(footerLinkLabel).append(": ").append(footerLinkUrl);
        }
        return out.append('\n').toString();
    }

    // ─── HTML ───

    String html() {
        StringBuilder body = new StringBuilder();
        for (Part part : parts) {
            switch (part) {
                case Paragraph p -> body.append(p("margin:0 0 16px", esc(p.text())));
                case Action a -> body.append(button(a.label(), a.url()));
                case Items i -> body.append(items(i));
                case Note n -> body.append(p("margin:0 0 16px;font-size:14px;color:" + INK_SOFT, esc(n.text())));
            }
        }
        String footerHtml = esc(footer) + (footerLinkUrl == null ? ""
                : " <a href=\"" + esc(footerLinkUrl) + "\" style=\"color:" + INK_SOFT + ";text-decoration:underline\">"
                + esc(footerLinkLabel) + "</a>");
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width,initial-scale=1">
                <meta name="color-scheme" content="light">
                <meta name="supported-color-schemes" content="light">
                <title>%s</title>
                </head>
                <body style="margin:0;padding:0;background:%s">
                <div style="display:none;max-height:0;overflow:hidden;opacity:0">%s</div>
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" border="0" style="background:%s">
                <tr><td align="center" style="padding:32px 16px">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" border="0" style="max-width:560px">
                <tr><td style="background:%s;border-radius:12px 12px 0 0;padding:20px 32px;font-family:%s;font-size:20px;font-weight:700;line-height:1;color:%s">ShunyaLink</td></tr>
                <tr><td style="background:#ffffff;border-radius:0 0 12px 12px;padding:32px;font-family:%s;font-size:16px;line-height:1.55;color:%s">
                <h1 style="margin:0 0 16px;font-size:24px;line-height:1.25;font-weight:700;color:%s">%s</h1>
                %s</td></tr>
                <tr><td style="padding:20px 32px 0;font-family:%s;font-size:13px;line-height:1.5;color:%s">%s</td></tr>
                </table>
                </td></tr>
                </table>
                </body>
                </html>
                """.formatted(esc(subject), WASH, esc(preview), WASH, DEEP, FONT, DEEP_INK, FONT, INK, INK, esc(heading),
                body, FONT, INK_SOFT, footerHtml);
    }

    private static String p(String style, String html) {
        return "<p style=\"" + style + "\">" + html + "</p>\n";
    }

    /** A button made of a table cell, which every client draws, Outlook included. Then the address, for any that doesn't. */
    private static String button(String label, String url) {
        String href = esc(url);
        return "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"margin:8px 0 20px\"><tr>"
                + "<td style=\"background:" + SIGNAL + ";border-radius:8px\">"
                + "<a href=\"" + href + "\" style=\"display:inline-block;padding:13px 22px;font-family:" + FONT
                + ";font-size:16px;font-weight:700;line-height:1;color:#ffffff;text-decoration:none\">" + esc(label) + "</a>"
                + "</td></tr></table>\n"
                + p("margin:0 0 16px;font-size:13px;color:" + INK_SOFT,
                "If the button doesn't work, copy this address into your browser:<br>"
                        + "<a href=\"" + href + "\" style=\"color:" + INK_SOFT + ";word-break:break-all\">" + href + "</a>");
    }

    private static String items(Items list) {
        String background = list.alarm() ? BLOCKED_WASH : WASH;
        // Blocked addresses: bold, and broken anywhere, since an address has no spaces. Sentences: plain, broken between words.
        String look = list.alarm() ? "font-weight:600;color:" + BLOCKED_INK + ";word-break:break-all"
                : "font-weight:400;color:" + INK;
        StringBuilder rows = new StringBuilder();
        for (String item : list.items()) {
            rows.append("<tr><td style=\"padding:4px 0;font-family:").append(FONT).append(";font-size:16px;line-height:1.5;")
                    .append(look).append("\">").append(esc(item)).append("</td></tr>");
        }
        return "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"margin:0 0 16px\">"
                + "<tr><td style=\"background:" + background + ";border-radius:8px;padding:12px 16px\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\">" + rows
                + "</table></td></tr></table>\n";
    }

    private static String esc(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value, "UTF-8");
    }
}
