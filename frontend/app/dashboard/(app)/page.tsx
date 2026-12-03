"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { copy } from "@/components/copy-button";
import { EditLink } from "@/components/dashboard/edit-link";
import { FirstSteps } from "@/components/dashboard/first-steps";
import { ImportLinks } from "@/components/dashboard/import-links";
import { NewLink } from "@/components/dashboard/new-link";
import { QrCode } from "@/components/dashboard/qr-code";
import { LinkPanel, type LinkAction } from "@/components/links/link-panel";
import { LinksScreen } from "@/components/links/links-screen";
import { Button } from "@/components/ui/button";
import { useDebounced } from "@/hooks/use-debounced";
import { useCheckNow, useDeleteLinks, useLeaving, useLink, useLinks, useProfile, useSecurity, useShowOnBio } from "@/hooks/use-links";
import { download } from "@/lib/download";
import { lastDays, type LinkData } from "@/lib/links";
import { API_URL } from "@/lib/site";

const quiet = "py-1 underline underline-offset-4 disabled:no-underline disabled:opacity-50";

/** The open link is part of the address, so a phone's back button closes it. */
const show = (shortId?: string) => history.pushState(null, "", shortId ? `?link=${encodeURIComponent(shortId)}` : "/dashboard");

function Links() {
  const router = useRouter();
  const openId = useSearchParams().get("link") ?? undefined;
  const [search, setSearch] = useState("");
  const settled = useDebounced(search.trim());
  const [onlyBlocked, setOnlyBlocked] = useState(false);
  const [place, setPlace] = useState({ search: "", page: 0 });
  const page = place.search === settled ? place.page : 0; // a new search starts at its first page
  // A dialog keeps the link it was opened for: the list can change under it
  const [dialog, setDialog] = useState<{ name: "new" | "edit" | "qr" | "import"; link?: LinkData }>();
  const [picked, setPicked] = useState<string[]>();
  const searchBox = useRef<HTMLInputElement>(null);

  const list = useLinks(settled, page, onlyBlocked);
  const blocked = useLinks("", 0, true).data?.totalElements ?? 0;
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
          notice={(blocked > 0 || onlyBlocked) && (
            <p className="flex flex-wrap items-center gap-x-4 border-b bg-blocked-wash px-4 py-2 text-blocked-ink">
              {onlyBlocked ? "Only blocked links are shown." : blocked === 1 ? "1 link is blocked." : `${blocked} links are blocked.`}
              <button type="button" className={quiet} onClick={() => { setOnlyBlocked(!onlyBlocked); setPlace({ search: settled, page: 0 }); }}>{onlyBlocked ? "Show all" : "Show"}</button>
            </p>
          )}
          footer={
            <div className="flex flex-wrap items-center gap-x-5 gap-y-2 px-4 py-4">
              {picked ? (
                <>
                  <Button variant="destructive" className="h-10 px-3.5" disabled={!picked.length} onClick={() => remove(picked)}>Delete {picked.length === 1 ? "1 link" : `${picked.length} links`}</Button>
                  <button type="button" className={quiet} onClick={() => setPicked(undefined)}>Cancel</button>
                </>
              ) : (
                <>
                  {links.length > 0 && <button type="button" className={quiet} onClick={() => setPicked([])}>Pick several</button>}
                  <button type="button" className={quiet} onClick={() => setDialog({ name: "import" })}>Import</button>
                  {links.length > 0 && <button type="button" className={quiet} onClick={() => download("/api/v1/url/export/csv", "shunyalink-links.csv").catch((error) => toast.error(error.message))}>Export</button>}
                </>
              )}
              {totalPages > 1 && (
                <nav aria-label="Pages" className="ml-auto flex items-center gap-4">
                  <button type="button" className={quiet} disabled={page === 0} onClick={() => setPlace({ search: settled, page: page - 1 })}>Newer</button>
                  <span className="text-muted-foreground">{page * 20 + 1}–{Math.min((page + 1) * 20, totalElements)} of {totalElements}</span>
                  <button type="button" className={quiet} disabled={page >= totalPages - 1} onClick={() => setPlace({ search: settled, page: page + 1 })}>Older</button>
                </nav>
              )}
            </div>
          }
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
      {dialog?.name === "qr" && dialog.link?.shortId && <QrCode shortId={dialog.link.shortId} onClose={() => setDialog(undefined)} />}
    </>
  );
}

export default function DashboardPage() {
  return <Suspense><Links /></Suspense>;
}
