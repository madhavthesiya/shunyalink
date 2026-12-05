/** How bright a colour looks (WCAG relative luminance), 0 for black to 1 for white. */
function luminance(hex: string) {
  const [r, g, b] = [1, 3, 5].map((i) => {
    const c = parseInt(hex.slice(i, i + 2), 16) / 255;
    return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

/** Black or white, whichever is easier to read on this colour. One of them always reaches 4.5:1 (WCAG AA). */
export function inkOn(hex: string) {
  return luminance(hex) > 0.179 ? "#000000" : "#ffffff";
}

/** The WCAG contrast ratio between two colours, from 1 (the same) to 21 (black on white). */
export function contrast(a: string, b: string) {
  const [light, dark] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (light + 0.05) / (dark + 0.05);
}

/** The page colour of each theme; app/globals.css sets the same values as --paper. */
export const PAPER = { light: "#ffffff", dark: "#0c1512" };

/**
 * Someone's own colour, for a drawing on the page: kept if it stands out from the paper (3:1, what WCAG asks of
 * graphics), otherwise the text colour. A pale yellow vanishes on white; a dark green vanishes in the dark theme.
 */
export function markOn(colour: string, paper: string) {
  return contrast(colour, paper) >= 3 ? colour : "var(--ink)";
}
