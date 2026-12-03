import { Mark } from "@/components/brand/mark";
import { Header } from "@/components/header";

/** The shell of the login, sign-up and password pages. */
export function AuthPage({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <div className="flex min-h-screen flex-col overflow-x-clip">
      <Header />
      <div className="relative mx-auto flex w-full max-w-6xl flex-1 px-4 sm:px-6">
        <main className="flex w-full max-w-md flex-col justify-center gap-8 py-12">
          <h1 className="display text-5xl sm:text-6xl">{title}</h1>
          {children}
        </main>
        <Mark className="absolute top-1/2 left-1/2 hidden w-[46rem] -translate-y-1/2 translate-x-10 lg:block" />
      </div>
    </div>
  );
}
