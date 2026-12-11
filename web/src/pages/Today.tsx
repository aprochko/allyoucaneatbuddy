import { useState } from "react";
import { Link, useSearchParams } from "react-router";
import { useAiStatus, useDay, useDeleteMeal, useEditEntry, useMe, useProfiles } from "../api/hooks";
import type { Amounts, DayView, Entry, MealSlot, Profile } from "../api/types";
import { Icon } from "../components/Icon";
import { MacroBar } from "../components/MacroBar";
import { MealChat } from "../components/MealChat";
import { ProfileChips } from "../components/ProfileChips";
import { Rings } from "../components/Rings";
import { Card, Screen } from "../components/Screen";
import { dayLabel, int, isoDay, num, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";
import { hhmm, mealName } from "../lib/meals";
import { useSelectedProfile } from "../lib/selected";

export function Today() {
  const { data: me } = useMe();
  const { data: profiles } = useProfiles();
  const { data: ai } = useAiStatus();
  const [profile, select] = useSelectedProfile(me, profiles);
  const today = isoDay(new Date());
  const [params, setParams] = useSearchParams();
  const day = params.get("day") ?? today;
  const shift = (d: number) => {
    const x = new Date(day + "T12:00:00");
    x.setDate(x.getDate() + d);
    const next = isoDay(x);
    setParams(next === today ? {} : { day: next }, { replace: true });
  };
  const side = profile?.editable && ai?.enabled;

  return (
    <Screen
      wide
      title={
        <span className="flex items-center gap-1">
          <button onClick={() => shift(-1)} className="rounded-full p-1 text-muted" aria-label="←">
            <Icon name="left" />
          </button>
          {dayLabel(day, today)}
          {day < today && (
            <button onClick={() => shift(1)} className="rounded-full p-1 text-muted" aria-label="→">
              <Icon name="right" />
            </button>
          )}
        </span>
      }
    >
      <div className={side ? "lg:grid lg:grid-cols-[minmax(0,1fr)_400px] lg:items-start lg:gap-6" : ""}>
        <div>
          {(profiles?.length ?? 0) > 1 && (
            <div className="mb-4">
              <ProfileChips profiles={profiles ?? []} current={profile} onSelect={select} />
            </div>
          )}
          {profile && <DayCard profile={profile} day={day} />}
        </div>
        {side && profile && (
          <aside className="glass sticky top-6 hidden h-[calc(100dvh-3rem)] flex-col rounded-[28px] p-4 lg:flex">
            <h2 className="mb-3 flex items-center gap-2 text-lg font-bold">
              <Icon name="chat" size={20} /> {t("chat.title")}
            </h2>
            <MealChat key={`${profile.id}-${day}`} profileId={profile.id} day={day} compact />
          </aside>
        )}
      </div>
    </Screen>
  );
}

const MACROS = [
  { key: "protein", label: "n.protein", color: "var(--protein)" },
  { key: "fat", label: "n.fat", color: "var(--fat)" },
  { key: "carbs", label: "n.carbs", color: "var(--carbs)" },
  { key: "fiber", label: "n.fiber", color: "var(--fiber)" },
] as const;

type MacroKey = (typeof MACROS)[number]["key"];

function DayCard({ profile, day }: { profile: Profile; day: string }) {
  const { data } = useDay(profile.id, day);
  const [open, setOpen] = useState<MacroKey | "kcal" | null>(null);
  // A teen looking at their own diary sees what the parents chose (docs/research.md 10.5).
  const hideNumbers = profile.teen && profile.me && profile.teenView !== "FULL";
  if (!data) return <div className="h-80 animate-pulse rounded-[28px] bg-surface/40" />;
  const { totals: s, targets: g } = data;
  const target = { protein: g.proteinG, fat: g.fatG, carbs: g.carbsG, fiber: g.fiberG };
  const toggle = (k: MacroKey | "kcal") => setOpen(open === k ? null : k);

  return (
    <div className="space-y-4">
      <Card className="flex flex-col items-center gap-5">
        <button onClick={() => toggle("kcal")} aria-expanded={open === "kcal"} className="rounded-full">
          <Rings
            hideNumbers={hideNumbers}
            kcal={{ value: s.kcal, target: g.kcal, color: "var(--accent)" }}
            rings={[
              { value: s.protein, target: g.proteinG, color: "var(--protein)" },
              { value: s.fiber, target: g.fiberG, color: "var(--fiber)" },
            ]}
          />
        </button>
        {!hideNumbers && (
          <div className="flex w-full justify-around text-center text-sm">
            <Stat label={t("today.eaten")} value={`${int(s.kcal)}`} />
            <Stat label={t("today.target")} value={`${int(g.kcal)}`} />
          </div>
        )}
        {open === "kcal" && !hideNumbers && <Breakdown day={data} nutrient="kcal" color="var(--accent)" unit={t("n.kcal")} />}
        <div className="w-full space-y-3">
          {MACROS.filter((m) => !hideNumbers || m.key === "protein" || m.key === "fiber").map((m) => (
            <div key={m.key}>
              <button className="block w-full text-left" onClick={() => toggle(m.key)} aria-expanded={open === m.key}>
                <MacroBar label={t(m.label)} value={s[m.key]} target={target[m.key]} color={m.color} />
              </button>
              {open === m.key && <Breakdown day={data} nutrient={m.key} color={m.color} unit={t("n.g")} />}
            </div>
          ))}
          <p className="text-center text-xs text-muted">{t("today.tapForBreakdown")}</p>
        </div>
      </Card>

      {data.meals.map((slot) => (
        <MealSection key={slot.key} slot={slot} data={data} profile={profile} day={day} hideNumbers={hideNumbers} />
      ))}

      <Card>
        <h2 className="mb-3 text-lg font-bold">{t("today.micro")}</h2>
        <div className="grid grid-cols-2 gap-x-4 gap-y-3">
          {Object.entries(g.micro).map(([key, target]) => (
            <MacroBar
              key={key}
              label={t(`n.${key}` as MessageKey)}
              value={s.nutrients[key] ?? 0}
              target={target}
              color="var(--accent)"
              unit={t(key.endsWith("_ug") ? "unit.ug" : "unit.mg")}
            />
          ))}
        </div>
      </Card>
    </div>
  );
}

/** Which foods of the day gave how much of a nutrient, largest first. */
function Breakdown({ day, nutrient, color, unit }: { day: DayView; nutrient: "kcal" | MacroKey; color: string; unit: string }) {
  const items = day.entries
    .flatMap((e) => e.items.map((i) => ({ ...i, meal: e.meal })))
    .map((i) => ({ name: i.name, grams: i.grams, meal: i.meal, value: i.amounts[nutrient as keyof Amounts] as number }))
    .filter((i) => i.value > 0)
    .sort((a, b) => b.value - a.value);
  const sum = items.reduce((a, i) => a + i.value, 0);
  if (items.length === 0) return <p className="mt-2 w-full text-sm text-muted">{t("meal.empty")}</p>;
  return (
    <ul className="mt-2 w-full space-y-1.5 rounded-2xl bg-bg/60 p-3 text-sm">
      {items.slice(0, 8).map((i, n) => (
        <li key={n} className="flex items-center gap-2">
          <span className="min-w-0 flex-1 truncate">
            {i.name} <span className="text-muted">· {int(i.grams)} {t("n.g")}</span>
          </span>
          <span className="h-1.5 w-16 shrink-0 overflow-hidden rounded-full bg-line">
            <span className="block h-full rounded-full" style={{ width: `${(i.value / sum) * 100}%`, background: color }} />
          </span>
          <span className="w-20 shrink-0 text-right tabular-nums">
            {nutrient === "kcal" ? int(i.value) : num(i.value)} {unit}
          </span>
          <span className="w-9 shrink-0 text-right text-muted tabular-nums">{Math.round((i.value / sum) * 100)}%</span>
        </li>
      ))}
    </ul>
  );
}

function MealSection({ slot, data, profile, day, hideNumbers }: { slot: MealSlot; data: DayView; profile: Profile; day: string; hideNumbers: boolean }) {
  const entries = data.entries.filter((e) => e.meal === slot.key);
  const items = entries.flatMap((e) => e.items);
  const sum = (k: "kcal" | "protein" | "fat" | "carbs") => items.reduce((a, i) => a + i.amounts[k], 0);
  return (
    <Card>
      <div className="flex items-center gap-3">
        <div className="min-w-0 flex-1">
          <h2 className="flex items-baseline gap-2 text-lg font-bold">
            <span className="truncate">{mealName(slot)}</span>
            {slot.startsAt && <span className="text-xs font-semibold text-muted">{hhmm(slot.startsAt)}</span>}
          </h2>
          {items.length > 0 && !hideNumbers && (
            <div className="text-sm text-muted tabular-nums">
              <span className="font-semibold text-ink">
                {int(sum("kcal"))} {t("n.kcal")}
              </span>
              {` · ${t("n.protein1")} ${int(sum("protein"))} · ${t("n.fat1")} ${int(sum("fat"))} · ${t("n.carbs1")} ${int(sum("carbs"))}`}
            </div>
          )}
        </div>
        {profile.editable && (
          <Link
            to={`/add?meal=${encodeURIComponent(slot.key)}&day=${day}`}
            className="flex shrink-0 items-center gap-1 rounded-full bg-accent/10 px-3 py-1.5 text-sm font-semibold text-accent"
          >
            <Icon name="plus" size={16} /> {t("meal.add")}
          </Link>
        )}
      </div>
      {entries.length === 0 ? (
        <p className="mt-2 text-sm text-muted">{t("meal.empty")}</p>
      ) : (
        <ul className="mt-2 divide-y divide-line">
          {entries.map((e) => (
            <EntryBlock key={e.id} entry={e} meals={data.meals} hideNumbers={hideNumbers} canEdit={profile.editable} />
          ))}
        </ul>
      )}
    </Card>
  );
}

function EntryBlock({ entry, meals, hideNumbers, canEdit }: { entry: Entry; meals: MealSlot[]; hideNumbers: boolean; canEdit: boolean }) {
  const [editing, setEditing] = useState(false);
  const edit = useEditEntry();
  const del = useDeleteMeal();
  const [grams, setGrams] = useState<Record<string, string>>({});

  function saveGrams(itemId: string, original: number) {
    const v = Number(grams[itemId]);
    if (grams[itemId] === undefined || !(v > 0) || v === original) return;
    edit.grams.mutate({ entryId: entry.id, itemId, grams: v });
  }

  return (
    <li className="py-3">
      {(entry.photoIds.length > 0 || entry.prompt) && (
        <div className="mb-2 flex items-start gap-2">
          {entry.photoIds.map((id) => (
            <img key={id} src={`/api/photos/${id}`} alt="" loading="lazy" className="size-14 shrink-0 rounded-xl object-cover" />
          ))}
          {entry.prompt && <p className="line-clamp-3 text-sm italic text-muted">«{entry.prompt.replace(/\n/g, " · ")}»</p>}
        </div>
      )}
      <div className="flex items-start gap-2">
        <ul className="min-w-0 flex-1 space-y-1.5">
          {entry.items.map((i) => (
            <li key={i.id} className="flex items-center gap-2">
              <div className="min-w-0 flex-1">
                <div className="truncate">{i.name}</div>
                {!hideNumbers && (
                  <div className="text-xs text-muted tabular-nums">
                    {editing ? "" : `${num(i.grams)} ${t("n.g")} · `}
                    <span className="font-semibold text-ink">
                      {int(i.amounts.kcal)} {t("n.kcal")}
                    </span>
                    {` · ${t("n.protein1")} ${num(i.amounts.protein)} · ${t("n.fat1")} ${num(i.amounts.fat)} · ${t("n.carbs1")} ${num(i.amounts.carbs)}`}
                  </div>
                )}
                {hideNumbers && !editing && (
                  <div className="text-xs text-muted">
                    {num(i.grams)} {t("n.g")}
                  </div>
                )}
              </div>
              {editing && (
                <>
                  <input
                    type="number"
                    inputMode="decimal"
                    className="field w-[4.5rem] !px-2 !py-1.5 text-right font-bold"
                    defaultValue={i.grams}
                    aria-label={t("add.grams")}
                    onChange={(e) => setGrams({ ...grams, [i.id]: e.target.value })}
                    onBlur={() => saveGrams(i.id, i.grams)}
                    onKeyDown={(e) => e.key === "Enter" && (e.target as HTMLInputElement).blur()}
                  />
                  <span className="text-sm text-muted">{t("n.g")}</span>
                  <button
                    onClick={() => edit.removeItem.mutate({ entryId: entry.id, itemId: i.id })}
                    className="rounded-full p-1 text-muted hover:text-danger"
                    aria-label={t("today.delete")}
                  >
                    <Icon name="close" size={18} />
                  </button>
                </>
              )}
            </li>
          ))}
        </ul>
        {canEdit && !editing && (
          <button onClick={() => setEditing(true)} className="shrink-0 rounded-full p-2 text-muted hover:text-accent" aria-label={t("today.edit")}>
            <Icon name="edit" size={18} />
          </button>
        )}
      </div>
      {editing && (
        <div className="mt-3 space-y-3 rounded-2xl bg-bg/60 p-3">
          {meals.length > 1 && (
            <div>
              <div className="mb-1.5 text-xs font-semibold text-muted">{t("meal.moveTo")}</div>
              <div className="flex flex-wrap gap-1.5">
                {meals
                  .filter((m) => m.key !== entry.meal)
                  .map((m) => (
                    <button
                      key={m.key}
                      onClick={() => edit.move.mutate({ entryId: entry.id, meal: m.key })}
                      className="rounded-full bg-accent/10 px-3 py-1 text-sm font-semibold text-accent"
                    >
                      {mealName(m)}
                    </button>
                  ))}
              </div>
            </div>
          )}
          <div className="flex gap-2">
            <button className="btn btn-ghost flex-1 !text-danger" onClick={() => del.mutate(entry.id)}>
              <Icon name="trash" size={18} /> {t("meal.deleteEntry")}
            </button>
            <button className="btn flex-1" onClick={() => setEditing(false)}>
              <Icon name="check" size={18} /> {t("meal.done")}
            </button>
          </div>
        </div>
      )}
    </li>
  );
}

function Stat({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <div className="text-lg font-bold">{value}</div>
      <div className="text-muted">{label}</div>
    </div>
  );
}
