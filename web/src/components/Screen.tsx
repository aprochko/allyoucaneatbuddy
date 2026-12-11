import type { ReactNode } from "react";

/** A page: safe-area padding, room for the tab bar, a large title. */
export function Screen({ title, action, children }: { title?: ReactNode; action?: ReactNode; children: ReactNode }) {
  return (
    <main className="mx-auto max-w-xl px-4 pb-32 pt-safe">
      {(title || action) && (
        <header className="mb-4 mt-2 flex items-center justify-between gap-3">
          <h1 className="text-3xl font-extrabold tracking-tight">{title}</h1>
          {action}
        </header>
      )}
      {children}
    </main>
  );
}

export function Card({ children, className = "" }: { children: ReactNode; className?: string }) {
  return <section className={`glass rise rounded-[28px] p-5 ${className}`}>{children}</section>;
}
