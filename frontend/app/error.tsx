"use client";

import { Header } from "@/components/header";
import { Button } from "@/components/ui/button";

export default function ErrorPage({ reset }: { error: Error; reset: () => void }) {
  return (
    <div className="flex min-h-screen flex-col">
      <Header />
      <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col items-start justify-center gap-5 px-4 py-12 sm:px-6">
        <h1 className="display text-4xl sm:text-6xl">This page stopped working</h1>
        <p className="max-w-prose text-lg">Your links are not affected. Load the page again; if it keeps happening, come back in a few minutes.</p>
        <Button onClick={reset}>Load it again</Button>
      </main>
    </div>
  );
}
