"use client";

import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { FormError } from "@/components/form";
import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { useSubmit } from "@/hooks/use-submit";
import { api } from "@/lib/api";

type Result = { success: number; failed: number; errors: string[] };

export function ImportLinks({ onClose }: { onClose: () => void }) {
  const client = useQueryClient();
  const [result, setResult] = useState<Result>();
  const { busy, error, onSubmit } = useSubmit(async (form) => {
    setResult(await api<Result>("/api/v1/url/bulk-import", { method: "POST", auth: true, form }));
    await client.invalidateQueries({ queryKey: ["links"] });
  });

  return (
    <Dialog title="Import links" onClose={onClose}>
      {result ? (
        <div role="status" className="flex flex-col items-start gap-4">
          <p className="text-lg font-semibold">{result.success} {result.success === 1 ? "link" : "links"} added{result.failed > 0 && `, ${result.failed} not added`}</p>
          {result.errors.length > 0 && <ul className="max-h-60 w-full overflow-y-auto rounded-md bg-muted px-4 py-3">{result.errors.map((line) => <li key={line}>{line}</li>)}</ul>}
          <Button onClick={onClose}>Done</Button>
        </div>
      ) : (
        <form onSubmit={onSubmit} className="flex flex-col gap-5">
          <p>Choose a CSV file with up to 50 links. Its first row names the columns: <b>url</b>, and if you like <b>alias</b>, <b>title</b> and <b>tags</b>.</p>
          <input type="file" name="file" accept=".csv,text/csv" aria-label="CSV file" required
            className="rounded-md border-[1.5px] border-dashed border-input p-4 file:mr-4 file:rounded-md file:bg-muted file:px-3 file:py-2 file:font-semibold" />
          <FormError>{error}</FormError>
          <Button type="submit" variant="signal" disabled={busy} className="h-12">{busy ? "Adding links…" : "Import"}</Button>
        </form>
      )}
    </Dialog>
  );
}
