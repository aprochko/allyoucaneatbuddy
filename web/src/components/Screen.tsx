import type { ReactNode } from "react";
import { Link } from "react-router";
import { Icon } from "./Icon";

/**
 * A page: safe-area padding, room for the tab bar, a large title. {@code back}: a path to go back to, or
 * {@code onBack}: a step back inside the page.
 */
export function Screen({
  title,
  action,
  back,
  onBack,
  wide,
  subtitle,
  children,
}: {
  wide?: boolean;
  subtitle?: ReactNode;
  title?: ReactNode;
  action?: ReactNode;
  back?: string;
  onBack?: () => void;
  children?: ReactNode;
}) {
  const backButton = back ? (
    <Link to={back} className="-ml-2 rounded-full p-1 text-muted" aria-label="←">
      <Icon name="left" size={28} />
    </Link>
  ) : onBack ? (
    <button onClick={onBack} className="-ml-2 rounded-full p-1 text-muted" aria-label="←">
      <Icon name="left" size={28} />
    </button>
  ) : null;
  return (
    <main className={`mx-auto px-4 pb-[calc(112px+env(safe-area-inset-bottom))] pt-safe lg:pb-12 lg:pt-8 ${wide ? "max-w-xl lg:max-w-6xl" : "max-w-xl lg:max-w-3xl"}`}>
      {(title || action || backButton) && (
        <header className="mb-4 mt-2 flex items-end justify-between gap-3">
          <div className="min-w-0">
            {subtitle && <div className="text-[13px] font-semibold leading-[18px] text-ink-2 first-letter:uppercase">{subtitle}</div>}
            <h1 className="flex min-w-0 items-center gap-1 text-[32px] font-extrabold leading-[38px] tracking-tight">
              {backButton}
              <span className="min-w-0 truncate">{title}</span>
            </h1>
          </div>
          {action}
        </header>
      )}
      {children}
    </main>
  );
}

export function Card({ children, className = "" }: { children: ReactNode; className?: string }) {
  return <section className={`glass rise rounded-3xl p-5 ${className}`}>{children}</section>;
}
