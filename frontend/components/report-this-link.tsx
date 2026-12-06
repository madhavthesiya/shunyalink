import { ReportForm } from "@/components/report-form";

/** Closed until asked for: the page's own message comes first, and most visitors never need this. */
export function ReportThisLink({ shortId }: { shortId: string }) {
  return (
    <details className="w-full max-w-md">
      <summary className="inline-flex min-h-11 cursor-pointer items-center font-semibold underline underline-offset-4">Report this link</summary>
      <div className="pt-4">
        <ReportForm shortId={shortId} />
      </div>
    </details>
  );
}
