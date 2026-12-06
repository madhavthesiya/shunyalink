-- Delete one account and everything it owns. How and when to run it: docs/operations/delete-account.md.
--
-- Put the address in ONE place below, then run the whole statement in the Supabase SQL editor.
-- It is one statement, so it either deletes everything or nothing.
--
-- What goes, and how:
--   * the account's links, and with them (ON DELETE CASCADE) their tags, click counts, LinkGuard checks and
--     results, visitors' reports, and review decisions about them;
--   * the account, and with it its email-verification and password-reset tokens;
--   * review decisions this account made as an operator stay, without its name (operator_id becomes NULL),
--     because they explain why someone else's link is allowed or blocked.
-- The links are deleted first because urls.user_id has no ON DELETE rule: deleting only the user is refused.
--
-- The result row says what was deleted. 0 accounts means no account has that address: nothing was deleted.
-- The picture column is the profile picture to delete by hand in Cloudinary (step 3 of the runbook).
--
-- Tested by AccountDeletionIntegrationTest, which runs this file as it is.

WITH target AS (
    SELECT id, profile_picture_url
    FROM users
    WHERE email = lower(trim('someone@example.com'))
), links AS (
    DELETE FROM urls WHERE user_id IN (SELECT id FROM target) RETURNING id
), account AS (
    DELETE FROM users WHERE id IN (SELECT id FROM target) RETURNING id
)
SELECT (SELECT count(*) FROM account)                AS accounts_deleted,
       (SELECT count(*) FROM links)                  AS links_deleted,
       (SELECT profile_picture_url FROM target)      AS picture_to_delete_in_cloudinary;
