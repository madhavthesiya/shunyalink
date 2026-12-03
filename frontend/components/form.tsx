"use client";

import { useId, useState } from "react";
import { cn } from "@/lib/utils";

const input = "h-12 w-full min-w-0 rounded-md border-[1.5px] border-input bg-card px-3 text-base placeholder:text-muted-foreground disabled:opacity-50";

type FieldProps = React.ComponentProps<"input"> & { label: string; hint?: string };

export function Field({ label, hint, className, children, ...props }: FieldProps) {
  const id = useId();
  return (
    <div className={cn("flex flex-col gap-1.5", className)}>
      <label htmlFor={id} className="font-semibold">{label}</label>
      <div className="relative">
        <input id={id} aria-describedby={hint && `${id}-hint`} {...props} className={cn(input, children && "pr-20")} />
        {children}
      </div>
      {hint && <p id={`${id}-hint`} className="text-sm text-muted-foreground">{hint}</p>}
    </div>
  );
}

export function PasswordField(props: FieldProps) {
  const [shown, setShown] = useState(false);
  return (
    <Field {...props} type={shown ? "text" : "password"}>
      <button type="button" onClick={() => setShown(!shown)} aria-label={shown ? "Hide password" : "Show password"}
        className="absolute inset-y-0 right-0 px-3 text-sm font-semibold underline underline-offset-4">
        {shown ? "Hide" : "Show"}
      </button>
    </Field>
  );
}

/** Announced by screen readers the moment it appears. The words carry the meaning, not the colour. */
export function FormError({ children }: { children: string }) {
  return <div role="alert" className="empty:absolute">{children && <p className="rounded-md bg-blocked-wash px-4 py-3 font-semibold text-blocked-ink">{children}</p>}</div>;
}
