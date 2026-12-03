import { useId } from "react";

/**
 * The logo: two zeros (shunya) linked like a chain. It takes the text colour, so it follows the theme.
 * The same drawing is public/icon.svg; change both together.
 */
export function Mark({ className }: { className?: string }) {
  const id = useId();
  const ring = { fill: "none", rx: 18.5, ry: 26, cy: 32 };
  const gap = { ...ring, stroke: "#000", strokeWidth: 13 };

  return (
    <svg viewBox="0 0 64 64" className={className} aria-hidden>
      <clipPath id={`${id}t`}><rect width="64" height="32" /></clipPath>
      <clipPath id={`${id}b`}><rect y="32" width="64" height="32" /></clipPath>
      <mask id={`${id}r`} maskUnits="userSpaceOnUse" x="0" y="0" width="64" height="64">
        <rect width="64" height="64" fill="#fff" />
        <ellipse {...gap} cx="22.5" clipPath={`url(#${id}t)`} />
      </mask>
      <mask id={`${id}l`} maskUnits="userSpaceOnUse" x="0" y="0" width="64" height="64">
        <rect width="64" height="64" fill="#fff" />
        <ellipse {...gap} cx="41.5" clipPath={`url(#${id}b)`} />
      </mask>
      <g stroke="currentColor" strokeWidth="7.5">
        <ellipse {...ring} cx="41.5" mask={`url(#${id}r)`} />
        <ellipse {...ring} cx="22.5" mask={`url(#${id}l)`} />
      </g>
    </svg>
  );
}
