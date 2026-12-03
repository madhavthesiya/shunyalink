import { LogOut } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Wordmark } from "@/components/brand/wordmark";
import { ThemeToggle } from "@/components/theme-toggle";

export function DashboardHeader({
  userName,
  totalUrls,
  onViewProfile,
  onLogout,
}: {
  userName: string;
  totalUrls: number;
  onViewProfile: () => void;
  onLogout: () => void;
}) {
  return (
    <header className="sticky top-0 z-50 border-b-3 bg-background">
      <div className="mx-auto flex min-h-16 max-w-6xl items-center justify-between gap-2 px-4 sm:px-6">
        <Wordmark />
        <div className="flex shrink-0 items-center gap-1 sm:gap-3">
          <p className="hidden text-right text-sm leading-tight md:block">
            <span className="block font-semibold">{userName}</span>
            {totalUrls} link{totalUrls !== 1 ? "s" : ""}
          </p>
          <Button variant="outline" className="hidden sm:inline-flex" onClick={onViewProfile}>View profile</Button>
          <ThemeToggle />
          <Button variant="ghost" size="icon" onClick={onLogout} aria-label="Log out"><LogOut aria-hidden /></Button>
        </div>
      </div>
    </header>
  );
}
