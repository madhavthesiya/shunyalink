"use client";

import * as Primitive from "@radix-ui/react-dialog";
import { X } from "lucide-react";
import { Button } from "@/components/ui/button";

/** Open for as long as it is rendered. It fills a phone's screen; on anything wider it is a box in the middle. */
export function Dialog({ title, onClose, children }: { title: string; onClose: () => void; children: React.ReactNode }) {
  return (
    <Primitive.Root open onOpenChange={(open) => !open && onClose()}>
      <Primitive.Portal>
        <Primitive.Overlay className="fixed inset-0 z-50 bg-black/55" />
        <Primitive.Content aria-describedby={undefined}
          onOpenAutoFocus={(event) => {
            const first = (event.currentTarget as HTMLElement).querySelector<HTMLElement>("input, div > button:not([aria-label=Close])"); // not the close button, which comes first
            if (first) event.preventDefault();
            first?.focus();
          }}
          className="surface fixed inset-0 z-50 overflow-y-auto p-5 sm:inset-auto sm:top-1/2 sm:left-1/2 sm:max-h-[calc(100dvh-3rem)] sm:w-[34rem] sm:-translate-1/2 sm:rounded-xl sm:border sm:p-7">
          <div className="mb-5 flex items-center justify-between gap-4">
            <Primitive.Title className="text-2xl font-semibold">{title}</Primitive.Title>
            <Primitive.Close asChild><Button variant="ghost" size="icon" aria-label="Close" className="-mr-2"><X aria-hidden /></Button></Primitive.Close>
          </div>
          {children}
        </Primitive.Content>
      </Primitive.Portal>
    </Primitive.Root>
  );
}
