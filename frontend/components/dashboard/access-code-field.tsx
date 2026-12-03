"use client";

import { useState } from "react";
import { Field } from "@/components/form";
import { generateAccessCode } from "@/lib/access-code";

/** A link's password is a code the owner passes on, so it is shown as they type. It can be made for them, so that nobody reuses their own. */
export function AccessCodeField({ hint, defaultValue = "" }: { hint: string; defaultValue?: string }) {
  const [code, setCode] = useState(defaultValue);
  return (
    <Field label="Password for this link" hint={hint} name="password" value={code} onChange={(e) => setCode(e.target.value)} minLength={4} maxLength={20} autoComplete="off" spellCheck={false}>
      <button type="button" onClick={() => setCode(generateAccessCode())} className="absolute inset-y-0 right-0 px-3 text-sm font-semibold underline underline-offset-4">Make one</button>
    </Field>
  );
}
