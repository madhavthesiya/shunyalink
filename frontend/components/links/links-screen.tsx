import { ArrowRight } from "lucide-react";
import { CopyButton } from "@/components/copy-button";
import { StateChip } from "@/components/links/link-state";
import { linkState, madeOn, siteOf, withoutScheme, type LinkData } from "@/lib/links";
import { API_URL } from "@/lib/site";
import { cn } from "@/lib/utils";

const ROW = "grid-cols-[2.5rem_minmax(0,1fr)_auto] @lg:grid-cols-[2.5rem_minmax(0,1fr)_4rem_9rem] @7xl:grid-cols-[2.5rem_minmax(0,1fr)_6rem_4rem_9rem]";
const SHORT = withoutScheme(API_URL);

/**
 * The dashboard's main screen: the list, and beside it the open link. It holds no data of its own.
 */
export function LinksScreen({ links, openId, onOpen, onCopy, picked, search, onSearch, searchRef, action, summary, tools, footer, panel, narrow, children }: {
  links: LinkData[];
  openId?: string;
  onOpen: (link: LinkData) => void;
  onCopy: (link: LinkData) => Promise<boolean> | void;
  /** While several links are being picked: the picked ones. `onOpen` then picks. */
  picked?: string[];
  search: string;
  onSearch: (text: string) => void;
  searchRef?: React.Ref<HTMLInputElement>;
  action: React.ReactNode;
  /** How all the links stand, above the list. */
  summary?: React.ReactNode;
  /** Buttons that act on the list, in a row above it. */
  tools?: React.ReactNode;
  footer?: React.ReactNode;
  panel: React.ReactNode;
  /** What a narrow screen has room for. Left out: both, one after the other. */
  narrow?: "list" | "link";
  /** Shown in place of the list: loading, empty, or an error. */
  children?: React.ReactNode;
}) {
  return (
    <div className="grid h-full @3xl:grid-cols-[minmax(0,1fr)_21rem] @5xl:grid-cols-[minmax(0,1fr)_23rem] @7xl:grid-cols-[minmax(0,1fr)_28rem]">
      <div className={cn("min-w-0", narrow === "link" && "hidden @3xl:block")}>
        <div className="flex items-center gap-2.5 border-b px-4 py-3">
          <h2 className="mr-auto text-xl font-semibold">Links</h2>
          <input ref={searchRef} type="search" aria-label="Search your links" placeholder="Search" value={search} onChange={(e) => onSearch(e.target.value)}
            className="h-10 w-28 min-w-0 rounded-md border border-input bg-transparent px-3 placeholder:text-muted-foreground @lg:w-40 @7xl:w-64" />
          {action}
        </div>
        {summary}
        {(tools || (!children && links.length > 0)) && (
          <div className="flex flex-wrap items-center gap-2 px-4 pt-3 pb-2">
            {tools}
            {!children && links.length > 0 && (
              <div aria-hidden className={cn("hidden w-full gap-x-4 pt-2 pr-1 text-[0.95rem] text-muted-foreground @lg:grid", ROW, !picked && "pr-[3.25rem]")}>
                <span className="col-span-2">Link</span><span className="hidden @7xl:block">Made</span><span className="text-right">Clicks</span><span className="justify-self-end">Safety</span>
              </div>
            )}
          </div>
        )}
        {children ?? (
          <ul className="border-t">
            {links.map((link) => {
              const state = linkState(link);
              const isPicked = picked?.includes(link.shortId ?? "");
              const name = link.title || link.shortId || "";
              return (
                <li key={link.shortId} className={cn("flex items-center border-b hover:bg-muted", (picked ? isPicked : link.shortId === openId) && (narrow && !picked ? "@3xl:bg-muted" : "bg-muted"))}>
                  <button type="button" {...(picked ? { role: "checkbox", "aria-checked": isPicked } : { "aria-pressed": link.shortId === openId })} onClick={() => onOpen(link)}
                    className={cn("grid min-w-0 flex-1 items-center gap-x-4 gap-y-1 py-3 pr-1 pl-4 text-left -outline-offset-3 @lg:gap-y-0", ROW)}>
                    {picked ? (
                      <span aria-hidden className="row-span-2 grid size-10 place-items-center @lg:row-span-1">
                        <span className={cn("grid size-5 place-items-center rounded-xs border-[1.5px] border-foreground text-sm leading-none", isPicked && "bg-foreground text-background")}>{isPicked && "✓"}</span>
                      </span>
                    ) : (
                      <span aria-hidden className="row-span-2 grid size-10 place-items-center rounded-md border bg-background text-[1.0625rem] font-extrabold uppercase @lg:row-span-1">{[...name][0]}</span>
                    )}
                    {/* On a phone the title gets the whole width; the safety label moves down beside the site */}
                    <span className="contents @lg:block @lg:min-w-0">
                      <span className="col-span-2 block truncate font-semibold">{name}</span>
                      {/* The short address is what people copy and share, so every row shows it; where it goes follows when there's room */}
                      <span className="flex min-w-0 items-center gap-1.5 text-[0.95rem] text-muted-foreground">
                        <span className="truncate font-medium text-foreground/85">{SHORT}/{link.shortId}</span>
                        {siteOf(link.longUrl) && (
                          <span className="hidden min-w-0 items-center gap-1.5 @lg:flex">
                            <ArrowRight aria-hidden className="size-3.5 shrink-0" /><span className="sr-only">goes to</span>
                            <span className="truncate">{siteOf(link.longUrl)}</span>
                          </span>
                        )}
                      </span>
                    </span>
                    <span className="hidden text-[0.95rem] text-muted-foreground @7xl:block">{madeOn(link.createdAt)}</span>
                    <span className="hidden text-right tabular-nums @lg:block">
                      {(link.clickCount ?? 0).toLocaleString("en-IN")}<span className="sr-only"> clicks</span>
                    </span>
                    <span className="justify-self-end">{state && <StateChip state={state} />}</span>
                  </button>
                  {!picked && <CopyButton onCopy={() => onCopy(link)} name={name} className="mr-2" />}
                </li>
              );
            })}
          </ul>
        )}
        {footer}
      </div>
      <div className={cn("min-w-0 border-t @3xl:border-t-0 @3xl:border-l", narrow === "list" && "hidden @3xl:block", narrow && "border-t-0")}>
        <div className="@3xl:sticky @3xl:top-0 @3xl:max-h-dvh @3xl:overflow-y-auto">{panel}</div>
      </div>
    </div>
  );
}
