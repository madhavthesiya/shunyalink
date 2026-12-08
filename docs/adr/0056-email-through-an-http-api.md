# ADR 0056: Email can go out through Resend's HTTP API, because Render's free plan says it blocks SMTP

- **Status:** Accepted (8 Dec 2026); context corrected twice the same day (see "What we measured")
- **Code:** `MailTransport`, `ResendMail`, `SmtpMail`, `MailConfig`, `EmailService`, `Upstreams` (`resend`),
  `application.properties` (`app.mail.*`); tests `ResendMailTest`, `EmailServiceTest`
- **Plan:** PR 13

## Context

Every email ShunyaLink sends (verify your address, reset your password, welcome, a link was blocked) goes over Gmail
SMTP on port 587, from `noreply.shunyalink@gmail.com`. Render's documentation says free web services can't send on
ports 25, 465 or 587 (changelog of 16 Sept 2025, live in every region by 26 Sept), and suggests an email provider's
HTTP API instead. The backend moved to Render's free plan in December (ADR 0045).

If that block applied to us, a person who signed up with a password couldn't verify their address, and so couldn't make
links (`requireVerifiedEmail`). Nobody could reset a forgotten password, and an owner whose link was blocked would be
told late or never.

### What we measured

I first wrote this ADR assuming the block applied, and that email had most likely been failing since the move. That was
an inference from the docs, not a measurement. The same day, the owner signed up on the live site, and the verification
email arrived within seconds, sent over Gmail SMTP from the Render service (`sl.madhavv.me` → `shunyalink-backend.onrender.com`).
I then wrote that SMTP works from our service. An hour later, after a redeploy, a welcome email failed at 14:17 UTC:
`Couldn't connect to host, port: smtp.gmail.com, 587; timeout 10000 ... Connect timed out`. That is the block. So the
block isn't applied the same way to every machine Render runs us on (a redeploy can land on another), and SMTP can't
be relied on. Both measurements were real; the second one is the one that decides.

The lesson I took twice in one day: one observation is a sample, not a property of the system.

Switched the same evening: `madhavv.me` verified in Resend (region Tokyo; DKIM, two CNAMEs for SPF and bounces, and
DMARC `p=none`, no MX), `RESEND_API_KEY` set in Render, and a password-reset email arrived from
`no-reply@madhavv.me`. The privacy page now names Resend instead of Gmail.

## Options

| Question | Options | Chosen |
|---|---|---|
| What to do about the documented block | nothing until it bites; a paid Render plan (SMTP open); an SMTP relay on another port (2525); an email provider's HTTP API, ready to switch on | **an HTTP API, ready to switch on**: port 443, free, and a provider can sign mail for our own domain |
| Which provider | Resend; Brevo; Mailgun; SendGrid | **Resend**: a free tier that covers us (3,000 a month, 100 a day, at the time of writing), one JSON request per email, DKIM for `madhavv.me` |
| Through what client | Resend's Java SDK; our own `RestClient` | **our `Upstream`**: the same timeouts, circuit breaker and metrics as every other outside service, and one dependency fewer |
| What happens to SMTP | delete it; keep it | **keep it**: it is what production uses until the key is set, and it works from a laptop with a Gmail app password |

## Decision

1. `EmailService` builds the email (ADR 0053) and hands it to a `MailTransport`. `MailConfig` picks the transport at
   startup: `ResendMail` when `RESEND_API_KEY` is set, `SmtpMail` otherwise. With SMTP it logs a warning that
   Render's free plan says it blocks SMTP, so a sudden email failure points straight here.
2. `ResendMail` sends `POST https://api.resend.com/emails` with the key as a bearer token and
   `{from, to, subject, html, text}`. It is an `Upstream`: 2 s to connect, 10 s to answer (what SMTP had), and the
   shared breaker rules (only no answer, a 5xx or a 429 count against Resend).
3. The sender is `app.mail.from` (`MAIL_FROM`, default `no-reply@madhavv.me`), shown as "ShunyaLink". Resend sends
   only from a domain verified with DNS records, so `madhavv.me` must be verified in Resend's dashboard first. Gmail
   SMTP sends from `MAIL_USERNAME` whatever this says.
4. Any failure is a `MailSendException`, so the blocked-link notice still sees a failure and tries again later. Its
   message keeps Resend's reason ("The madhavv.me domain is not verified") with every email address blanked out,
   because the exception is logged.
5. No retries inside the call, as for every upstream (ADR 0023). The welcome and verification emails are sent once;
   a person who didn't get the verification email can send it again from the dashboard.

## Consequences

- Until the owner sets `RESEND_API_KEY`, production sends over Gmail SMTP, which fails on at least some Render machines.
- Switching takes three steps, once, outside the code: make a Resend account, verify `madhavv.me` with the DNS
  records Resend gives, and put `RESEND_API_KEY` in Render's settings (steps in
  [docs/operations/render.md](../operations/render.md)). The owner first decided to stay on Gmail, and
  changed that the same day once the timeout above showed up: switch to Resend. Switching back is deleting the key.
- Once switched, mail is signed (DKIM) for `madhavv.me`, so it is less likely to land in spam than Gmail mail claiming
  to be from a project.
- A second outside service holds a secret. A leaked key can send email as `madhavv.me`: give it "Sending access"
  only, for that one domain.
- With Resend, the domain matters for email too. If `madhavv.me` lapsed, verification and password-reset emails would
  stop.
- A reply lost on the way back (Resend sent it, but we timed out) means the blocked-link notice goes out twice, 15
  minutes apart. Resend's `Idempotency-Key` header would prevent that; it isn't worth the plumbing at this volume.
