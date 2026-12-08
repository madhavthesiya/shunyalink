"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { BIO_COLOUR, BioPage } from "@/components/bio/bio-page";
import { copy, CopyButton } from "@/components/copy-button";
import { BioLinks } from "@/components/dashboard/bio-links";
import { Field, FormError } from "@/components/form";
import { Button } from "@/components/ui/button";
import { useDebounced } from "@/hooks/use-debounced";
import { useBioLinks, useProfile } from "@/hooks/use-links";
import { useSubmit } from "@/hooks/use-submit";
import { api, type Schema } from "@/lib/api";
import { asPublic } from "@/lib/links";
import { cn } from "@/lib/utils";

type Profile = Schema<"ProfileResponse">;

const COLOURS = { Green: BIO_COLOUR, Orange: "#d63a08", Peach: "#f7b690", Blue: "#1d4ed8", Wine: "#7a1f3d", Yellow: "#f2c230", Black: "#111111" };
const HANDLES = [["githubUsername", "GitHub"], ["leetcodeUsername", "LeetCode"], ["codeforcesUsername", "Codeforces"], ["codeChefHandle", "CodeChef"], ["atCoderHandle", "AtCoder"]] as const;

export default function BioEditor() {
  const { data: saved, error, refetch } = useProfile();
  if (saved) return <Editor saved={saved} />;
  return error
    ? <div role="alert" className="flex flex-col items-start gap-4 p-8"><p>{error.message}</p><Button variant="outline" onClick={() => refetch()}>Load it again</Button></div>
    : <div role="status" aria-label="Loading your page" className="m-8 h-72 animate-pulse rounded-md bg-muted" />;
}

function Editor({ saved }: { saved: Profile }) {
  const client = useQueryClient();
  const [changes, setChanges] = useState<Profile>({});
  const profile = { ...saved, ...changes };
  const { visible } = useBioLinks();
  const set = (name: keyof Profile) => (event: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) =>
    setChanges({ ...changes, [name]: name === "username" ? event.target.value.toLowerCase().replace(/[^a-z0-9_]/g, "") : event.target.value });

  const wanted = useDebounced(profile.username ?? "");
  const isNewName = wanted.length >= 3 && wanted !== saved.username;
  const { data: name } = useQuery({
    queryKey: ["username", wanted],
    queryFn: () => api<{ available: boolean }>(`/api/v1/profile/username-check?username=${wanted}`, { auth: true }),
    enabled: isNewName,
  });

  const form = useSubmit(async () => {
    await api("/api/v1/profile/settings", { method: "POST", auth: true, json: changes });
    await client.invalidateQueries({ queryKey: ["profile"] });
    setChanges({});
  });
  const picture = useSubmit();
  const upload = (event: React.ChangeEvent<HTMLInputElement>) => {
    const [file] = event.target.files ?? [];
    const body = new FormData();
    body.append("file", file);
    if (file) picture.run(async () => {
      await api("/api/v1/profile/picture", { method: "POST", auth: true, form: body });
      await client.invalidateQueries({ queryKey: ["profile"] });
    });
  };
  const hasChanges = Object.keys(changes).length > 0;
  const colour = profile.themeColor || BIO_COLOUR;

  return (
    <div className="grid w-full max-w-6xl gap-x-14 px-4 py-8 sm:px-8 @5xl:grid-cols-[minmax(0,1fr)_24rem]">
      <div className="min-w-0">
        <div className="mb-8 flex flex-wrap items-center justify-between gap-4">
          <h1 className="display text-4xl">Bio page</h1>
          {saved.username && (
            <div className="flex gap-2">
              <CopyButton className="h-10 px-4" onCopy={() => copy(`${location.origin}/@${saved.username}`)}>Copy its address</CopyButton>
              <Button variant="outline" asChild className="h-10 px-4"><a href={`/@${saved.username}`} target="_blank">Open it</a></Button>
            </div>
          )}
        </div>

        <h2 className="mb-3 text-xl font-semibold">Links on it</h2>
        <BioLinks />

        <h2 className="mt-12 mb-4 text-xl font-semibold">About you</h2>
        {/* the margin keeps a focused field clear of the Save bar */}
        <form onSubmit={form.onSubmit} className="flex flex-col gap-5 [&_*]:scroll-mb-24">
          <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
            {/* eslint-disable-next-line @next/next/no-img-element -- stored by an image service, already small */}
            {saved.profilePictureUrl && <img src={saved.profilePictureUrl} alt="" width={64} height={64} className="size-16 rounded-full object-cover" />}
            <label className="cursor-pointer py-2 font-semibold underline underline-offset-4 has-focus-visible:outline-3">
              {picture.busy ? "Uploading…" : saved.profilePictureUrl ? "Change the picture" : "Add a picture"}
              <input type="file" accept="image/jpeg,image/png,image/webp" className="sr-only" onChange={upload} disabled={picture.busy} />
            </label>
            <span className="text-sm text-muted-foreground">JPEG, PNG or WebP, up to 5 MB</span>
          </div>
          <FormError>{picture.error}</FormError>
          <Field label="Name" value={profile.name ?? ""} onChange={set("name")} maxLength={100} autoComplete="name" required />
          <div>
            <Field label="Address of your page" value={profile.username ?? ""} onChange={set("username")} minLength={3} maxLength={30} autoComplete="off" spellCheck={false} required
              hint={`${typeof location === "undefined" ? "" : location.host}/@${profile.username || "your-name"}`} />
            <p role="status" className="text-sm font-semibold">{isNewName && wanted === profile.username && name ? (name.available ? "This one is free." : "Someone else has this one.") : ""}</p>
          </div>
          <label className="flex flex-col gap-1.5 font-semibold">
            A few words about you
            <textarea value={profile.bioText ?? ""} onChange={set("bioText")} maxLength={500} rows={3} className="rounded-md border-[1.5px] border-input bg-card px-3 py-2.5 text-base font-normal" />
          </label>
          <fieldset>
            <legend className="mb-2 font-semibold">Colour</legend>
            <div className="flex flex-wrap items-center gap-2.5">
              {Object.entries(COLOURS).map(([name, value]) => (
                <button key={value} type="button" aria-label={name} aria-pressed={colour === value} onClick={() => setChanges({ ...changes, themeColor: value })}
                  className={cn("size-11 rounded-full border", colour === value && "ring-3 ring-foreground ring-offset-3 ring-offset-card")} style={{ background: value }} />
              ))}
              <label className="ml-2 flex items-center gap-2">Other <input type="color" value={colour} onChange={set("themeColor")} className="h-11 w-14 cursor-pointer rounded-md border border-input bg-card p-1" /></label>
            </div>
          </fieldset>
          <fieldset className="mt-7">
            <legend className="text-xl font-semibold">Coding accounts</legend>
            <p className="mt-1 mb-4 text-muted-foreground">
              Your names there. They make your coding profile
              {saved.username && <>, at <a href={`/cp/@${saved.username}`} target="_blank" className="text-foreground underline underline-offset-4">/cp/@{saved.username}</a></>}
              , and a card on this page.
            </p>
            <div className="grid gap-5 sm:grid-cols-2">
              {HANDLES.map(([key, label]) => <Field key={key} label={label} value={profile[key] ?? ""} onChange={set(key)} autoComplete="off" spellCheck={false} placeholder="Your name there" />)}
            </div>
          </fieldset>
          <FormError>{form.error}</FormError>
          {/* Nothing to save: no button to press, just the fact. Changes: the bar stays in view until they're saved or undone */}
          <div className={cn("flex min-h-16 flex-wrap items-center gap-x-4 gap-y-2 bg-card py-3", hasChanges && "sticky bottom-0 border-t")}>
            {hasChanges && <Button type="submit" variant="signal" size="lg" disabled={form.busy}>{form.busy ? "Saving…" : "Save"}</Button>}
            {hasChanges && !form.busy && <Button type="button" variant="outline" size="lg" onClick={() => setChanges({})}>Undo the changes</Button>}
            <span role="status" className={hasChanges ? "text-muted-foreground" : "font-semibold text-safe-ink"}>{hasChanges ? "You have changes that aren't saved." : "Everything is saved."}</span>
          </div>
        </form>
      </div>

      <div className="mt-12 @5xl:sticky @5xl:top-8 @5xl:mt-0 @5xl:self-start">
        <p className="mb-3 text-muted-foreground">What visitors see on a phone</p>
        {/* A phone's outline, 360 px inside like the narrowest phones we test */}
        <div className="mx-auto w-fit rounded-[2.5rem] bg-foreground p-2.5">
          <div inert className="h-[40rem] w-[min(22.5rem,calc(100vw-4.25rem))] overflow-hidden rounded-[2rem] bg-background *:min-h-[40rem]">
            <BioPage profile={{ ...profile, links: visible.map(asPublic) }} />
          </div>
        </div>
      </div>
    </div>
  );
}
