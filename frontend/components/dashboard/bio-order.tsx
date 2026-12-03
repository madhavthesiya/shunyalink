"use client";

import { closestCenter, DndContext, KeyboardSensor, PointerSensor, useSensor, useSensors } from "@dnd-kit/core";
import { arrayMove, SortableContext, sortableKeyboardCoordinates, useSortable, verticalListSortingStrategy } from "@dnd-kit/sortable";
import { CSS } from "@dnd-kit/utilities";
import { GripVertical } from "lucide-react";
import { useBioLinks, useReorder } from "@/hooks/use-links";
import type { LinkData } from "@/lib/links";
import { cn } from "@/lib/utils";

function Row({ link }: { link: LinkData }) {
  const { attributes, listeners, setNodeRef, transform, transition, isDragging } = useSortable({ id: link.shortId ?? "" });
  const name = link.title || link.shortId;
  return (
    <li ref={setNodeRef} style={{ transform: CSS.Translate.toString(transform), transition }} className={cn("flex items-center gap-2 border-b bg-card py-1.5", isDragging && "relative z-10 bg-muted")}>
      <button type="button" aria-label={`Move ${name}`} className="grid size-11 shrink-0 cursor-grab touch-none place-items-center" {...attributes} {...listeners}><GripVertical aria-hidden className="size-5" /></button>
      <span className="truncate font-semibold">{name}</span>
    </li>
  );
}

/** The order of the links on the bio page: drag a row, or press space on its handle and use the arrow keys. */
export function BioOrder() {
  const { data: links = [], isPending } = useBioLinks();
  const reorder = useReorder();
  const sensors = useSensors(useSensor(PointerSensor), useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }));
  const ids = links.map((link) => link.shortId ?? "");

  if (isPending) return <div role="status" aria-label="Loading" className="h-32 animate-pulse rounded-md bg-muted" />;
  if (!links.length) return <p className="text-muted-foreground">No links on it yet. Open a link, choose Details, and switch on &ldquo;On your bio page&rdquo;.</p>;
  return (
    <DndContext id="bio-order" sensors={sensors} collisionDetection={closestCenter}
      onDragEnd={({ active, over }) => over && active.id !== over.id && reorder.mutate(arrayMove(links, ids.indexOf(`${active.id}`), ids.indexOf(`${over.id}`)))}>
      <SortableContext items={ids} strategy={verticalListSortingStrategy}>
        <ul className="border-t">{links.map((link) => <Row key={link.shortId} link={link} />)}</ul>
      </SortableContext>
    </DndContext>
  );
}
