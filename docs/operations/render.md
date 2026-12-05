# Moving the backend to Render (owner steps)

Why and how it works: ADR 0045. This page is the order to do it in. Nothing is deployed until step 7, and Azure keeps running
until step 9, so every step before that can be undone.

## 1. Get an image

Merge any backend change to `main` (or this one). CI builds, scans and publishes the image even while production is paused.
Check that **Actions → CI → Deploy backend** shows an image `ghcr.io/madhavthesiya/shunyalink-backend:<commit>` in its summary.
The package appears at github.com/madhavthesiya?tab=packages and stays private.

## 2. A read-only token for Render

GitHub → Settings → Developer settings → Personal access tokens → **Tokens (classic)** → Generate:

- scope: **`read:packages` only**;
- expiry: a year, with a calendar reminder to replace it.

The packages registry accepts classic tokens. Keep the token out of chats and files.

## 3. The Render account and the registry credential

Use the Render account meant for the backend (the scraper later gets a separate one, so its hours can't use up the backend's).

Workspace Settings → **Container Registry Credentials** → Add:

| Field | Value |
|---|---|
| Name | `ghcr` (the name `render.yaml` uses) |
| Registry | GitHub |
| Username | `madhavthesiya` |
| Token | the token from step 2 |

## 4. Copy the settings from Azure

Azure portal → App Service `shunyalink-backend` → Settings → **Environment variables**. Copy each value into a password manager,
not a file.

- `ENCRYPTION_SECRET` and `LINK_PASSWORD_KEY` must be copied **exactly**: new ones would make stored data unreadable.
- `SHORTCODE_SECRET` is new: generate it once with `openssl rand -hex 32`, then never change it.
- `render.yaml` lists every variable the app needs. **If Azure has one that `render.yaml` doesn't** (for example Redis settings
  under other names), add it in Render too.

## 5. Create the service from the Blueprint

Render → New → **Blueprint** → connect the GitHub repository → it reads `render.yaml`.

- Enter each value it asks for (the `sync: false` ones) from step 4.
- The region is Singapore and **can't be changed later**.
- Render then pulls the `main` image and starts it. The first start takes about 3–4 minutes.
- Check `https://<service>.onrender.com/actuator/health` shows `"status":"UP"`.

## 6. Let GitHub deploy to it

| Where (GitHub → Settings → Secrets and variables → Actions) | Name | Value |
|---|---|---|
| Secret | `RENDER_API_KEY` | Render → Account Settings → API Keys → Create |
| Variable | `RENDER_SERVICE_ID` | the `srv-…` part of the service's dashboard address |
| Variable | `BACKEND_URL` | `https://<service>.onrender.com`, until step 8 |

## 7. The first real deploy

Set the variable `PRODUCTION_PAUSED` to `false` (this is the go-live decision of PR 14), then merge a backend change or run
**Actions → Deploy backend** with a commit SHA. The run must end with the smoke test passed.

## 8. The domain

1. Render → the service → Settings → **Custom Domains** → add `sl.madhavv.me`.
2. At the DNS provider, change the `sl` record to the CNAME Render shows.
3. Once Render shows the certificate as issued, delete the `BACKEND_URL` variable. The smoke test then checks `https://sl.madhavv.me`.

## 9. Keep-awake and uptime alerts

A free monitor (for example UptimeRobot): an HTTP check of `https://sl.madhavv.me/actuator/health` every 5 minutes, with an email
alert. It stops the free instance from sleeping, warns you when the site is down, and keeps Supabase from pausing.

## 10. Delete Azure

After a few days on Render with green deploys:

- delete the App Service, its plan, and the container registry;
- remove the GitHub secrets `AZURE_CREDENTIALS`, `ACR_LOGIN_SERVER`, `ACR_USERNAME` and `ACR_PASSWORD`, which nothing uses
  any more.

## Rolling back by hand

- **The last two deploys:** Render's dashboard → the service → Events → Rollback.
- **Any older commit:** Actions → Deploy backend → Run workflow → `image_tag` = that commit's full SHA. Its image is still on GHCR.
