import type { Profile } from "../api/types";

/** Whose diary: one chip per family member. */
export function ProfileChips({ profiles, current, onSelect }: { profiles: Profile[]; current?: Profile; onSelect: (id: string) => void }) {
  if (profiles.length < 2) return null;
  return (
    <div className="-mx-4 flex gap-2 overflow-x-auto px-4 py-1 [scrollbar-width:none]">
      {profiles.map((p) => {
        const active = p.id === current?.id;
        return (
          <button
            key={p.id}
            onClick={() => onSelect(p.id)}
            className={`press flex h-10 shrink-0 items-center gap-2 rounded-full pl-1.5 pr-4 text-sm font-bold transition ${
              active ? "glass text-ink" : "text-ink-2"
            }`}
            style={active ? { boxShadow: "inset 0 0 0 2px var(--accent), var(--shadow-card)" } : undefined}
          >
            <Avatar profile={p} />
            {p.name}
          </button>
        );
      })}
    </div>
  );
}

export function Avatar({ profile, size = 30 }: { profile: Profile; size?: number }) {
  const color = profile.color ?? "var(--accent)";
  return (
    <span
      className="grid shrink-0 place-items-center rounded-full font-bold text-white"
      style={{ width: size, height: size, background: color, fontSize: size * 0.45 }}
    >
      {profile.name.slice(0, 1).toUpperCase()}
    </span>
  );
}
