import { CopyButton } from "@/components/copy-button";
import { StateChip } from "@/components/links/link-state";
import { linkState, type LinkData } from "@/lib/links";
import { cn } from "@/lib/utils";

/**
 * The dashboard's main screen: the list, and beside it the open link. It holds no data of its own. The home page gives it example
 * links, so what visitors see there is the product itself.
 */
export function LinksScreen({ links, openId, onOpen, onCopy, picked, search, onSearch, searchRef, action, notice, footer, panel, narrow, children }: {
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
  notice?: React.ReactNode;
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
        {notice}
        {children ?? (
          <ul>
            {links.map((link) => {
              const state = linkState(link);
              const isPicked = picked?.includes(link.shortId ?? "");
              return (
                <li key={link.shortId} className={cn("flex items-center border-b hover:bg-muted", (picked ? isPicked : link.shortId === openId) && (narrow && !picked ? "@3xl:bg-muted" : "bg-muted"))}>
                  <button type="button" {...(picked ? { role: "checkbox", "aria-checked": isPicked } : { "aria-pressed": link.shortId === openId })} onClick={() => onOpen(link)}
                    className="grid min-w-0 flex-1 grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 py-3 pr-1 pl-4 text-left -outline-offset-3 @lg:grid-cols-[minmax(0,1fr)_3.5rem_9rem]">
                    <span className="flex min-w-0 items-center gap-3">
                      {picked && <span aria-hidden className={cn("grid size-5 shrink-0 place-items-center rounded-xs border-[1.5px] border-foreground text-sm leading-none", isPicked && "bg-foreground text-background")}>{isPicked && "✓"}</span>}
                      <span className="min-w-0">
                        <span className="block truncate font-semibold">{link.title || link.shortId}</span>
                        <span className="block truncate text-[0.95rem] text-muted-foreground">/{link.shortId}</span>
                      </span>
                    </span>
                    <span className="hidden text-right tabular-nums @lg:block">
                      {(link.clickCount ?? 0).toLocaleString("en-IN")}<span className="sr-only"> clicks</span>
                    </span>
                    <span className="justify-self-end">{state && <StateChip state={state} />}</span>
                  </button>
                  {!picked && <CopyButton onCopy={() => onCopy(link)} name={link.title || link.shortId} className="mr-2" />}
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
