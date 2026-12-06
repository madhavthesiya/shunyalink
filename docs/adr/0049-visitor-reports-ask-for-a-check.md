# ADR 0049: A visitor's report asks for a check; it never blocks a link

- **Status:** Accepted (6 Dec 2026).
- **Code:** `V24__link_report.sql`, `safety/LinkReportController.java`, `safety/LinkReports.java`,
  `safety/LinkReportRequest.java`, `safety/ReportReason.java`; `POST /api/v1/report/{shortId}`.
- **Plan:** PR 10, part 1 of 3: reports (this), the report button on the public pages, the operator's review queue.

## Context

A link shortener attracts scammers, and LinkGuard's checks will miss some pages. The people most likely to notice are the
visitors who open a link. They need a way to say so that needs no account. It also has to be safe against misuse: anyone
can use it, including a rival who wants someone else's working link taken down.

## Options

1. **Block after N reports.** This is fast, but anyone with a few phones can take down any link. That turns the safety
   feature into an attack.
2. **Keep the report and email the owner.** The owner is the one person who won't block their own scam link.
3. **Keep the report, check the link again now, and show it to the operator.** Checks and the operator stay the only things
   that change a link's state.

## Decision

Option 3.

- **A report never changes a link's state.** It is kept, and in the same transaction a check of the link's current
  destination is queued with the `REPORT` trigger. If a check is already waiting or running, no second one is added.
- **No account is needed.** That means limits by network address, using the same subject as the login limits (an IPv6
  client counts as its /64):
  - one report a link a day;
  - 10 reports a day in all.
  A second report of the same link answers 429, so one angry visitor counts once.
- **The reason is one of five** (phishing, malware, scam, spam, other), plus an optional note of up to 500 characters,
  trimmed. Anything else is refused with 400.
- **An unknown link answers 404 and keeps nothing.** Short addresses are public anyway, so this reveals nothing.
- **Deleting the link deletes its reports** (`ON DELETE CASCADE`).

### Two changes from the plan

- **Who reported is not stored, not even as a hash.** The plan had a hashed reporter IP. The once-a-day rule already lives in
  the rate limit, which forgets after a day, and the operator needs the reasons and the count, not the reporter. Storing
  nothing about the reporter is simpler, and nothing can leak. A test pins the table's columns.
- **No separate priority for report checks.** The plan said "REPORT-priority". The worker polls every 5 s and the queue is
  first-come, first-served, so a report's check starts within seconds at this scale. Priority returns only if PR 12's load
  tests show a backlog.

## Consequences

- The report is a signal, not a verdict. A false report costs one extra check. A real one gets a fresh check within
  seconds, and later the operator's attention.
- Because nothing about the reporter is kept, the operator can't tell whether two reports on different days came from the same
  person. That's acceptable: the count is a hint for the operator, never a decision.
- Behind a shared address (a college network), one person's report uses the day's report for that link for everyone else on
  the network. Reports are rare enough for this to be acceptable.
