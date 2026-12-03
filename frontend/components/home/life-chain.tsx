const WIDTH = 1200, MIDDLE = 95;
const x = (i: number) => 160 + i * 220;
const colour = (i: number) => (i === 4 ? "var(--signal)" : "var(--safe)");

function Ring({ i, gap = false }: { i: number; gap?: boolean }) {
  return <ellipse cx={x(i)} cy={MIDDLE} rx="142" ry="78" fill="none" stroke={gap ? "var(--paper)" : colour(i)} strokeWidth={gap ? 44 : 26} />;
}

/** Five linked zeros, one for each part of a link's life. Like the logo, each pair crosses over at the top and under at the bottom. */
export function LifeChain({ className }: { className?: string }) {
  const rings = [0, 1, 2, 3, 4];
  return (
    <svg viewBox={`0 0 ${WIDTH} ${MIDDLE * 2}`} className={className} aria-hidden>
      {rings.map((i) => <g key={i}><Ring i={i} gap /><Ring i={i} /></g>)}
      {rings.slice(0, -1).map((i) => {
        const between = (x(i) + x(i + 1)) / 2;
        return (
          <g key={i}>
            <clipPath id={`gap${i}`}><rect x={between - 34} width="90" height={MIDDLE} /></clipPath>
            <clipPath id={`ring${i}`}><rect x={between - 60} width="130" height={MIDDLE + 2} /></clipPath>
            <g clipPath={`url(#gap${i})`}><Ring i={i} gap /></g>
            <g clipPath={`url(#ring${i})`}><Ring i={i} /></g>
          </g>
        );
      })}
    </svg>
  );
}
