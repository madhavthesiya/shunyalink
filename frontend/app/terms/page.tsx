import type { Metadata } from "next";
import Link from "next/link";
import { CONTACT, PlainPage } from "@/components/plain-page";

export const metadata: Metadata = {
  title: "Terms | ShunyaLink",
  description: "The rules for using ShunyaLink, what it promises, and what it doesn't.",
};

export default function TermsPage() {
  return (
    <PlainPage title="Terms" updated="6 December 2026">
      <p>
        By making links with ShunyaLink you agree to these rules. They&apos;re short because the service is simple, and free.
      </p>

      <h2>What you may not link to</h2>
      <ul>
        <li>Phishing: pages that pretend to be someone else to get passwords, card numbers, UPI PINs or other details.</li>
        <li>Malware, or anything that installs software without asking.</li>
        <li>Scams and fake offers, and spam.</li>
        <li>Anything illegal in India, or anything that harasses or threatens a person.</li>
      </ul>
      <p>
        Links are checked when they are made and again every few hours. A link that breaks these rules is blocked: visitors see a
        warning instead of the page. An account used mainly for such links may be closed. If you think a block is wrong,
        email <a href={`mailto:${CONTACT}`}>{CONTACT}</a> and a person will look at it.
      </p>

      <h2>What ShunyaLink promises, and what it doesn&apos;t</h2>
      <ul>
        <li>It&apos;s a free project run by one person, on free hosting. It may be slow or unavailable at times, and it has no
          guaranteed uptime.</li>
        <li>Safety checks catch a lot, but not everything. A link that opens isn&apos;t a promise that its page is safe. Look
          before you type a password.</li>
        <li>If the service ever has to close or move to a new address, account holders will be told by email at least 30 days
          before, so they can move their links.</li>
      </ul>

      <h2>Your content</h2>
      <p>
        Your links and bio page are yours. You let us store and show them so the service works. We don&apos;t use them for
        anything else.
      </p>

      <h2>Reporting a link</h2>
      <p>
        If a ShunyaLink took you somewhere harmful, <Link href="/report">report it</Link>. You don&apos;t need an account.
      </p>

      <h2>Changes</h2>
      <p>If these terms change, the date at the top changes too, and account holders are emailed about anything important.</p>
    </PlainPage>
  );
}
