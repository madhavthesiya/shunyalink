import { Header } from "@/components/header";

/** The shell of the login, sign-up and password pages. */
export function AuthPage({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <div className="flex min-h-screen flex-col overflow-x-clip">
      <Header />
      <div className="relative mx-auto flex w-full max-w-7xl flex-1 px-4 sm:px-8">
        {/* 400 px: the widest Google draws its button, so every control in the column lines up */}
        <main className="flex w-full max-w-[25rem] flex-col justify-center gap-8 py-12">
          <h1 className="display text-5xl sm:text-6xl">{title}</h1>
          {children}
        </main>
        <div aria-hidden className="deep absolute inset-y-0 left-[46%] hidden w-[60vw] overflow-hidden lg:block">
          {/* eslint-disable-next-line @next/next/no-img-element -- next/image is unoptimized here */}
          <img src="/art/chain-1300.webp" alt="" width={1300} height={1560} className="absolute top-1/2 left-0 w-[46rem] max-w-none -translate-y-1/2" />
        </div>
      </div>
    </div>
  );
}
