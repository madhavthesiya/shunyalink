"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { copy } from "@/components/copy-button";
import { EditLink } from "@/components/dashboard/edit-link";
import { FirstSteps } from "@/components/dashboard/first-steps";
import { ImportLinks } from "@/components/dashboard/import-links";
import { NewLink } from "@/components/dashboard/new-link";
import { LinkPanel, type LinkAction } from "@/components/links/link-panel";
import { SummaryBar } from "@/components/links/link-summary";
import { LinksScreen } from "@/components/links/links-screen";
import { Button } from "@/components/ui/button";
import { useDebounced } from "@/hooks/use-debounced";
import { useCheckNow, useDeleteLinks, useLeaving, useLink, useLinkSummary, useLinks, useProfile, useSecurity, useShowOnBio, type LinkOrder } from "@/hooks/use-links";
import { download } from "@/lib/download";
import { lastDays, type LinkData } from "@/lib/links";
import { API_URL } from "@/lib/site";

const quiet = "py-1 underline underline-offset-4 disabled:no-underline disabled:opacity-50";
const tool = "h-9 px-3";

/** The open link is part of the address, so a phone's back button closes it. */
const show = (shortId?: string) => history.pushState(null, "", shortId ? `?link=${encodeURIComponent(shortId)}` : "/dashboard");

function Links() {
  const router = useRouter();
  const openId = useSearchParams().get("link") ?? undefined;
  const [search, setSearch] = useState("");
  const settled = useDebounced(search.trim());
  const [onlyBlocked, setOnlyBlocked] = useState(false);
  const [order, setOrder] = useState<LinkOrder>("newest");
  const [place, setPlace] = useState({ search: "", page: 0 });
  const page = place.search === settled ? place.page : 0; // a new search starts at its first page
  // A dialog keeps the link it was opened for: the list can change under it
  const [dialog, setDialog] = useState<{ name: "new" | "edit" | "import"; link?: LinkData }>();
  const [picked, setPicked] = useState<string[]>();
  const searchBox = useRef<HTMLInputElement>(null);

  const list = useLinks(settled, page, onlyBlocked, order);
  const summary = useLinkSummary().data;
  const leaving = useLeaving();
  const links = (list.data?.content ?? []).filter((link) => !leaving.includes(link.shortId ?? ""));
  const { totalPages = 0, totalElements = 0 } = list.data ?? {};
  const profile = useProfile().data;
  const deleteLinks = useDeleteLinks();
  const showOnBio = useShowOnBio();
  const checkNow = useCheckNow();

  const shownId = openId && !leaving.includes(openId) ? openId : links[0]?.shortId; // a wide screen has room for one anyway
  const inList = links.find((link) => link.shortId === shownId);
  const detail = useLink(shownId);
  const security = useSecurity(shownId);
  const found = detail.data || inList;
  // The list is fresher: it refreshes by itself
  const link: LinkData | undefined = found && { ...found, ...inList, timeSeries: lastDays(30, detail.data?.timeSeries), countries: detail.data?.countries };

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      const typing = event.target instanceof Element && event.target.closest("input, textarea, select, [role=dialog]");
      if (typing || event.ctrlKey || event.metaKey || event.altKey) return;
      if (event.key === "/") searchBox.current?.focus();
      else if (event.key === "n") setDialog({ name: "new" });
      else return;
      event.preventDefault(); // or the key is typed into the box it opens
    };
    addEventListener("keydown", onKey);
    return () => removeEventListener("keydown", onKey);
  }, []);

  const remove = (shortIds: string[]) => {
    deleteLinks(shortIds);
    setPicked(undefined);
    if (openId) show();
  };

  const act = (action: LinkAction) => {
    if (!link?.shortId) return;
    if (action === "bio") showOnBio.mutate({ shortId: link.shortId, showOnBio: !link.showOnBio });
    else if (action === "check") checkNow.mutate(link.shortId);
    else if (action === "delete") remove([link.shortId]);
    else if (action === "stats") router.push(`/dashboard/insights/${link.shortId}`);
    else setDialog({ name: action, link });
  };

  const onCopy = ({ shortId }: LinkData) => copy(`${API_URL}/${shortId}`);
  const onOpen = ({ shortId = "" }: LinkData) =>
    picked ? setPicked(picked.includes(shortId) ? picked.filter((id) => id !== shortId) : [...picked, shortId]) : show(shortId);

  const instead = list.isPending ? (
    <div role="status" aria-label="Loading your links">{[60, 45, 70, 50, 55].map((width) => <div key={width} className="border-b px-4 py-5"><div className="h-6 animate-pulse rounded-xs bg-muted" style={{ width: `${width}%` }} /></div>)}</div>
  ) : list.isError && !list.data ? (
    <div role="alert" className="flex flex-col items-start gap-4 px-4 py-8"><p>{list.error.message}</p><Button variant="outline" onClick={() => list.refetch()}>Load it again</Button></div>
  ) : links.length ? undefined : settled || onlyBlocked ? (
    <p className="px-4 py-8 text-muted-foreground">{onlyBlocked ? "No blocked links here." : "No links match. Try another word."}</p>
  ) : (
    <FirstSteps profile={profile} onNew={() => setDialog({ name: "new" })} />
  );

  return (
    <>
      <h1 className="sr-only">Your links</h1>
      <div className="flex-1">
        <LinksScreen links={links} openId={shownId} onOpen={onOpen} onCopy={onCopy} picked={picked} search={search} onSearch={setSearch} searchRef={searchBox} narrow={openId && link ? "link" : "list"}
          action={<Button variant="signal" className="h-10 px-3.5" onClick={() => setDialog({ name: "new" })}>New link</Button>}
          summary={summary && <SummaryBar summary={summary} onlyBlocked={onlyBlocked} onToggleBlocked={() => { setOnlyBlocked(!onlyBlocked); setPlace({ search: settled, page: 0 }); }} />}
          tools={picked ? (
            <>
              <Button variant="destructive" className={tool} disabled={!picked.length} onClick={() => remove(picked)}>Delete {picked.length === 1 ? "1 link" : `${picked.length} links`}</Button>
              <Button variant="outline" className={tool} onClick={() => setPicked(undefined)}>Cancel</Button>
            </>
          ) : (
            <>
              {links.length > 0 && <Button variant="outline" className={tool} onClick={() => setPicked([])}>Select</Button>}
              <Button variant="outline" className={tool} onClick={() => setDialog({ name: "import" })}>Import</Button>
              {links.length > 0 && <Button variant="outline" className={tool} onClick={() => download("/api/v1/url/export/csv", "shunyalink-links.csv").catch((error) => toast.error(error.message))}>Export</Button>}
              {(links.length > 1 || order !== "newest") && (
                <label className="ml-auto flex items-center gap-2 text-muted-foreground">
                  <span className="sr-only @lg:not-sr-only">Order</span>
                  <select value={order} onChange={(e) => { setOrder(e.target.value as LinkOrder); setPlace({ search: settled, page: 0 }); }}
                    className="h-9 rounded-md border border-input bg-background px-2 font-semibold text-foreground">
                    <option value="newest">Newest first</option>
                    <option value="clicks">Most clicks</option>
                  </select>
                </label>
              )}
            </>
          )}
          footer={totalPages > 1 && (
            <nav aria-label="Pages" className="flex items-center justify-end gap-4 px-4 py-4">
              <button type="button" className={quiet} disabled={page === 0} onClick={() => setPlace({ search: settled, page: page - 1 })}>{order === "newest" ? "Newer" : "Previous"}</button>
              <span className="text-muted-foreground">{page * 20 + 1}–{Math.min((page + 1) * 20, totalElements)} of {totalElements}</span>
              <button type="button" className={quiet} disabled={page >= totalPages - 1} onClick={() => setPlace({ search: settled, page: page + 1 })}>{order === "newest" ? "Older" : "Next"}</button>
            </nav>
          )}
          panel={link && (
            <>
              <button type="button" className="px-5 pt-5 underline underline-offset-4 @3xl:hidden" onClick={() => show()}>All links</button>
              <LinkPanel link={link} security={security.isError ? null : security.data} loading={detail.isPending} onCopy={onCopy} onAction={act} />
            </>
          )}>
          {instead}
        </LinksScreen>
      </div>
      {dialog?.name === "new" && <NewLink onClose={() => setDialog(undefined)} onMade={(shortId) => { setSearch(""); show(shortId); }} />}
      {dialog?.name === "import" && <ImportLinks onClose={() => setDialog(undefined)} />}
      {dialog?.name === "edit" && dialog.link && <EditLink link={dialog.link} onClose={() => setDialog(undefined)} />}
    </>
  );
}

export default function DashboardPage() {
  return <Suspense><Links /></Suspense>;
}
