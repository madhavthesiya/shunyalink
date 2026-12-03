import Link from "next/link";
import { Sign } from "@/components/brand/sign";
import type { Schema } from "@/lib/api";
import { Button } from "@/components/ui/button";

/** What a new person sees instead of an empty list. */
export function FirstSteps({ profile, onNew }: { profile?: Schema<"ProfileResponse">; onNew: () => void }) {
  const steps = [
    { name: "Confirm your email", done: profile?.emailVerified, text: "Open the message we sent you. You can make links after that." },
    { name: "Make your first link", text: "Paste an address. We refuse the ones known to be dangerous.", action: <Button variant="signal" onClick={onNew}>New link</Button> },
    { name: "Choose your page's address", done: !!profile?.username, text: "Your bio page shows the links you pick, in one place.", action: <Button variant="outline" asChild><Link href="/dashboard/bio">Set it up</Link></Button> },
  ];
  return (
    <div className="px-4 py-8 sm:px-8">
      <h3 className="text-2xl font-semibold">Start here</h3>
      <ol className="mt-4 max-w-xl">
        {steps.map(({ name, done, text, action }) => (
          <li key={name} className="flex gap-4 border-b py-5 last:border-0">
            {done ? <Sign name="safe" className="mt-1 size-5 shrink-0 text-safe" /> : <span className="mt-1 size-5 shrink-0 rounded-full border-[1.5px] border-foreground" />}
            <div className="flex flex-col items-start gap-1">
              <p className="text-lg font-semibold">{name}{done && <span className="sr-only"> (done)</span>}</p>
              {!done && <><p className="text-muted-foreground">{text}</p>{action && <div className="mt-2">{action}</div>}</>}
            </div>
          </li>
        ))}
      </ol>
    </div>
  );
}
