const ring = <circle cx="50" cy="50" r="40" fill="none" stroke="currentColor" strokeWidth="14" />;

/** A link's safety state, as a sign. Always shown with its word: never the sign, or a colour, alone. */
const SIGNS = {
  safe: <path d="m16 53 23 23 45-50" fill="none" stroke="currentColor" strokeWidth="14" strokeLinecap="round" strokeLinejoin="round" />,
  checking: <>{ring}<path d="M50 10a40 40 0 0 1 0 80Z" fill="currentColor" /></>,
  review: <>{ring}<circle cx="50" cy="50" r="13" fill="currentColor" /></>,
  blocked: <>{ring}<path d="M14 92 86 8" stroke="currentColor" strokeWidth="12" /></>,
  delayed: <circle cx="50" cy="50" r="45" fill="none" stroke="currentColor" strokeWidth="5" />,
};

export type SignName = keyof typeof SIGNS;

export function Sign({ name, className }: { name: SignName; className?: string }) {
  return <svg viewBox="0 0 100 100" aria-hidden className={className}>{SIGNS[name]}</svg>;
}
