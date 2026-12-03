import { Mark } from "@/components/brand/mark";
import { LinkPanel } from "@/components/links/link-panel";
import { StateChip } from "@/components/links/link-state";
import { linkState, type LinkData } from "@/lib/links";
import { cn } from "@/lib/utils";

/**
 * The dashboard's main screen: menu, list, and the selected link. It holds no data of its own. The home page gives it example
 * links, so what visitors see there is the product itself.
 */
export function LinksScreen({ links, selected, onSelect, search, onSearch, action, menu, className }: {
  links: LinkData[];
  selected?: LinkData;
  onSelect: (link: LinkData) => void;
  search: string;
  onSearch: (text: string) => void;
  action: React.ReactNode;
  menu: React.ReactNode;
  className?: string;
}) {
  return (
    <div className={cn("surface @container overflow-hidden rounded-xl border", className)}>
      <div className="grid @3xl:grid-cols-[minmax(0,1fr)_21rem] @5xl:grid-cols-[10.5rem_minmax(0,1fr)_23rem]">
        <div className="deep hidden flex-col gap-0.5 px-2.5 py-5 @5xl:flex">
          <Mark className="mb-4 ml-2.5 size-8" />
          {menu}
        </div>
        <div className="min-w-0">
          <div className="flex items-center gap-2.5 border-b px-4 py-3">
            <h2 className="mr-auto text-xl font-semibold">Links</h2>
            <input type="search" aria-label="Search your links" placeholder="Search" value={search} onChange={(e) => onSearch(e.target.value)}
              className="h-10 w-28 min-w-0 rounded-md border border-input bg-transparent px-3 placeholder:text-muted-foreground @lg:w-40" />
            {action}
          </div>
          <ul>
            {links.map((link) => {
              const state = linkState(link);
              return (
                <li key={link.shortId} className="border-b last:border-0">
                  <button type="button" aria-pressed={link.shortId === selected?.shortId} onClick={() => onSelect(link)}
                    className="grid w-full grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 px-4 py-3 text-left -outline-offset-3 hover:bg-muted aria-pressed:bg-muted @lg:grid-cols-[minmax(0,1fr)_3.5rem_9rem]">
                    <span className="min-w-0">
                      <span className="block truncate font-semibold">{link.title || link.shortId}</span>
                      <span className="block truncate text-[0.95rem] text-muted-foreground">/{link.shortId}</span>
                    </span>
                    <span className="hidden text-right tabular-nums @lg:block">
                      {(link.clickCount ?? 0).toLocaleString("en-IN")}<span className="sr-only"> clicks</span>
                    </span>
                    <span className="justify-self-end">{state && <StateChip state={state} />}</span>
                  </button>
                </li>
              );
            })}
          </ul>
          {!links.length && <p className="px-4 py-8 text-muted-foreground">No links match. Try another word.</p>}
        </div>
        {selected && <LinkPanel link={selected} className="border-t @3xl:border-t-0 @3xl:border-l" />}
      </div>
    </div>
  );
}

export const menuItem = "rounded-md px-3 py-2 aria-[current=page]:bg-deep-ink/15 aria-[current=page]:font-semibold";
