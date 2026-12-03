"use client";

import { toast } from "sonner";
import { BioOrder } from "@/components/dashboard/bio-order";
import { Button } from "@/components/ui/button";
import { UserProfileSettings } from "@/components/user-profile-settings";
import { useProfile } from "@/hooks/use-links";

export default function BioPage() {
  const username = useProfile().data?.username;
  return (
    <div className="w-full max-w-5xl px-4 py-8 sm:px-8">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <h1 className="display text-4xl">Bio page</h1>
        {username && (
          <div className="flex gap-2">
            <Button onClick={() => navigator.clipboard.writeText(`${location.origin}/@${username}`).then(() => toast("Address copied"), () => toast.error("Your browser didn't allow copying."))}>Copy its address</Button>
            <Button variant="outline" asChild><a href={`/@${username}`} target="_blank">Open it</a></Button>
          </div>
        )}
      </div>
      <section className="my-8">
        <h2 className="mb-3 text-xl font-semibold">Order of your links</h2>
        <BioOrder />
      </section>
      <UserProfileSettings />
    </div>
  );
}
