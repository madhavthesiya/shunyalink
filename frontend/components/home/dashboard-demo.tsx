"use client";

import { useState } from "react";
import { EXAMPLE_LINKS } from "@/components/home/example-links";
import { LinksScreen, menuItem } from "@/components/links/links-screen";
import { Button } from "@/components/ui/button";

/** The real dashboard screen, with example links. */
export function DashboardDemo({ className }: { className?: string }) {
  const [selected, setSelected] = useState(EXAMPLE_LINKS[1]);
  const [search, setSearch] = useState("");
  const found = EXAMPLE_LINKS.filter((link) => `${link.title} ${link.shortId} ${link.tags}`.toLowerCase().includes(search.trim().toLowerCase()));

  return (
    <LinksScreen className={className} links={found} selected={selected} onSelect={setSelected} search={search} onSearch={setSearch}
      action={<Button asChild variant="signal" className="h-10 px-3.5"><a href="#tools">New link</a></Button>}
      menu={["Links", "Bio page", "Coding profile", "Settings"].map((name, i) => (
        <span key={name} aria-current={i === 0 ? "page" : undefined} className={menuItem}>{name}</span>
      ))} />
  );
}
