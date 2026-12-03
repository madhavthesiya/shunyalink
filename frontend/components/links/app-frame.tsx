import { Mark } from "@/components/brand/mark";
import { cn } from "@/lib/utils";

export const MENU = [
  { name: "Links", href: "/dashboard" },
  { name: "Bio page", href: "/dashboard/bio" },
  { name: "Account", href: "/dashboard/account" },
];
export const menuItem = "rounded-md px-2 py-2 @sm:px-3 whitespace-nowrap aria-[current=page]:bg-deep-ink/15 aria-[current=page]:font-semibold";

/** The dashboard's green menu and the space beside it. On a narrow screen the menu is a bar on top. */
export function AppFrame({ menu, end, className, children }: { menu: React.ReactNode; end?: React.ReactNode; className?: string; children: React.ReactNode }) {
  return (
    <div className={cn("surface @container", className)}>
      <div className="grid min-h-[inherit] grid-rows-[auto_1fr] @5xl:grid-cols-[10.5rem_minmax(0,1fr)] @5xl:grid-rows-1">
        <div className="deep">
          <nav aria-label="Dashboard" className="flex h-full max-h-dvh items-center px-1.5 @sm:gap-1 @sm:px-2.5 py-2 @5xl:sticky @5xl:top-0 @5xl:flex-col @5xl:items-stretch @5xl:gap-0.5 @5xl:py-5">
            <Mark className="mx-2 size-7 shrink-0 @5xl:mx-2.5 @5xl:mb-4 @5xl:size-8" />
            {menu}
            {end && <div className="ml-auto flex @5xl:mt-auto @5xl:ml-0">{end}</div>}
          </nav>
        </div>
        <div className="min-w-0">{children}</div>
      </div>
    </div>
  );
}
