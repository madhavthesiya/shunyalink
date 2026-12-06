# Deleting an account on request

The privacy page promises this: email us from the address you signed up with, and the account and everything in it are
deleted **within 7 days**, with a reply when it's done. There's no button yet, so these are the steps.

## 1. Check who is asking

Act only on an email **sent from the address the account uses**. Anyone can type someone else's address into an email,
but only the owner can send from it. If the request comes from another address, reply asking them to write from the
one they signed up with.

## 2. Run the script

1. Open [delete-account.sql](delete-account.sql) and copy all of it.
2. In Supabase, open the **SQL editor** and paste it.
3. Replace `someone@example.com` with their address. It appears once. Capital letters and spaces around it don't matter.
4. Run it. It is one statement: it deletes everything or nothing.

Read the one result row:

| Column | What it means |
|---|---|
| `accounts_deleted` | `1`: done. `0`: no account has that address, and nothing was deleted. |
| `links_deleted` | How many of their links went, with each link's clicks, tags, checks, reports and review decisions. |
| `picture_to_delete_in_cloudinary` | Their profile picture, if they set one. Step 3. |

If it says `0`, look for the account before replying, then ask them which address they used:

```sql
SELECT id, email, created_at FROM users WHERE email ILIKE '%part-of-their-address%';
```

## 3. Delete their picture

If the last column has an address, open Cloudinary's **Media Library**, folder `shunyalink/profile_pictures`, find the file
named in that address, and delete it.

That is their only picture: when someone changes their picture, the old one is deleted from Cloudinary as soon as the new
one is saved. If that delete fails, the server logs "Could not delete a replaced profile picture" and the old file stays.
Pictures replaced before 6 December 2026 were never deleted, and nothing records whose they were.

## 4. Reply

Tell them it's done, and how many links went. Keep a note of the date you did it.

## What's left afterwards

Say this if they ask. None of it identifies them by itself.

- **Their short links** stop working within about a minute: a cached link is checked against the database again after
  60 seconds, finds nothing, and is dropped. A cached copy nobody visits expires within 24 hours.
- **Site-wide totals** (links, clicks and users on the home page) are plain numbers and don't go down.
- **Rate limits** hold their address for up to an hour after their last sign-in attempt.
- **Server logs** may name the sites their links went to, never the full address. Render keeps logs for a limited time.
- **A backup you made yourself** (for example with `pg_dump`) still has the account. Delete the account from it too, or
  delete the file.
- **Decisions they made as an operator** stay, without their name: they explain why someone else's link is allowed or
  blocked.

## Keeping the script right

`AccountDeletionIntegrationTest` runs this exact file on a copy of the schema and checks that no table with a `url_id`,
`user_id` or `operator_id` column still points at the deleted account or its links. A table added later is covered
automatically: if it keeps rows about an account or a link after they're deleted, or refuses the deletion, the test fails.
