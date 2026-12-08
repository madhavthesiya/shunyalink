# ADR 0050: A person decides what the checks couldn't settle, and a person's allow is remembered

- **Status:** Accepted (6 Dec 2026). Amended 8 Dec: an operator's dashboard menu links to the queue (`/dashboard/review`), told by
  `operator` on their own `GET /api/v1/profile/me`; nobody else's menu changes, and the API still answers them 404. Amended 8 Dec: an allow also covers a block from the AI's
  flag alone (rule 5).
- **Code:** `V25__link_review.sql`, `safety/LinkReview.java`, `safety/LinkReviewController.java`, `ScanJobRepository.publish`
  (`operatorAllowed`); `GET /api/v1/admin/review`, `POST /api/v1/admin/review/{shortId}`. Steps: `docs/operations/review.md`.
- **Plan:** PR 10, part 3 of 3. It follows reports (ADR 0049) and the report page.

## Context

LinkGuard can hold a link for review (`REVIEW`), fail to finish a check (`UNKNOWN`), or block it. Visitors can now report
links. Until now nobody could act on any of that: a held link stayed held, and a wrong block could never be lifted, because a
check never lifts a block. That's also why blocking had to stay off (`OBSERVE`): enforcing without an appeal path would leave
owners stuck.

## Decision

1. **An operator is a user whose `role` is `ADMIN`, set by hand in the database.** No endpoint can grant it. To anyone else the
   review endpoints answer 404, so they reveal nothing.
2. **The queue holds what needs a person,** at most 100 links:
   - links in `REVIEW`, `UNKNOWN` or `BLOCKED` that no decision has covered since their state last changed;
   - links reported since their last decision.

   Held links come first, because their owners are waiting. Then come the most reported. Unlike anything an owner or a
   visitor sees, the queue shows the destination, because deciding needs it.
3. **A decision is allow or block, and needs a reason.** Each decision is recorded: who, what, from which state, why, and the
   security and destination versions. The decision and the link's change commit together.
   - Allow lifts the `FLAGGED` mirror too, so the rollback build also stops blocking. It's valid as long as a clean check is
     (`PolicyV1.ALLOWED_FOR`), and checks continue as usual.
   - Block schedules the owner's email, like a blocking check does.
4. **No decision on an out-of-date view.** The request carries the `securityVersion` the operator looked at. The link row is
   locked, and if the version moved (a check finished meanwhile), the answer is 409 and nothing changes. This is optimistic
   concurrency, the same compare-and-set idea the scan queue uses.
5. **A person's allow covers the doubts they looked at.** Without this, the next check of the same page raises the same doubt
   (a lookalike name, say) and holds the link again six hours later.
   - When a check concludes `REVIEW` for the destination version an operator allowed, the link stays `ALLOWED`.
   - The check's own result is still recorded as `REVIEW`, so the history stays honest.
   - Hard evidence still wins: a `BLOCKED` conclusion (a Safe Browsing listing) blocks the link.
   - *Amended 8 Dec:* a block that rests on the AI's flag alone is a doubt too. While LinkGuard observes, an AI flag
     concludes `BLOCKED` (ADR 0035, rule 5), so the allow lasted only until the next check that asked the model: the
     owner's "Check it now", a report or a changed landing page. It now covers that block as well, and no owner email or
     block count follows. Found by the release-check audit (`docs/linkguard/release-checks.md`).
   - A new destination is judged afresh.

## Consequences

- `ENFORCE` becomes possible. Owners have someone to appeal to, and a wrong block can be lifted. The switch itself is a go-live
  decision (plan PR 14).
- The operator is a single point of attention. The queue is capped and ordered so the most urgent links come first.
  At this project's scale, one operator checking daily is enough. Email alerts for new queue items are left for later.
- The operator sees destinations, including password-protected links' destinations. That's why the role is set only in the
  database and why the endpoints hide themselves.
