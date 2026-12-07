"use client";

import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { copy, CopyButton } from "@/components/copy-button";
import { AccessCodeField } from "@/components/dashboard/access-code-field";
import { Field, FormError } from "@/components/form";
import { DownloadQrButton, OpenButton, ShareButton } from "@/components/link-actions";
import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { useSubmit } from "@/hooks/use-submit";
import { api, type Schema } from "@/lib/api";
import { splitTags, withCampaign } from "@/lib/links";
import { API_URL } from "@/lib/site";

export function NewLink({ onClose, onMade }: { onClose: () => void; onMade: (shortId: string) => void }) {
  const client = useQueryClient();
  const [made, setMade] = useState<string>();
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
    setMade(link.shortId);
    onMade(link.shortId ?? ""); // it opens behind this dialog
  });

  if (made) {
    const address = `${API_URL}/${made}`;
    return (
      <Dialog key="made" title="Your link is ready" onClose={onClose}>
        <div className="flex flex-col gap-6 sm:flex-row-reverse sm:items-center">
          {/* eslint-disable-next-line @next/next/no-img-element -- drawn by the API for this link; nothing to optimise */}
          <img src={`${API_URL}/api/v1/url/qr/${made}?size=300`} alt="QR code for your link" width={150} height={150} className="rounded-md border bg-white" />
          <div className="flex min-w-0 flex-1 flex-col items-start gap-5">
            <p className="text-2xl font-semibold wrap-anywhere">{address.replace(/^https?:\/\//, "")}</p>
            <div className="flex flex-wrap gap-2">
              <CopyButton variant="signal" autoFocus onCopy={() => copy(address)}>Copy link</CopyButton>
              <DownloadQrButton shortId={made} />
              <ShareButton url={address} />
              <OpenButton url={address} />
            </div>
            <button type="button" className="py-1 underline underline-offset-4" onClick={() => setMade(undefined)}>Make another</button>
          </div>
        </div>
      </Dialog>
    );
  }

  return (
    <Dialog key="new" title="New link" onClose={onClose}>
      <form onSubmit={onSubmit} className="flex flex-col gap-5">
        <Field label="Where it goes" name="longUrl" placeholder="example.com/page" inputMode="url" autoComplete="off" required />
        <Field label="Title" name="title" hint="Leave it empty to use the page's own title" maxLength={100} autoComplete="off" />
        <Field label="Short name" name="customAlias" hint="3–20 letters, numbers or hyphens. Leave it empty and we'll pick one" minLength={3} maxLength={20} placeholder="my-link" autoComplete="off" />
        {/* What people most often set is in view; what fewer people use is one click away (owner, 8 Dec: hidden read as removed) */}
        <div className="grid gap-x-3 gap-y-5 sm:grid-cols-2">
          <Field label="Stops working after" name="expiryDays" hint="In days, up to 365. Empty: never" type="number" min={1} max={365} />
          <AccessCodeField hint="People need it to open the link" />
        </div>
        <Field label="Tags" name="tags" hint="Put a comma between them" autoComplete="off" />
        <details>
          <summary className="cursor-pointer py-1 underline underline-offset-4">Campaign tracking (UTM)</summary>
          <div className="mt-4 flex flex-col gap-5">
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
