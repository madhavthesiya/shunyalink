"use client";

import { useQueryClient } from "@tanstack/react-query";
import { AccessCodeField } from "@/components/dashboard/access-code-field";
import { Field, FormError } from "@/components/form";
import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { useSubmit } from "@/hooks/use-submit";
import { api, type Schema } from "@/lib/api";
import { splitTags, withCampaign } from "@/lib/links";

export function NewLink({ onClose, onMade }: { onClose: () => void; onMade: (shortId: string) => void }) {
  const client = useQueryClient();
  const { busy, error, onSubmit } = useSubmit(async (form) => {
    const value = (name: string) => form.get(name)?.toString().trim() || undefined;
    const title = value("title");
    const link = await api<Schema<"ShortenResponse">>("/api/v1/url/shorten", {
      method: "POST",
      auth: true,
      json: {
        longUrl: withCampaign(value("longUrl") ?? "", { utm_source: value("source"), utm_medium: value("medium"), utm_campaign: value("campaign") }),
        title,
        useAutoTitle: !title,
        customAlias: value("customAlias")?.toLowerCase(),
        tags: splitTags(value("tags")),
        expiryDays: value("expiryDays"),
        password: value("password"),
      },
    });
    await client.invalidateQueries({ queryKey: ["links"] });
    onMade(link.shortId ?? "");
  });

  return (
    <Dialog title="New link" onClose={onClose}>
      <form onSubmit={onSubmit} className="flex flex-col gap-5">
        <Field label="Where it goes" name="longUrl" placeholder="example.com/page" inputMode="url" autoComplete="off" required />
        <Field label="Title" name="title" hint="Leave it empty to use the page's own title" maxLength={100} autoComplete="off" />
        <Field label="Short name" name="customAlias" hint="3–20 letters, numbers or hyphens. Leave it empty and we'll pick one" minLength={3} maxLength={20} placeholder="my-link" autoComplete="off" />
        <details>
          <summary className="cursor-pointer py-1 underline underline-offset-4">Tags, end date, password, campaign</summary>
          <div className="mt-4 flex flex-col gap-5">
            <Field label="Tags" name="tags" hint="Put a comma between them" autoComplete="off" />
            <Field label="Stops working after" name="expiryDays" hint="In days, up to 365" type="number" min={1} max={365} />
            <AccessCodeField hint="People need it to open the link" />
            <fieldset className="grid gap-x-3 gap-y-5 sm:grid-cols-3">
              <legend className="mb-2 text-muted-foreground">For Google Analytics and similar tools (UTM)</legend>
              <Field label="Source" name="source" placeholder="instagram" autoComplete="off" />
              <Field label="Medium" name="medium" placeholder="story" autoComplete="off" />
              <Field label="Campaign" name="campaign" placeholder="fest-2026" autoComplete="off" />
            </fieldset>
          </div>
        </details>
        <FormError>{error}</FormError>
        <Button type="submit" variant="signal" disabled={busy} className="h-12">{busy ? "Checking…" : "Make link"}</Button>
      </form>
    </Dialog>
  );
}
