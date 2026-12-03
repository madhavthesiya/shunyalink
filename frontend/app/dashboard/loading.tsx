/** Only here: a loading file at the root would start the response early and turn real 404s into 200s. */
export default function Loading() {
  return <p role="status" className="p-8 text-center">Loading your links…</p>;
}
