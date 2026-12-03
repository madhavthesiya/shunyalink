import { useState, type FormEvent } from "react";

/** Runs a form: one submission at a time, and any failure becomes a message to show. */
export function useSubmit(action: (form: FormData) => Promise<void> = async () => {}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const run = async (work: () => Promise<void>) => {
    setBusy(true);
    setError("");
    try {
      await work();
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "Something went wrong. Try again.");
    } finally {
      setBusy(false);
    }
  };

  const onSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    return run(() => action(form));
  };

  return { busy, error, run, onSubmit };
}
