import type { Metadata } from "next";
import { CONTACT, PlainPage } from "@/components/plain-page";

export const metadata: Metadata = {
  title: "Privacy | ShunyaLink",
  description: "What ShunyaLink keeps about you and the people who open your links, who else sees it, and how to remove it.",
};

export default function PrivacyPage() {
  return (
    <PlainPage title="Privacy" updated="8 December 2026">
      <p>
        ShunyaLink is a free project built and run by one person, Madhav Thesiya. This page says what it keeps, why, who else
        sees it, and how to have it removed. It describes what the code does today.
      </p>

      <h2>If you have an account</h2>
      <ul>
        <li>Your email address and name. If you sign in with Google, Google tells us these two things and nothing else.</li>
        <li>Your password, only as a one-way hash. Nobody can read it, including us.</li>
        <li>Your links: where each goes, its name, tags, end date, and its password if you set one, stored encrypted.</li>
        <li>What you put on your bio page: your bio, picture, links and the coding accounts you add.</li>
        <li>Whether you want an email when one of your links is blocked.</li>
      </ul>

      <h2>When someone opens a link</h2>
      <p>
        We count clicks: how many per hour, which country, which kind of device and browser, and which site the visitor came
        from. To count unique visitors, each visit becomes a code that is different for every link and every day, so it can&apos;t
        follow anyone from one link or day to the next. <strong>We never store a visitor&apos;s IP address.</strong> The country is
        worked out on our own server, without asking anyone else.
      </p>
      <p>
        A network address is used for a moment to stop abuse, for example to allow one report a link a day, and so is your email address when you ask us to send you an email, so it can&apos;t be sent too often. Those limits forget
        it within a day. Our logs don&apos;t contain IP addresses or email addresses, and of a link&apos;s destination they keep only the site&apos;s name (like example.com), never the full address.
      </p>

      <h2>When you report a link</h2>
      <p>
        We keep the reason you chose and the note you wrote, and nothing about you. Please don&apos;t put personal details in
        the note.
      </p>

      <h2>Who else sees what</h2>
      <p>ShunyaLink runs on other companies&apos; services. Each one gets only what its job needs:</p>
      <ul>
        <li><strong>Supabase</strong> stores the database. <strong>Render</strong> runs the server. <strong>Upstash</strong> runs a
          short-term cache. <strong>Vercel</strong> serves this website and counts page views without cookies.</li>
        <li><strong>Google Safe Browsing</strong> is asked whether each link&apos;s destination is known to be dangerous, when it is
          made and every few hours after.</li>
        <li><strong>Google Gemini</strong> and <strong>Groq</strong> (AI services) are given a link&apos;s destination to check it
          for phishing, and its page title and description to suggest a name. They also see the coding statistics on a profile when you ask for
          a roast.</li>
        <li><strong>Resend</strong> sends our emails, so it is given your email address and what the email says.
          <strong> Cloudinary</strong> stores profile pictures.</li>
        <li>For coding profiles, we read your public statistics from <strong>LeetCode</strong>, <strong>Codeforces</strong>,
          <strong> GitHub</strong>, <strong>CodeChef</strong> and <strong>AtCoder</strong> (AtCoder&apos;s solved count from
          <strong> AtCoder Problems</strong>, kenkoooo.com), using the usernames you add.</li>
        <li><strong>Google Forms</strong> collects feedback, if you choose to send it. It is a separate form: your name and email
          are only included if you type them in.</li>
      </ul>
      <p>We don&apos;t sell anything about anyone, and there are no ads or trackers.</p>

      <h2>In your browser</h2>
      <p>
        We keep your login and your colour choice in your browser&apos;s storage. There are no advertising or tracking cookies.
      </p>

      <h2>Removing things</h2>
      <ul>
        <li>Delete a link from your dashboard, and its click counts and reports go with it. Only the site-wide total of clicks keeps counting it.</li>
        <li>To delete your account and everything in it, email <a href={`mailto:${CONTACT}`}>{CONTACT}</a> from the address you
          signed up with. It will be done within 7 days, and you&apos;ll get a reply when it is.</li>
        <li>For any question about your data, or a complaint, write to the same address.</li>
      </ul>

      <h2>Changes</h2>
      <p>If this page changes, the date at the top changes too. A change that affects what we keep will also be emailed to account holders.</p>
    </PlainPage>
  );
}
