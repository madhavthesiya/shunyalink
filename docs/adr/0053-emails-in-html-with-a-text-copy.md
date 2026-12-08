# ADR 0053: Emails are HTML in the site's colours, with a plain-text copy, built in Java

- **Status:** Accepted (8 Dec 2026)
- **Code:** `backend/.../auth/MailContent.java`, `EmailService.java`, `EmailServiceTest.java`
- **Design:** the owner asked for the sign-up, sign-in and other emails to match the site instead of being plain text.

## Context

ShunyaLink sends five emails: verify your address, reset your password, welcome (two versions: email or Google sign-up), and
"we blocked your links". All five were `SimpleMailMessage`s: plain text from a bare Gmail address, with subjects like
"ShunyaLink - Verify your email", a long raw link, and a welcome text that still promised "Gemini-powered" features the
site no longer leads with. They were the only part of the product that looked unfinished, and they reach people at the
moments that decide whether they trust it: signing up, losing a password, hearing that a link was blocked.

Email HTML is not web HTML. Gmail strips `<style>` in some views, Outlook draws with Word's engine, and many clients hide
images until asked. What survives everywhere is tables for layout, inline styles and no images.

## Options

| Option | For | Against |
|---|---|---|
| Keep plain text | Nothing to build; always renders | Looks unfinished; a raw 100-character link is the main action |
| Thymeleaf templates (`.html` files) | Templates readable as HTML; Spring support | A new dependency and a second language for five short emails; the plain-text copy would be a second set of templates that drifts from the first |
| MJML, compiled to HTML at build time | Best cross-client output | A Node build step in the Java build, for five emails |
| **A small builder in Java that writes each email once and renders it twice: HTML and text** | One source for both versions; no dependency; values escaped in one place; testable with plain unit tests | The HTML lives in Java strings; a designer can't edit it as a file |

## Decision

1. **Each email is written once** as a list of parts (paragraphs, one action, a boxed list, small print, a footer saying why
   the reader got it). `MailContent` renders that list as HTML and as plain text, so the two can't say different things.
2. **Both go in one multipart message** (`multipart/alternative`), from "ShunyaLink" rather than a bare address. Clients that
   don't show HTML show the text, and spam filters trust a message with both more than an HTML-only one.
3. **The HTML is what every client draws:** tables, inline styles, no images, no scripts, no web fonts. The site's colours
   carry the brand: a deep green band with the name, a white card, one orange button. The button is a table cell, which
   Outlook draws too, and its address is written out under it for any client that drops it.
4. **Every value is escaped** (`HtmlUtils.htmlEscape`): names come from users. A test sends a name with `<script>` in it.
5. **The blocked-link email still names links by their short address only.** The destination is the dangerous part, and a
   page title may have come from that page.
6. **The words were rewritten**, not only restyled: subjects say what the email is ("Verify your email for ShunyaLink"), the
   main action is a button with a verb, and each email says how long its link works and what to do if it wasn't you. The
   welcome email describes the product as it is now.

## Consequences

- A new email is a dozen lines of builder calls, and gets the layout, escaping and text copy for free.
- Changing the look means editing Java and checking a render; there is no template file to hand to a designer. With five
  emails that is cheaper than a template engine; past a dozen, or with a designer, Thymeleaf or MJML would be worth it.
- Sending still goes through Gmail SMTP. Moving to a sending service (better delivery, bounces, a sending domain) is a
  separate owner decision; the messages built here would not change.
