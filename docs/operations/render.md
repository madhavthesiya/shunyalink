# Moving the backend to Render (owner steps)

Why and how it works: ADR 0045. This page is the order to do it in. Nothing is deployed until step 5, and Azure is deleted only in
step 8, so every step before that can be undone.

## 1. Get an image

Merge any backend change to `main` (or this one). CI builds, scans and publishes the image even while production is paused.
Check that **Actions → CI → Deploy backend** shows an image `ghcr.io/madhavthesiya/shunyalink-backend:<commit>` in its summary.
The package appears at github.com/madhavthesiya?tab=packages and is **public** (ADR 0045, amendment): it holds no secrets, so
Render pulls it without a token. Leave its visibility as it is.

## 2. Collect the settings

The Azure app was deleted with its settings (ADR 0051), so each value comes from its own service. Put every value in a password
manager, not a file: the hosting platform must never be the only copy.

| Setting | Where |
|---|---|
| `SPRING_DATASOURCE_URL`, `DB_USERNAME`, `DB_PASSWORD` | Supabase → Project Settings → Database (reset the password there if it's unknown) |
| `DB_POOL_SIZE` | optional, default 4: connections per instance. A deploy briefly runs two instances, so keep two pools under Supabase's client limit (15 on the free plan). See [ADR 0062](../adr/0062-a-pool-sized-for-one-instance.md) |
| `SPRING_DATA_REDIS_URL` | Upstash console (a new free database is fine: Redis holds only the cache and recent click details) |
| `CLOUDINARY_URL` | Cloudinary → API Keys |
| `GEMINI_API_KEY`, `GROQ_API_KEY`, `SAFE_BROWSING_API_KEY` | Google AI Studio, console.groq.com, Google Cloud → Credentials |
| `RESEND_API_KEY` | Resend → API Keys, after the domain is verified (see [Email](#email-resend) below). Needed: without it, email goes over Gmail SMTP with `MAIL_USERNAME` and `MAIL_PASSWORD`, which Render's free plan blocks (it timed out on 8 Dec 2026) |
| `MAIL_PASSWORD` | a Gmail app password for `MAIL_USERNAME`, while email goes over SMTP |
| `GITHUB_TOKEN` | optional: GitHub → Settings → Developer settings → Fine-grained tokens, "Public repositories (read-only)", no other permissions. Without it, the coding profile's GitHub card often says GitHub didn't answer: anonymous calls get 60 an hour per IP address, shared with other Render tenants |
| `APP_BASE_URL`, `ALLOWED_ORIGIN`, `FRONTEND_URL` | the short-link address, then the website's address twice |

Generate these once, and never change them afterwards, because they protect stored data or signed codes:

- `LINK_PASSWORD_KEY`: `openssl rand -base64 32`. Passwords saved with the lost key stay shut until their owners set new ones.
- `SHORTCODE_SECRET`: `openssl rand -hex 32`.
- `JWT_SECRET`: `openssl rand -hex 32`. Changing it only signs everyone out.
- `ENCRYPTION_SECRET`: any random value (`openssl rand -hex 16`). Only images older than ADR 0051 read it, for a rollback.

## 3. Create the service from the Blueprint

Use the Render account meant for the backend.
Render → New → **Blueprint** → connect the GitHub repository → it reads `render.yaml`.

- Enter each value it asks for (the `sync: false` ones) from step 2.
- The region is Singapore and **can't be changed later**.
- Render then pulls the `main` image and starts it. The first start takes about 3–4 minutes.
- Check `https://<service>.onrender.com/actuator/health` shows `"status":"UP"`.

## 4. Let GitHub deploy to it

| Where (GitHub → Settings → Secrets and variables → Actions) | Name | Value |
|---|---|---|
| Secret | `RENDER_API_KEY` | Render → Account Settings → API Keys → Create |
| Variable | `RENDER_SERVICE_ID` | the `srv-…` part of the service's dashboard address |
| Variable | `BACKEND_URL` | `https://<service>.onrender.com`, until step 6 |

## 5. The first real deploy

Set the variable `PRODUCTION_PAUSED` to `false` (this is the go-live decision of PR 14), then merge a backend change or run
**Actions → Deploy backend** with a commit SHA. The run must end with the smoke test passed.

## 6. The domain

1. Render → the service → Settings → **Custom Domains** → add `sl.madhavv.me`.
2. At the DNS provider, change the `sl` record to the CNAME Render shows.
3. Once Render shows the certificate as issued, delete the `BACKEND_URL` variable. The smoke test then checks `https://sl.madhavv.me`.

## 7. Keep-awake and uptime alerts

A free monitor (for example UptimeRobot): an HTTP check of `https://sl.madhavv.me/actuator/health` every 5 minutes, with an email
alert. It stops the free instance from sleeping, warns you when the site is down, and keeps Supabase from pausing.

## 8. Delete Azure

After a few days on Render with green deploys:

- delete the App Service, its plan, and the container registry;
- remove the GitHub secrets `AZURE_CREDENTIALS`, `ACR_LOGIN_SERVER`, `ACR_USERNAME` and `ACR_PASSWORD`, which nothing uses
  any more.

## Email (Resend)

Without `RESEND_API_KEY`, email goes out over Gmail SMTP (`MAIL_USERNAME`, `MAIL_PASSWORD`). Render's free plan blocks
outgoing SMTP (ports 25, 465 and 587). On 8 Dec 2026 one email still got through, and an hour later, after a redeploy,
the next one timed out, so the block depends on the machine. **Owner decision, 8 Dec 2026: switch to Resend** (ADR 0056).
Done the same day: `madhavv.me` is verified in Resend (region Tokyo) and `RESEND_API_KEY` is set in Render.

**How to tell Gmail isn't getting through** (while the key isn't set). People say the verification or password-reset email never came, or a blocked
link's owner wasn't told. Check it yourself with **Forgot password** on the website, using your own account. About 10 s
later, Render → Logs shows `Couldn't connect to host, port: smtp.gmail.com, 587` (or `MailConnectException`). If the email
arrives, the problem is elsewhere: a wrong `MAIL_PASSWORD` shows as `AuthenticationFailedException` instead.

**What switching changes.** With `RESEND_API_KEY` set, *every* email goes through Resend, from `no-reply@madhavv.me`.
It isn't a backup that takes over when Gmail fails: the server picks one at startup and logs which. So set the key only
after Resend shows the domain as **Verified**, or every email is refused.

**Setting it up again** (a new account or domain; about 15 minutes, plus DNS time). The DNS for `madhavv.me` is at Namecheap: Domain List → Manage →
Advanced DNS. In the **Host** field, type only the part before `.madhavv.me`; Namecheap adds the rest.

1. Make an account at resend.com.
2. **Domains → Add domain** → `madhavv.me` (region: Tokyo, the nearest to India). On 8 Dec 2026 Resend listed four
   records, all added under **Host Records → Add New Record**. Click each value in Resend to copy it whole: the screen
   shortens the middle.
   - TXT at `resend._domainkey` (DKIM);
   - CNAME at `rsend` and CNAME at `send` (SPF and bounces), each pointing at a Resend `...mta.net` name;
   - TXT at `_dmarc`: `v=DMARC1; p=none;` (recommended; `p=none` only asks for reports and never blocks mail).

   No MX record is needed for sending, so **Mail Settings stays on Email Forwarding** and forwarding keeps working.
   Leave Resend's **Enable receiving** off: it would need an MX record. If Resend ever asks for an MX at `send`,
   Namecheap takes MX records only under **Mail Settings → Custom MX**, which most likely stops Email Forwarding: check
   **Domain → Redirect Email** first.

   Then press **Verify**. It usually takes minutes, sometimes a few hours.
3. **API Keys → Create** with *Sending access* only, for `madhavv.me` only. Copy it straight into Render → the service
   → Environment as `RESEND_API_KEY`, and into the password manager. Never into a chat, a file or a commit.
4. Optional: `MAIL_FROM` sets the sender (default `no-reply@madhavv.me`). It must be on the verified domain.
5. Save, which redeploys. The log then says "Email goes out through Resend's HTTP API". Test it with **Forgot password**
   on the website, using your own account.

With Resend, if emails stop: the log line `Resend refused the email: 403 ...` gives Resend's reason (most often an unverified
domain), and Resend → **Emails** lists every email it accepted. Once the key is set, `MAIL_USERNAME` and
`MAIL_PASSWORD` are no longer used on Render; they only matter for SMTP from a laptop.

**Switching back:** delete `RESEND_API_KEY` in Render and save. The server starts on Gmail again.

## Moving to another domain

No address is written in the code. A move only changes settings:

| Where | Setting | Holds |
|---|---|---|
| Render → the service → Environment | `APP_BASE_URL` | where short links live (short links, QR codes, emails, link previews) |
| Render | `FRONTEND_URL` | the website (warning and password pages, the preview image) |
| Render | `ALLOWED_ORIGIN` | the website, for browser requests to the API |
| Vercel → Settings → Environment Variables | `NEXT_PUBLIC_SITE_URL` | the website's own address (page links, share cards) |
| Vercel | `NEXT_PUBLIC_API_URL` | where the website calls the API |
| GitHub → Actions variables | `BACKEND_URL` | the address the deploy's smoke test checks |

Then redeploy both: Render picks up its settings on restart, and Vercel builds its variables into the pages.

**Links already shared keep the old domain.** They work only while the old domain does, so move before it expires, not after:
an expired domain can be bought by anyone, who then receives every old link and QR code.

## A blocked link for the smoke test

The smoke test can also check that a blocked link stays blocked, so a build that lets blocked links through is rolled back.
It needs a link that exists only for this:

1. Logged in as the operator, shorten `https://example.com/smoke-test-blocked`.
2. Block it in **Review** (if it isn't listed there, report it first from its short address), with the reason "Smoke test: must stay blocked".
3. GitHub → Settings → Secrets and variables → Actions → Variables: add `SMOKE_BLOCKED_SHORT_ID` with its code (the part after
   the `/`).

Without the variable, the deploy log shows "4/4 skipped". Never allow or delete this link: the next deploy would roll back.

## Rolling back by hand

- **The last two deploys:** Render's dashboard → the service → Events → Rollback.
- **Any older commit:** Actions → Deploy backend → Run workflow → `image_tag` = that commit's full SHA. Its image is still on GHCR.
