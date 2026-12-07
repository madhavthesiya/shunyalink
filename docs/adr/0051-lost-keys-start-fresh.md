# ADR 0051: The production keys were lost with the Azure app; start with new ones, and drop the legacy cipher

- **Status:** Accepted (7 Dec 2026), with the owner's agreement to lose the affected link passwords.
- **Code:** `DbUrlService.decryptLinkPassword`, `DbUrlService.matchesStoredPassword`; deleted `util/EncryptionUtils.java` and
  `url/LinkPasswordBackfill.java`. Steps: `docs/operations/render.md`, step 2.
- **Amends:** the move to Render (ADR 0045), which assumed the settings could be copied from Azure.

## Context

The Azure App Service was deleted before its settings were copied, and no other copy of two keys existed:

- `LINK_PASSWORD_KEY`, the AES-256-GCM key for link passwords (format `v1:`);
- `ENCRYPTION_SECRET`, the old AES/ECB key. Since the GCM change it was only read to convert old passwords.

The data itself was never on Azure: links and accounts are in Supabase, the cache in Upstash. Every other setting can be
collected again from its own service, or regenerated at no cost (`JWT_SECRET`: everyone signs in again once).

The owner counted the damage in Supabase: 96 links, 9 with a password (5 `v1:`, 4 in older formats). Nothing else depends on
the two keys.

## Options

1. **Keep looking for the keys.** No copy exists (the owner checked), so this only delays the move, while every shared short
   link is down.
2. **Remove the passwords from the 9 links.** Rejected: a password link is private on purpose. Removing the password would
   open its destination to anyone with the short link.
3. **Start with a new `LINK_PASSWORD_KEY`, and let the 9 links stay shut until their owners set a new password.** Chosen.

## Decision

1. Production starts with a new `LINK_PASSWORD_KEY`. A value sealed with the old key fails GCM's authentication check, which
   the code already treated as "can't be read": that password matches nothing, so the link stays shut, never open and never a
   500. The owner's "show the current one" gets nothing, and the dashboard asks for a new password. Saving one works at once.
2. **The legacy AES/ECB code goes.** With its key gone it can never read anything again, and it could do harm: ECB with
   PKCS#5 padding has no integrity check, so a wrong key yields a valid-looking padding about once in 256 values. The startup
   backfill would then have overwritten that password with garbage, for good. `EncryptionUtils`, `LinkPasswordBackfill` and
   the `app.encryption.secret` property are deleted; an old-format value is treated like one sealed with a lost key.
   Old BCrypt values (one-way hashes) need no key and are still verified.
3. **`ENCRYPTION_SECRET` stays in `render.yaml` for now,** set to any random value: images built before this change still
   require it to start, and Render's one-click rollback reuses the current settings. Remove it once no older image is a
   rollback target.

## Consequences

- Up to 9 links (fewer if some of the 4 older ones are BCrypt hashes) need their owner to set a new password. Visitors are told
  the password is wrong, which is true of every password they can try.
- One secret fewer for the application, and no code left that reads the insecure ECB format.
- **Lesson, written into the runbook:** keys that protect stored data must live in a password manager, not only in the hosting
  platform. The platform is the thing you're about to move away from.
