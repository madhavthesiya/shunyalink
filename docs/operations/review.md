# Reviewing links (operator steps)

Why it works this way: ADR 0050. Reports come from visitors (ADR 0049).

## Become an operator

There's no button for this on purpose. In the Supabase SQL editor, with the email you log in with:

```sql
UPDATE users SET role = 'ADMIN' WHERE email = 'you@example.com';
```

It takes effect at once. Reload the dashboard and **Review** appears in its menu, after Account. To stop being one: the
same statement with `'USER'`.

## The queue

`GET /api/v1/admin/review` lists what needs a decision, held links first:

- links a check held (`REVIEW`), couldn't finish (`UNKNOWN`) or blocked, that nobody has decided on since;
- links visitors reported since the last decision, with the count, the reasons and the latest notes.

## Deciding

`POST /api/v1/admin/review/{shortId}` with:

```json
{ "decision": "ALLOW", "reason": "False positive: the college's own login page", "securityVersion": 7 }
```

- `securityVersion` is the one the queue showed. If the link changed since, the answer is 409: reload and look again.
- **Allow** makes the link work again, everywhere. Later checks of the same destination won't hold or block it for the
  same doubts, including the AI flagging it again, but a malware or phishing listing on Google's list still blocks it.
- **Block** stops the link everywhere and emails its owner.
- Every decision is kept with your reason. Write the reason for the next person who reads it.

## A report that needs an answer

A report never blocks anything by itself. For a reported link: open the destination in a safe way (a sandboxed browser, or
look it up on a service that scans pages), then decide. If the link is plainly harmful, block it; if a visitor left a note,
the reason should say what you found.
