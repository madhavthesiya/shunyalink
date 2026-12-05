"use client";

import { useState } from "react";
import { api, ApiError } from "@/lib/api";

type State = { kind: "idle" } | { kind: "waiting" } | { kind: "done"; text: string } | { kind: "failed"; text: string };

/** An AI-written joke about the numbers. It's for fun, and the page says so. */
export function Roast({ username }: { username: string }) {
  const [state, setState] = useState<State>({ kind: "idle" });

  async function ask() {
    setState({ kind: "waiting" });
    try {
      const { roast } = await api<{ roast?: string }>(`/api/v1/portfolio/${encodeURIComponent(username)}/roast`);
      setState(roast ? { kind: "done", text: roast } : { kind: "failed", text: "No roast came back. Try again in a minute." });
    } catch (error) {
      const tooMany = error instanceof ApiError && error.status === 429;
      setState({ kind: "failed", text: tooMany ? "That's enough roasting for this hour. Try again later." : "The roast couldn't be fetched. Try again in a minute." });
    }
  }

  return (
    <section aria-labelledby="roast-title" className="rounded-2xl bg-(--peach) p-6 text-(--peach-ink)">
      <h2 id="roast-title" className="text-xl font-extrabold">Want a roast?</h2>
      <p className="mt-1.5 leading-relaxed">An AI reads these numbers and writes one joke about them. It&apos;s for fun, not a review.</p>
      <div aria-live="polite">
        {state.kind === "done" && <p className="mt-4 text-lg leading-snug font-bold">“{state.text}”</p>}
        {state.kind === "failed" && <p className="mt-4 font-semibold">{state.text}</p>}
      </div>
      {state.kind !== "done" && <button
        type="button"
        onClick={ask}
        disabled={state.kind === "waiting"}
        className="mt-4 h-11 rounded-lg bg-(--signal) px-5 font-bold text-(--signal-ink) disabled:opacity-70"
      >
        {state.kind === "waiting" ? "Writing it…" : "Roast my profile"}
      </button>}
    </section>
  );
}
