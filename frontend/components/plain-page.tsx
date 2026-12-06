import { Footer } from "@/components/footer";
import { Header } from "@/components/header";

export const CONTACT = "madhavthesiya07@gmail.com";

/** A page of plain text, like the privacy notice: one readable column, nothing else competing. */
export function PlainPage({ title, updated, children }: { title: string; updated: string; children: React.ReactNode }) {
  return (
    <div className="flex min-h-screen flex-col">
      <Header />
      <main className="mx-auto w-full max-w-6xl flex-1 px-4 py-12 sm:px-8">
        <article className="flex max-w-prose flex-col gap-4 text-lg [&_h2]:mt-8 [&_h2]:text-2xl [&_h2]:font-semibold [&_li]:ml-5 [&_li]:list-disc [&_ul]:flex [&_ul]:flex-col [&_ul]:gap-2 [&_a]:underline [&_a]:underline-offset-4">
          <h1 className="display text-5xl sm:text-6xl">{title}</h1>
          <p className="text-muted-foreground">Last updated {updated}</p>
          {children}
        </article>
      </main>
      <Footer />
    </div>
  );
}
