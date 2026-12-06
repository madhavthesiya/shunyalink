"use client";

import { useState } from "react";
import { toast } from "sonner";
import { EXAMPLE_LINKS, exampleSecurity } from "@/components/home/example-links";
import { AppFrame, MENU, menuItem } from "@/components/links/app-frame";
import { LinkPanel } from "@/components/links/link-panel";
import { SummaryBar } from "@/components/links/link-summary";
import { LinksScreen } from "@/components/links/links-screen";
import { summarize } from "@/lib/links";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

const explain = () => void toast("This is an example link. Sign up to manage your own.");

/** The real dashboard screens, with example links. */
export function DashboardDemo({ className }: { className?: string }) {
  const [open, setOpen] = useState(EXAMPLE_LINKS[1]);
  const [search, setSearch] = useState("");
  const found = EXAMPLE_LINKS.filter((link) => `${link.title} ${link.shortId} ${link.tags}`.toLowerCase().includes(search.trim().toLowerCase()));

  return (
    <AppFrame className={cn("overflow-hidden rounded-xl border", className)}
      menu={MENU.map(({ name }, i) => <span key={name} aria-current={i === 0 ? "page" : undefined} className={menuItem}>{name}</span>)}>
      <LinksScreen links={found} openId={open.shortId} onOpen={setOpen} onCopy={explain} search={search} onSearch={setSearch}
        summary={<SummaryBar summary={summarize(EXAMPLE_LINKS)} />}
        action={<Button asChild variant="signal" className="h-10 px-3.5"><a href="#tools">New link</a></Button>}
        panel={<LinkPanel link={open} security={exampleSecurity(open)} onCopy={explain} onAction={explain} />}>
        {found.length ? undefined : <p className="px-4 py-8 text-muted-foreground">No links match. Try another word.</p>}
      </LinksScreen>
    </AppFrame>
  );
}

export const PanelDemo = () => <div className="surface rounded-xl border sm:p-2"><LinkPanel link={EXAMPLE_LINKS[0]} security={exampleSecurity(EXAMPLE_LINKS[0])} onCopy={explain} onAction={explain} /></div>;
