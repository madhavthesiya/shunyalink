const LINKS = [
  { label: "Source code", href: "https://github.com/madhavthesiya/shunyalink" },
  { label: "LinkedIn", href: "https://www.linkedin.com/in/madhavthesiya/" },
  { label: "Email", href: "mailto:madhavthesiya07@gmail.com" },
];

export function Footer() {
  return (
    <footer className="mt-auto border-t-3">
      <div className="mx-auto flex max-w-6xl flex-wrap items-baseline justify-between gap-x-10 gap-y-4 px-4 py-8 sm:px-6">
        <p className="max-w-prose">Shunya is Sanskrit for zero. Built by Madhav Thesiya.</p>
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
