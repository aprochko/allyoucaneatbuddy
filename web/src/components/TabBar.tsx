import { NavLink } from "react-router";
import { t } from "../i18n";
import { Icon, type IconName } from "./Icon";

const TABS: { to: string; icon: IconName; label: Parameters<typeof t>[0] }[] = [
  { to: "/", icon: "today", label: "tab.today" },
  { to: "/family", icon: "family", label: "tab.family" },
  { to: "/settings", icon: "settings", label: "tab.settings" },
];

/** The floating glass pill at the bottom, with the big «+» in the middle. */
export function TabBar() {
  return (
    <nav className="fixed inset-x-0 bottom-0 z-30 flex justify-center px-4 pb-safe pointer-events-none">
      <div className="glass glass-strong pointer-events-auto flex items-center gap-1 rounded-full p-1.5">
        <Tab {...TABS[0]} />
        <NavLink
          to="/add"
          aria-label={t("tab.add")}
          className="mx-1 grid h-14 w-14 place-items-center rounded-full bg-accent text-accent-ink shadow-lg shadow-accent/30 transition active:scale-95"
        >
          <Icon name="plus" size={28} />
        </NavLink>
        <Tab {...TABS[1]} />
        <Tab {...TABS[2]} />
      </div>
    </nav>
  );
}

function Tab({ to, icon, label }: (typeof TABS)[number]) {
  return (
    <NavLink
      to={to}
      end
      className={({ isActive }) =>
        `flex h-14 w-16 flex-col items-center justify-center gap-0.5 rounded-full text-[11px] font-semibold transition ${
          isActive ? "bg-accent/15 text-accent" : "text-muted"
        }`
      }
    >
      <Icon name={icon} />
      {t(label)}
    </NavLink>
  );
}
