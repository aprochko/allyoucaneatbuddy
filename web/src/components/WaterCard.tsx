import { useWater } from "../api/hooks";
import { int, t } from "../i18n";
import { Icon } from "./Icon";

const GLASS = 250;

/** A row of glasses, 250 ml each: a tap on an empty one adds a glass, on the last full one takes it back. */
export function WaterCard({ profileId, day, editable }: { profileId: string; day: string; editable: boolean }) {
  const { query, add, remove } = useWater(profileId, day);
  const ml = query.data?.ml ?? 0;
  const target = query.data?.targetMl ?? 2000;
  const full = Math.floor(ml / GLASS);
  const total = Math.max(Math.ceil(target / GLASS), full + 1);
  const busy = add.isPending || remove.isPending;
  return (
    <section className="glass rounded-3xl p-4">
      <div className="mb-3 flex items-center gap-2">
        <span className="grid size-8 place-items-center rounded-[10px]" style={{ background: "color-mix(in oklab, var(--water) 14%, transparent)", color: "var(--water)" }}>
          <Icon name="drop" size={18} />
        </span>
        <h2 className="flex-1 text-[17px] font-extrabold">{t("water.title")}</h2>
        <span className="num text-sm font-bold text-ink-2">{t("water.of", { ml: int(ml), target: int(target) })}</span>
      </div>
      <div className="flex flex-wrap gap-1.5">
        {Array.from({ length: total }, (_, i) => {
          const filled = i < full;
          const last = i === full - 1;
          const next = i === full;
          return (
            <button
              key={i}
              disabled={!editable || busy || (!last && !next)}
              onClick={() => (last ? remove.mutate() : add.mutate(GLASS))}
              aria-label={last ? t("water.remove") : t("water.add")}
              className="press grid h-10 w-8 place-items-center rounded-xl transition disabled:cursor-default"
              style={{ background: filled ? "color-mix(in oklab, var(--water) 16%, transparent)" : "var(--surface-2)", color: filled ? "var(--water)" : "var(--ink-3)" }}
            >
              {next && editable ? <Icon name="plus" size={16} /> : <Icon name="glass" size={18} />}
            </button>
          );
        })}
      </div>
    </section>
  );
}
