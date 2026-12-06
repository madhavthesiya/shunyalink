# ADR 0045: The backend moves to Render's free plan, with images on GHCR

- **Status:** Accepted (6 Dec 2026), amended the same day: the image is public, not private (see "Amendment").
  Changes where ADR 0006's pipeline deploys to; its gates (tests, image scan, smoke test,
  automatic rollback) stay as they were.
- **Code:** `.github/workflows/deploy-backend-render.yml`, `.github/scripts/render-deploy.sh` (tested by
  `test-render-deploy.sh`), `render.yaml`, `backend/Dockerfile.backend`, `application.properties` (shutdown).
  Steps for the owner: `docs/operations/render.md`.

## Context

Azure's student credit pays for the App Service plan and the container registry, and it runs out. The owner decided on Dec 2 to move
the backend to Render's free plan: 0.1 CPU and 512 MB, sleeping after 15 minutes without traffic.

A spike on Dec 2 measured the image with those limits. Untuned, it was healthy after 627 s. With four JVM flags it was healthy after
214 s, with about 145 MB of memory to spare. So the plan is usable, but each deploy or restart takes about 3.5 minutes.

## Options

| Option | For | Against |
|---|---|---|
| Stay on Azure | Nothing to move | Costs money once the credit ends |
| Render, building from the Dockerfile | Simplest setup | Render builds on its own free minutes, outside CI's image scan: what runs isn't what was scanned |
| **Render, running the image CI built, scanned and published to GHCR** | The scanned image is the one that runs; rollback to any published commit | A registry credential and an API key to manage |

## Decision

1. **CI publishes every backend change to `ghcr.io/madhavthesiya/shunyalink-backend:<commit>`,** after the same Trivy gate. It does so
   even while production is paused, so there is always an image to create the service from or to roll back to.
2. **The deploy workflow drives Render through its API** (`render-deploy.sh`):
   - it records the live deploy;
   - it deploys the new image and waits for Render to call it `live`;
   - the unchanged smoke test then checks that the public address serves that commit;
   - if the deploy or the smoke test fails, it uses Render's rollback to the recorded deploy.
   The rollback condition is the one the rollback rehearsal checks, word for word.
3. **The startup flags are set on Render (`JAVA_TOOL_OPTIONS`), not in the image.** `TieredStopAtLevel=1` gives up the optimising
   compiler, which would make the load tests (PR 12) and every other environment slower.
4. **Docker hardening:**
   - the container runs as an unprivileged user, and CI fails if the image runs as root;
   - Spring shuts down gracefully within 20 s, before Render's kill at 30 s. Proved with `docker stop`: "Graceful shutdown
     complete" in 3 s.
5. **Keep-awake is external** (a 5-minute health check by an uptime monitor). It also alerts the owner when the site is down, and its
   traffic keeps the Supabase database from being paused for inactivity.
6. ~~**The image stays private**, pulled by Render with a GitHub token that can only read packages.~~ Replaced: the image is
   public. See "Amendment".

## Consequences

- Each deploy takes about 3.5 minutes to become live, and a visitor after a sleep waits as long. The keep-awake ping means the second
  happens only if the monitor stops.
- On the free plan Render can roll back only to the two most recent deploys. Older commits are redeployed by hand from their published
  image (Actions → Deploy backend → Run workflow).
- Bursts queue: 20 requests at once had a p95 of about 3.5 s in the spike. LinkGuard's workers share the same 0.1 CPU.
- The Azure workflow is gone. Azure itself is deleted by the owner once Render is verified.

## Amendment (6 Dec 2026): the image is public

The first publish showed that the package took the repository's public visibility. We kept it public instead of making it private:

- **Nothing secret is in it.** Every secret is an environment variable Render sets at start-up; the image has only the compiled code,
  the JVM and the libraries. The code and `pom.xml` are already public, so the image shows nothing new, library versions included.
  CI's image scan still fails the build on a known serious vulnerability.
- **A private image needs a token that expires.** Render would pull with a `read:packages` token. When it expires (a year at most
  for a token we'd want), every deploy fails until someone notices and replaces it.
- **Private packages have free-plan storage and download limits; public ones don't.** Each Render deploy downloads the image.
- **Cost:** anyone can pull and run the backend image. They could already build it from the source.

Checked: an anonymous pull of `:main` returns the manifest (HTTP 200). `render.yaml` no longer names a registry credential, and the
owner's steps lose the token and the credential.
