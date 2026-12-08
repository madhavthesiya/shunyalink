# ADR 0056: Email goes out through Resend's HTTP API, because Render's free plan blocks SMTP

- **Status:** Accepted (8 Dec 2026)
- **Code:** `MailTransport`, `ResendMail`, `SmtpMail`, `MailConfig`, `EmailService`, `Upstreams` (`resend`),
  `application.properties` (`app.mail.*`); tests `ResendMailTest`, `EmailServiceTest`
- **Plan:** PR 13

## Context

Every email ShunyaLink sends (verify your address, reset your password, welcome, a link was blocked) went over Gmail
SMTP on port 587. That worked on Azure. Since September 2025, Render's free plan blocks outgoing traffic on the SMTP
ports 25, 465 and 587, and suggests an email provider's HTTP API instead. The backend moved to Render in December
(ADR 0045), so from then on every email most likely failed:

- a person who signs up with a password can't verify their address, so they can't make links (`requireVerifiedEmail`);
- nobody can reset a forgotten password;
- an owner whose link was blocked isn't told. The notice is tried again every 15 minutes, so it isn't lost, only late.

Google sign-ups were not affected: Google has already checked their address.

## Options

| Question | Options | Chosen |
|---|---|---|
| How to get mail out | a paid Render plan (SMTP open); an SMTP relay on another port (2525); an email provider's HTTP API | **an HTTP API**: port 443, free, and a provider can sign mail for our own domain |
| Which provider | Resend; Brevo; Mailgun; SendGrid | **Resend**: a free tier that covers us (3,000 a month, 100 a day, at the time of writing), one JSON request per email, DKIM for `madhavv.me` |
| Through what client | Resend's Java SDK; our own `RestClient` | **our `Upstream`**: the same timeouts, circuit breaker and metrics as every other outside service, and one dependency fewer |
| What happens to SMTP | delete it; keep it for local runs | **keep it**: without `RESEND_API_KEY`, mail goes over SMTP, which works from a laptop with a Gmail app password |

## Decision

1. `EmailService` builds the email (ADR 0053) and hands it to a `MailTransport`. `MailConfig` picks the transport at
   startup: `ResendMail` when `RESEND_API_KEY` is set, `SmtpMail` otherwise, with a warning in the log saying SMTP is
   blocked on Render.
2. `ResendMail` sends `POST https://api.resend.com/emails` with the key as a bearer token and
   `{from, to, subject, html, text}`. It is an `Upstream`: 2 s to connect, 10 s to answer (what SMTP had), and the
   shared breaker rules (only no answer, a 5xx or a 429 count against Resend).
3. The sender is `app.mail.from` (`MAIL_FROM`, default `no-reply@madhavv.me`), shown as "ShunyaLink". Resend sends
   only from a domain verified with DNS records, so `madhavv.me` must be verified in Resend's dashboard first.
4. Any failure is a `MailSendException`, so the blocked-link notice still sees a failure and tries again later. Its
   message keeps Resend's reason ("The madhavv.me domain is not verified") with every email address blanked out,
   because the exception is logged.
5. No retries inside the call, as for every upstream (ADR 0023). The welcome and verification emails are sent once;
   a person who didn't get the verification email can send it again from the dashboard.

## Consequences

- Email works on Render's free plan, and it is signed (DKIM) for `madhavv.me`, so it is less likely to land in spam
  than Gmail mail claiming to be from a project.
- The owner has to do three things once, outside the code: make a Resend account, verify `madhavv.me` with the DNS
  records Resend gives, and put `RESEND_API_KEY` in Render's settings (steps in
  [docs/operations/render.md](../operations/render.md)). Until then the server starts and logs the SMTP warning.
- A second outside service holds a secret. A leaked key can send email as `madhavv.me`: give it "Sending access"
  only, for that one domain.
- The domain now matters for email too. If `madhavv.me` lapsed, verification and password-reset emails would stop.
- A reply lost on the way back (Resend sent it, but we timed out) means the blocked-link notice goes out twice, 15
  minutes apart. Resend's `Idempotency-Key` header would prevent that; it isn't worth the plumbing at this volume.
- People who signed up with a password while email was down are still unverified. Once Resend works, the dashboard
  banner's "Send it again" button reaches them.
