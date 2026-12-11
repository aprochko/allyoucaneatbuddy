import { useEffect, useState } from "react";
import { useMealSlots, useSaveMealSlots } from "../api/hooks";
import type { MealSlot } from "../api/types";
import { t } from "../i18n";
import { hhmm, mealName } from "../lib/meals";
import { ErrorLine } from "../pages/Family";
import { Icon } from "./Icon";
import { Card } from "./Screen";

/** A person's own list of meals: rename, set the time, reorder, add «Обед в школе», remove. */
export function MealsEditor({ profileId, editable }: { profileId: string; editable: boolean }) {
  const { data } = useMealSlots(profileId);
  const save = useSaveMealSlots(profileId);
  const [slots, setSlots] = useState<MealSlot[] | null>(null);
  const [savedAt, setSavedAt] = useState(0);
  useEffect(() => {
    if (data) setSlots(data.map((s) => ({ ...s, startsAt: hhmm(s.startsAt) || null })));
  }, [data]);
  if (!slots) return null;

  const set = (i: number, patch: Partial<MealSlot>) => setSlots(slots.map((s, n) => (n === i ? { ...s, ...patch } : s)));
  const swap = (i: number, j: number) => {
    const next = [...slots];
    [next[i], next[j]] = [next[j], next[i]];
    setSlots(next);
  };
  const dirty = JSON.stringify(slots) !== JSON.stringify(data?.map((s) => ({ ...s, startsAt: hhmm(s.startsAt) || null })));

  return (
    <Card>
      <h2 className="text-lg font-bold">{t("meals.title")}</h2>
      <p className="mb-3 text-sm text-muted">{t("meals.lead")}</p>
      <ul className="space-y-2">
        {slots.map((s, i) => (
          <li key={s.key ?? `new-${i}`} className="flex items-center gap-2">
            <input
              className="field min-w-0 flex-1 !py-2"
              value={s.name ?? ""}
              placeholder={s.key ? mealName({ ...s, name: null }) : t("meals.name")}
              maxLength={40}
              disabled={!editable}
              aria-label={t("meals.name")}
              onChange={(e) => set(i, { name: e.target.value || null })}
            />
            <input
              type="time"
              className="field w-[6.5rem] shrink-0 !px-2 !py-2"
              value={s.startsAt ?? ""}
              disabled={!editable}
              onChange={(e) => set(i, { startsAt: e.target.value || null })}
            />
            {editable && (
              <div className="flex shrink-0">
                <button className="rounded-full p-1 text-muted disabled:opacity-30" disabled={i === 0} onClick={() => swap(i, i - 1)} aria-label="↑">
                  <Icon name="up" size={18} />
                </button>
                <button className="rounded-full p-1 text-muted disabled:opacity-30" disabled={i === slots.length - 1} onClick={() => swap(i, i + 1)} aria-label="↓">
                  <Icon name="down" size={18} />
                </button>
                <button
                  className="rounded-full p-1 text-muted hover:text-danger disabled:opacity-30"
                  disabled={slots.length === 1}
                  onClick={() => setSlots(slots.filter((_, n) => n !== i))}
                  aria-label={t("today.delete")}
                >
                  <Icon name="close" size={18} />
                </button>
              </div>
            )}
          </li>
        ))}
      </ul>
      {editable && (
        <>
          <button
            className="btn btn-ghost mt-3 w-full"
            disabled={slots.length >= 12}
            onClick={() => setSlots([...slots, { key: "", name: "", startsAt: null }])}
          >
            <Icon name="plus" size={18} /> {t("meals.addSlot")}
          </button>
          {dirty && (
            <button
              className="btn mt-2 w-full"
              disabled={save.isPending}
              onClick={async () => {
                await save.mutateAsync(slots.map((s) => ({ ...s, key: s.key || (null as unknown as string) })));
                setSavedAt(Date.now());
              }}
            >
              <Icon name="check" size={18} /> {t("meals.save")}
            </button>
          )}
          {!dirty && savedAt > 0 && <p className="mt-2 text-center text-sm text-accent">{t("meals.saved")}</p>}
          <ErrorLine error={save.error} />
        </>
      )}
    </Card>
  );
}
