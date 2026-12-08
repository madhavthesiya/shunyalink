import { FEEDBACK_URL } from "@/lib/feedback";

const LINKS = [
  { label: "Report a link", href: "/report" },
  { label: "Send feedback", href: FEEDBACK_URL },
  { label: "Privacy", href: "/privacy" },
  { label: "Terms", href: "/terms" },
  { label: "Source code", href: "https://github.com/madhavthesiya/shunyalink" },
  { label: "LinkedIn", href: "https://www.linkedin.com/in/madhavthesiya/" },
  { label: "Email", href: "mailto:madhavthesiya07@gmail.com" },
];

export function Footer() {
  return (
    <footer className="mt-auto border-t">
      <div className="mx-auto flex max-w-7xl flex-wrap items-baseline justify-between gap-x-10 gap-y-4 px-4 py-8 sm:px-8">
        <p className="max-w-prose">ShunyaLink, built by Madhav Thesiya</p>
        <ul className="flex flex-wrap gap-x-6">
          {LINKS.map(({ label, href }) => (
            <li key={href}>
              <a href={href} className="inline-flex h-11 items-center underline underline-offset-4">{label}</a>
            </li>
          ))}
        </ul>
      </div>
    </footer>
  );
}
