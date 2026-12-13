import { NavLink, useLocation } from "react-router";
import { useLogout } from "../api/hooks";
import { t } from "../i18n";
import { Icon, type IconName } from "./Icon";

const TABS: { to: string; icon: IconName; label: Parameters<typeof t>[0] }[] = [
  { to: "/", icon: "today", label: "tab.today" },
  { to: "/progress", icon: "chart", label: "tab.progress" },
  { to: "/plan", icon: "calendar", label: "tab.plan" },
  { to: "/settings", icon: "more", label: "tab.more" },
];

/** The floating pill at the bottom, with the big «+» in the middle. */
export function TabBar() {
  const chat = useChatLink();
  return (
    <nav className="pointer-events-none fixed inset-x-0 bottom-0 z-30 flex justify-center px-3 pb-safe lg:hidden">
      <div className="float pointer-events-auto flex items-center gap-0.5 rounded-full p-1.5">
        <Tab {...TABS[0]} />
        <Tab {...TABS[1]} />
        <NavLink
          to="/add"
          aria-label={t("tab.add")}
          className="mx-1 grid h-14 w-14 place-items-center rounded-full bg-accent text-accent-ink transition active:scale-95"
          style={{ boxShadow: "0 8px 20px -6px color-mix(in oklab, var(--accent) 60%, transparent)" }}
        >
          <Icon name="plus" size={28} />
        </NavLink>
        <NavLink
          to={chat}
          aria-label={t("tab.chat")}
          title={t("tab.chat")}
          className={({ isActive }) => `mr-1 grid size-11 place-items-center rounded-full transition active:scale-95 ${isActive ? "bg-accent text-accent-ink" : "text-accent"}`}
          style={({ isActive }) => (isActive ? undefined : { background: "var(--accent-soft)" })}
        >
          <Icon name="chat" size={22} />
        </NavLink>
        <Tab {...TABS[2]} />
        <Tab {...TABS[3]} />
      </div>
    </nav>
  );
}

/** On wide screens: a sidebar instead of the bottom pill. */
export function SideNav() {
  const chat = useChatLink();
  const logout = useLogout();
  return (
    <nav className="fixed inset-y-0 left-0 z-30 hidden w-60 flex-col gap-1 p-4 pt-8 lg:flex">
      <div className="mb-6 px-3 text-xl font-extrabold tracking-tight">Nyam</div>
      <NavLink to="/add" className="btn mb-2 justify-start">
        <Icon name="plus" size={20} /> {t("tab.add")}
      </NavLink>
      <NavLink to={chat} className="btn btn-ghost mb-4 justify-start">
        <Icon name="chat" size={20} /> {t("tab.chat")}
      </NavLink>
      {TABS.map((tab) => (
        <NavLink
          key={tab.to}
          to={tab.to}
          end
          className={({ isActive }) => `flex items-center gap-3 rounded-2xl px-3 py-2.5 font-bold transition ${isActive ? "glass text-accent" : "text-ink-2 hover:bg-surface-2"}`}
        >
          <Icon name={tab.icon} /> {t(tab.label === "tab.more" ? "tab.settings" : tab.label)}
        </NavLink>
      ))}
      <button onClick={logout} className="mt-auto flex items-center gap-3 rounded-2xl px-3 py-2.5 font-bold text-ink-3 transition hover:bg-surface-2">
        <Icon name="logout" /> {t("settings.logout")}
      </button>
    </nav>
  );
}

function Tab({ to, icon, label }: (typeof TABS)[number]) {
  return (
    <NavLink
      to={to}
      end
      className={({ isActive }) =>
        `flex h-14 w-[3.6rem] flex-col items-center justify-center gap-0.5 rounded-full text-[11px] font-bold transition ${isActive ? "text-accent" : "text-ink-3"}`
      }
      style={({ isActive }) => (isActive ? { background: "var(--accent-soft)" } : undefined)}
    >
      <Icon name={icon} />
      {t(label)}
    </NavLink>
  );
}

/** The assistant talks about the day on screen: from a past day of «Today» it opens on that day. */
function useChatLink(): string {
  const { pathname, search } = useLocation();
  const day = pathname === "/" || pathname === "/chat" ? new URLSearchParams(search).get("day") : null;
  return day ? `/chat?day=${day}` : "/chat";
}
