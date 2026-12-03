"use client";

import { closestCenter, DndContext, KeyboardSensor, PointerSensor, useSensor, useSensors } from "@dnd-kit/core";
import { arrayMove, SortableContext, sortableKeyboardCoordinates, useSortable, verticalListSortingStrategy } from "@dnd-kit/sortable";
import { CSS } from "@dnd-kit/utilities";
import { GripVertical } from "lucide-react";
import Link from "next/link";
import { StateChip } from "@/components/links/link-state";
import { useBioLinks, useReorder, useShowOnBio } from "@/hooks/use-links";
import { linkState, type LinkData } from "@/lib/links";
import { cn } from "@/lib/utils";

function Row({ link, onRemove }: { link: LinkData; onRemove: () => void }) {
  const { attributes, listeners, setNodeRef, transform, transition, isDragging } = useSortable({ id: link.shortId ?? "" });
  const name = link.title || link.shortId;
  return (
    <li ref={setNodeRef} style={{ transform: CSS.Translate.toString(transform), transition }} className={cn("flex items-center gap-2 border-b bg-card py-1.5", isDragging && "relative z-10 bg-muted")}>
      <button type="button" aria-label={`Move ${name}`} className="grid size-11 shrink-0 cursor-grab touch-none place-items-center" {...attributes} {...listeners}><GripVertical aria-hidden className="size-5" /></button>
      <span className="min-w-0 flex-1 truncate font-semibold">{name}</span>
      {linkState(link) === "blocked" && <StateChip state="blocked" />}
      <button type="button" aria-label={`Remove ${name} from the page`} onClick={onRemove} className="px-3 py-2 underline underline-offset-4">Remove</button>
    </li>
  );
}

/** The links on the bio page: add, take off, and order them (drag, or space on a handle and the arrow keys). */
export function BioLinks() {
  const { onPage, others, isPending } = useBioLinks();
  const reorder = useReorder();
  const showOnBio = useShowOnBio();
  const sensors = useSensors(useSensor(PointerSensor), useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }));
  const ids = onPage.map((link) => link.shortId ?? "");

  if (isPending) return <div role="status" aria-label="Loading" className="h-32 animate-pulse rounded-md bg-muted" />;
  if (!onPage.length && !others.length) return <p className="text-muted-foreground"><Link href="/dashboard" className="underline underline-offset-4">Make a link</Link> first, then add it here.</p>;
  return (
    <>
      <DndContext id="bio-order" sensors={sensors} collisionDetection={closestCenter}
        onDragEnd={({ active, over }) => over && active.id !== over.id && reorder.mutate(arrayMove(onPage, ids.indexOf(`${active.id}`), ids.indexOf(`${over.id}`)))}>
        <SortableContext items={ids} strategy={verticalListSortingStrategy}>
          <ul className={cn(onPage.length > 0 && "border-t")}>{onPage.map((link) => <Row key={link.shortId} link={link} onRemove={() => showOnBio.mutate({ shortId: link.shortId, showOnBio: false })} />)}</ul>
        </SortableContext>
      </DndContext>
      {others.length > 0 && (
        <select aria-label="Add a link to your page" value="" onChange={(event) => showOnBio.mutate({ shortId: event.target.value, showOnBio: true })}
          className="mt-4 h-12 w-full rounded-md border-[1.5px] border-input bg-card px-3 font-semibold">
          <option value="">Add a link…</option>
          {others.map((link) => <option key={link.shortId} value={link.shortId}>{link.title || link.shortId}</option>)}
        </select>
      )}
    </>
  );
}
