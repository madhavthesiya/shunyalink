# A 90-second demo of LinkGuard

A script for recording the demo video. It shows the one thing that makes ShunyaLink different: a link is checked before it
exists, a person can see why, and a link that turns bad stops working for everyone who opens it.

Everything here happens on the live site, with real checks. Nothing is staged.

## Before recording

- [ ] Wake the API a few minutes early: open https://sl.madhavv.me/actuator/health and wait for `"UP"`. The free plan sleeps
      after 15 minutes, and a cold start takes about 3.5 minutes.
- [ ] Log in to https://shunyalink.madhavv.me with an account that is an **operator** ([how](operations/review.md)). Step 5
      needs one.
- [ ] `SAFE_BROWSING_API_KEY` is set on Render. Without it, step 3 creates the link instead of refusing it.
- [ ] A second browser window in private mode, for opening links as a visitor.
- [ ] Delete the links from the previous take, so the dashboard starts clean.
- [ ] Browser zoom at 125%, notifications off, one tab per window.

## The script

| Time | Do | Say |
|---|---|---|
| 0:00 | Home page. Paste `https://github.com/madhavthesiya/shunyalink` and press **Shorten**. | "ShunyaLink is a link shortener that keeps checking where your links lead." |
| 0:10 | **Dashboard**. Open the new link. Show **No issues**, then the **Checks** tab. | "Before the link existed, it was checked against Google Safe Browsing and for signs of phishing in the address. Every check is listed, with what it found." |
| 0:25 | **New link**: `https://testsafebrowsing.appspot.com/s/phishing.html`. The form says the URL was flagged. | "This is Google's test phishing page. A link to an address on Google's list is never created." |
| 0:35 | **New link**: `http://paypal.com@203.0.113.7/login`. Open it: **Looks unusual**, with two reasons. | "This one looks like PayPal, but everything before the @ is ignored: it really goes to a bare IP address. Nothing on a list, so it's created, but held for a person to look at." |
| 0:50 | **Review** in the sidebar. Find the link, write "Pretends to be PayPal" under **Why**, press **Block**. | "As the operator, I can see why it was held. I block it, and its owner gets an email." |
| 1:05 | In the private window, open the short link. The orange **This link is blocked** page appears. | "Anyone who opens it now sees this, not the page. The address is never shown, so nobody opens it by accident." |
| 1:15 | Back to the dashboard: the link shows **Blocked**. | "Every link is checked again every six hours, including where it ends up after redirects. A page that was fine when you shared it is still watched." |
| 1:25 | The GitHub repository's README. | "The code, the measurements and 52 written decisions are on GitHub." |

## What to know while recording

- **The visitor in step 4 isn't stopped yet.** In observe mode, the live setting, a link held for review still opens for
  visitors, and the server counts it. Only a block stops visitors. Don't open the held link as a visitor before step 5, or
  the video shows it working.
- **A block applies within about a minute, not instantly.** The block in step 5 drops the cached redirect at once, so step 6
  normally shows the blocked page straight away. If it still redirects, wait a minute: a cached entry is trusted for 60 s.
- **Nothing is fetched from the address in step 4.** Addresses with a user name in them are refused by the page fetcher, and
  `203.0.113.7` is a documentation address that belongs to nobody.
- **If step 3 creates a link,** Safe Browsing isn't configured on the server: that link's checks don't include "Google
  doesn't list it as dangerous". Fix the setting rather than cutting the step.

## Timings to check on the take you keep

Write these down; they are the demo's only numbers, so they belong in the description only if they were measured:

- From **Shorten** to the short link appearing (step 1).
- From **Block** to the private window showing the blocked page (steps 5–6).
