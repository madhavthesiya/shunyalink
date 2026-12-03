"use client";

import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { AccessCodeField } from "@/components/dashboard/access-code-field";
import { Field, FormError } from "@/components/form";
import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { useSubmit } from "@/hooks/use-submit";
import { api } from "@/lib/api";
import { splitTags, type LinkData } from "@/lib/links";

export function EditLink({ link, onClose }: { link: LinkData; onClose: () => void }) {
  const client = useQueryClient();
  const [code, setCode] = useState<string>();
  const path = `/api/v1/url/${link.shortId}`;
  const { busy, error, run, onSubmit } = useSubmit(async (form) => {
    const typed = form.get("password")?.toString().trim() ?? "";
    const password = form.has("removePassword") ? "" : typed && typed !== code ? typed : undefined; // "" removes it, undefined leaves it alone
    await api(`${path}/metadata`, { method: "PATCH", auth: true, json: { title: form.get("title")?.toString().trim(), password } });
    await api(`${path}/tags`, { method: "PATCH", auth: true, json: { tags: splitTags(form.get("tags")?.toString()) } });
    await Promise.all([client.invalidateQueries({ queryKey: ["links"] }), client.invalidateQueries({ queryKey: ["link", link.shortId] })]);
    onClose();
  });

  const showPassword = () => run(async () => {
    const { password } = await api<{ password: string | null }>(`${path}/reveal-password`, { auth: true });
    if (!password) throw new Error("This password was saved by an older version and can't be shown. Type a new one to replace it.");
    setCode(password);
  });

  return (
    <Dialog title="Edit link" onClose={onClose}>
      <form onSubmit={onSubmit} className="flex flex-col gap-5">
        <Field label="Title" name="title" defaultValue={link.title ?? ""} maxLength={100} autoComplete="off" />
        <Field label="Tags" name="tags" hint="Put a comma between them" defaultValue={link.tags?.join(", ")} autoComplete="off" />
        <AccessCodeField key={code} defaultValue={code}
          hint={!link.passwordProtected ? "People need it to open the link" : "This link has a password. Type a new one to replace it"} />
        {link.passwordProtected && (
          <div className="flex flex-wrap items-center justify-between gap-3">
            <label className="flex items-center gap-2.5 py-2"><input type="checkbox" name="removePassword" className="size-5 accent-foreground" /> Remove the password</label>
            {!code && <button type="button" onClick={showPassword} disabled={busy} className="py-2 underline underline-offset-4">Show the current one</button>}
          </div>
        )}
        <FormError>{error}</FormError>
        <Button type="submit" variant="signal" disabled={busy} className="h-12">{busy ? "Saving…" : "Save"}</Button>
      </form>
    </Dialog>
  );
}
