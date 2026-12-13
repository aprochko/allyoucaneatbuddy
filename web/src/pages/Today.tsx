import { useRef, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router";
import { useAddMeal, useAiStatus, useEatPlanned, usePlan, useDay, useDeleteMeal, useEditEntry, useLastMeal, useMe, useProfiles, useRepeatMeal, useStats, useTips } from "../api/hooks";
import { CAFFEINE, type Amounts, type DayView, type Entry, type MealSlot, type Profile } from "../api/types";
import { Icon } from "../components/Icon";
import { MacroBar } from "../components/MacroBar";
import { MealChat } from "../components/MealChat";
import { ProfileChips } from "../components/ProfileChips";
import { MiniRing, Rings, useCountUp } from "../components/Rings";
import { Screen } from "../components/Screen";
import { SoonCard } from "../components/Fridge";
import { eatenText } from "./Plan";
import { Sheet } from "../components/Sheet";
import { TipCard } from "../components/TipCard";
import { toast } from "../components/Toast";
import { WaterCard } from "../components/WaterCard";
import { WeekStrip } from "../components/WeekStrip";
import { dayLabel, int, isoDay, num, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";
import { addDays } from "../lib/chart";
import { guessMeal, hhmm, mealLook, mealName } from "../lib/meals";
import { shown, useSelectedProfile } from "../lib/selected";
import { dismissTip, tipFood, tipOfDay, visibleTips } from "../lib/tips";

export function Today() {
  const { data: me } = useMe();
  const { data: all } = useProfiles();
  const profiles = shown(me, all);
  const { data: ai } = useAiStatus();
  const [profile, select] = useSelectedProfile(me, profiles);
  const today = isoDay(new Date());
  const [params, setParams] = useSearchParams();
  const day = params.get("day") ?? today;
  const pick = (next: string) => setParams(next >= today ? {} : { day: next }, { replace: true });
  const side = profile?.editable && ai?.enabled;
  const { data: streak } = useStats(profile?.id, 1, today);
  const date = new Date(day + "T12:00:00").toLocaleDateString("ru", { weekday: "long", day: "numeric", month: "long" });

  return (
    <>
      <Screen
        wide={!!side}
        subtitle={dayLabel(day, today).includes(" ") ? undefined : date}
        title={dayLabel(day, today)}
        action={
          streak && streak.streak.current > 1 ? (
            <span className="mb-1 flex items-center gap-1 rounded-full px-3 py-1.5 text-sm font-extrabold" style={{ background: "color-mix(in oklab, var(--energy) 14%, transparent)", color: "var(--energy)" }} title={t("today.streak", { n: streak.streak.current })}>
              <Icon name="flame" size={18} /> {streak.streak.current}
            </span>
          ) : undefined
        }
      >
        <div className={side ? "lg:grid lg:grid-cols-[minmax(0,1fr)_380px] lg:items-start lg:gap-6" : ""}>
          <div className="space-y-4">
            {(profiles?.length ?? 0) > 1 && <ProfileChips profiles={profiles ?? []} current={profile} onSelect={select} />}
            {profile && <WeekStrip profileId={profile.id} day={day} today={today} onPick={pick} />}
            {profile && <DayCard key={profile.id} profile={profile} day={day} today={today} />}
          </div>
          {side && profile && (
            <aside className="glass sticky top-8 hidden h-[calc(100dvh-4rem)] flex-col rounded-3xl p-4 lg:flex">
              <h2 className="mb-3 flex items-center gap-2 text-[17px] font-extrabold">
                <Icon name="chat" size={20} /> {t("chat.title")}
              </h2>
              <MealChat key={`${profile.id}-${day}`} profileId={profile.id} day={day} compact />
            </aside>
          )}
        </div>
      </Screen>
    </>
  );
}

const MACROS = [
  { key: "protein", label: "n.protein", color: "var(--protein)" },
  { key: "fat", label: "n.fat", color: "var(--fat)" },
  { key: "carbs", label: "n.carbs", color: "var(--carbs)" },
  { key: "fiber", label: "n.fiber", color: "var(--fiber)" },
] as const;

type MacroKey = (typeof MACROS)[number]["key"];
type Nutrient = MacroKey | "kcal";

function DayCard({ profile, day, today }: { profile: Profile; day: string; today: string }) {
  const { data } = useDay(profile.id, day);
  const { data: tips } = useTips(profile.id, day);
  const [open, setOpen] = useState<Nutrient | null>(null);
  const [, rerender] = useState(0);
  // Entries deleted a moment ago: hidden at once, deleted for real when the undo toast is gone.
  const [hidden, setHidden] = useState<Set<string>>(new Set());
  const del = useDeleteMeal();
  const add = useAddMeal(profile.id);
  const timers = useRef(new Map<string, ReturnType<typeof setTimeout>>());
  // A teen looking at their own diary sees what the parents chose (docs/research.md 10.5).
  const hideNumbers = profile.teen && profile.me && profile.teenView !== "FULL";
  if (!data) return <DaySkeleton />;
  const view: DayView = { ...data, entries: data.entries.filter((e) => !hidden.has(e.id)) };
  // On an empty day the card below already invites to start.
  const tip = tipOfDay(visibleTips(profile.id, tips ?? []).filter((x) => !(x.key === "start_day" && view.entries.length === 0)));
  const food = tip && profile.editable && day === today ? tipFood(tip) : null;

  function addTipFood() {
    if (!food) return;
    const meal = food.meal && view.meals.some((m) => m.key === food.meal) ? food.meal : guessMeal(view.meals) ?? view.meals[0]?.key;
    if (!meal) return;
    add.mutate(
      { day, meal, items: [{ foodId: food.foodId, grams: food.grams }] },
      {
        onSuccess: () => {
          toast(t("tip.added", { food: food.food }));
          // Done: the advice is followed; the next one comes with the next hour.
          if (tip) dismissTip(profile.id, tip);
        },
      },
    );
  }

  function remove(entry: Entry) {
    setHidden((h) => new Set(h).add(entry.id));
    timers.current.set(entry.id, setTimeout(() => del.mutate(entry.id), 4200));
    toast(t("today.deleted"), {
      label: t("today.undo"),
      run: () => {
        clearTimeout(timers.current.get(entry.id));
        setHidden((h) => {
          const n = new Set(h);
          n.delete(entry.id);
          return n;
        });
      },
    });
  }

  const empty = view.entries.length === 0;
  return (
    <div className="space-y-4">
      <Hero day={view} hideNumbers={hideNumbers} onOpen={setOpen} />
      {tip && (
        <TipCard
          tip={tip}
          onDismiss={() => {
            dismissTip(profile.id, tip);
            rerender((x) => x + 1);
          }}
          action={food ? { label: t("tip.add", { food: food.food, grams: food.grams }), run: addTipFood, busy: add.isPending } : undefined}
        />
      )}
      {day === today && <SoonCard />}
      {empty && profile.editable && <EmptyDay day={day} />}
      {view.meals.map((slot) => (
        <MealSection key={slot.key} slot={slot} data={view} profile={profile} day={day} today={today} hideNumbers={hideNumbers} onDelete={remove} />
      ))}
      <WaterCard profileId={profile.id} day={day} editable={profile.editable} />
      {!empty && <Micro day={view} />}
      {open && !hideNumbers && (
        <Sheet title={open === "kcal" ? t("today.breakdown") : `${t(MACROS.find((m) => m.key === open)!.label)} · ${t("today.breakdown").toLowerCase()}`} onClose={() => setOpen(null)}>
          <Breakdown day={view} nutrient={open} />
        </Sheet>
      )}
    </div>
  );
}

function DaySkeleton() {
  return (
    <div className="space-y-4">
      <div className="skeleton h-[244px] rounded-3xl" />
      <div className="skeleton h-20 rounded-3xl" />
      <div className="skeleton h-28 rounded-3xl" />
    </div>
  );
}

function Hero({ day, hideNumbers, onOpen }: { day: DayView; hideNumbers: boolean; onOpen: (n: Nutrient) => void }) {
  const { totals: s, targets: g } = day;
  const left = g.kcal - s.kcal;
  const shown = useCountUp(Math.abs(left));
  const target = { protein: g.proteinG, fat: g.fatG, carbs: g.carbsG, fiber: g.fiberG };
  return (
    <section className="glass rise rounded-3xl p-5">
      <div className="flex items-center gap-5">
        <button onClick={() => onOpen("kcal")} className="press rounded-full" aria-label={t("today.breakdown")}>
          <Rings
            label={`${int(s.kcal)} / ${int(g.kcal)}`}
            rings={[
              { value: s.kcal, target: g.kcal, color: "var(--energy)", color2: "var(--energy-2)" },
              { value: s.protein, target: g.proteinG, color: "var(--protein)" },
              { value: s.fiber, target: g.fiberG, color: "var(--fiber)" },
            ]}
          />
        </button>
        <div className="min-w-0 max-w-xs flex-1">
          {hideNumbers ? (
            <div className="text-[17px] font-extrabold leading-6">{left >= 0 ? t("today.leftTitle") : t("today.overTitle")}</div>
          ) : (
            <>
              <div className="text-[13px] font-semibold text-ink-2">{left >= 0 ? t("today.leftTitle") : t("today.overTitle")}</div>
              <div className="num text-[40px] font-extrabold leading-[44px] tracking-[-0.035em]" style={left < 0 ? { color: "var(--warn)" } : undefined}>
                {int(shown)}
              </div>
              <div className="text-[13px] font-semibold text-ink-2">{t("today.ofTarget", { n: int(g.kcal) })}</div>
            </>
          )}
          <ul className="mt-2.5 space-y-1 text-[13px] font-semibold">
            <Legend color="var(--energy)" label={t("today.eatenShort")} value={hideNumbers ? "" : `${int(s.kcal)}`} />
            <Legend color="var(--protein)" label={t("n.protein")} value={hideNumbers ? "" : `${int(s.protein)}/${int(g.proteinG)} ${t("n.g")}`} />
            <Legend color="var(--fiber)" label={t("n.fiber")} value={hideNumbers ? "" : `${int(s.fiber)}/${int(g.fiberG)} ${t("n.g")}`} />
            {g.notes.includes("track_caffeine") && (
              <Legend
                color="var(--warn)"
                label={t("n.caffeine")}
                value={hideNumbers ? "" : `${int(s.nutrients[CAFFEINE] ?? 0)}/${int(g.caffeineMaxMg)} ${t("n.mg")}`}
              />
            )}
          </ul>
        </div>
      </div>
      {!hideNumbers && (
        <div className="mt-4 grid grid-cols-3 gap-3 border-t border-line pt-4">
          {MACROS.slice(0, 3).map((m) => {
            const v = s[m.key];
            const tg = target[m.key];
            return (
              <button key={m.key} onClick={() => onOpen(m.key)} className="press text-left">
                <div className="text-xs font-bold text-ink-2">{t(m.label)}</div>
                <div className="num mt-0.5 text-[15px] font-bold">
                  {int(v)}
                  <span className="text-xs font-semibold text-ink-3"> / {int(tg)} {t("n.g")}</span>
                </div>
                <div className="mt-1.5 h-1 overflow-hidden rounded-full" style={{ background: `color-mix(in oklab, ${m.color} 16%, transparent)` }}>
                  <div className="h-full rounded-full" style={{ width: `${Math.min(100, (v / (tg || 1)) * 100)}%`, background: m.color, transition: "width .9s cubic-bezier(.2,.8,.2,1)" }} />
                </div>
              </button>
            );
          })}
        </div>
      )}
    </section>
  );
}

function Legend({ color, label, value }: { color: string; label: string; value: string }) {
  return (
    <li className="flex items-center gap-2">
      <span className="size-2 shrink-0 rounded-full" style={{ background: color }} />
      <span className="flex-1 text-ink-2">{label}</span>
      <span className="num font-bold">{value}</span>
    </li>
  );
}

function EmptyDay({ day }: { day: string }) {
  const navigate = useNavigate();
  return (
    <section className="glass rise rounded-3xl p-5 text-center">
      <div className="mx-auto mb-2 grid size-14 place-items-center rounded-2xl text-accent" style={{ background: "var(--accent-soft)" }}>
        <Icon name="utensils" size={26} />
      </div>
      <h2 className="text-[17px] font-extrabold">{t("today.emptyTitle")}</h2>
      <p className="mx-auto mt-1 max-w-xs text-[13px] font-medium text-ink-2">{t("today.emptyText")}</p>
      <div className="mt-4 grid grid-cols-2 gap-2">
        <button className="btn" onClick={() => navigate(`/add?day=${day}&photo=1`)}>
          <Icon name="camera" size={20} /> {t("today.photo")}
        </button>
        <button className="btn btn-ghost" onClick={() => navigate(`/add?day=${day}`)}>
          <Icon name="text" size={20} /> {t("today.write")}
        </button>
      </div>
    </section>
  );
}

/** Which foods of the day gave how much of a nutrient, largest first. */
function Breakdown({ day, nutrient }: { day: DayView; nutrient: Nutrient }) {
  const color = nutrient === "kcal" ? "var(--energy)" : MACROS.find((m) => m.key === nutrient)!.color;
  const unit = nutrient === "kcal" ? t("n.kcal") : t("n.g");
  const items = day.entries
    .flatMap((e) => e.items.map((i) => ({ ...i, meal: e.meal })))
    .map((i) => ({ name: i.name, grams: i.grams, meal: i.meal, value: i.amounts[nutrient as keyof Amounts] as number }))
    .filter((i) => i.value > 0)
    .sort((a, b) => b.value - a.value);
  const sum = items.reduce((a, i) => a + i.value, 0);
  if (items.length === 0) return <p className="text-sm text-ink-2">{t("meal.empty")}</p>;
  return (
    <ul className="space-y-3">
      {items.map((i, n) => (
        <li key={n}>
          <div className="flex items-baseline gap-2 text-[15px]">
            <span className="min-w-0 flex-1 truncate font-bold">{i.name}</span>
            <span className="num shrink-0 font-bold">
              {nutrient === "kcal" ? int(i.value) : num(i.value)} <span className="text-xs text-ink-3">{unit}</span>
            </span>
            <span className="num w-10 shrink-0 text-right text-sm font-bold text-ink-2">{Math.round((i.value / sum) * 100)}%</span>
          </div>
          <div className="mt-1 flex items-center gap-2">
            <div className="h-1.5 flex-1 overflow-hidden rounded-full bg-surface-3">
              <div className="h-full rounded-full" style={{ width: `${(i.value / sum) * 100}%`, background: color }} />
            </div>
            <span className="num w-16 shrink-0 text-right text-xs font-semibold text-ink-3">
              {int(i.grams)} {t("n.g")}
            </span>
          </div>
        </li>
      ))}
    </ul>
  );
}

function MealSection({ slot, data, profile, day, today, hideNumbers, onDelete }: { slot: MealSlot; data: DayView; profile: Profile; day: string; today: string; hideNumbers: boolean; onDelete: (e: Entry) => void }) {
  const entries = data.entries.filter((e) => e.meal === slot.key);
  const items = entries.flatMap((e) => e.items);
  const kcal = items.reduce((a, i) => a + i.amounts.kcal, 0);
  const look = mealLook(slot);
  const [editing, setEditing] = useState<string | null>(null);
  const addLink = `/add?meal=${encodeURIComponent(slot.key)}&day=${day}`;
  return (
    <section className="rise">
      <div className="mb-2 flex items-center gap-2.5 px-1">
        <span className="grid size-[30px] shrink-0 place-items-center rounded-[9px]" style={{ background: `color-mix(in oklab, ${look.color} 15%, transparent)`, color: look.color }}>
          <Icon name={look.icon} size={18} />
        </span>
        <h2 className="min-w-0 truncate text-[17px] font-extrabold">{mealName(slot)}</h2>
        {slot.startsAt && <span className="text-xs font-semibold text-ink-3">{hhmm(slot.startsAt)}</span>}
        <span className="flex-1" />
        {items.length > 0 && !hideNumbers && (
          <span className="num text-sm font-bold text-ink-2">
            {int(kcal)} {t("n.kcal")}
          </span>
        )}
        {profile.editable && (
          <Link to={addLink} className="press grid size-[30px] place-items-center rounded-full text-accent" style={{ background: "var(--accent-soft)" }} aria-label={t("today.addTo", { meal: mealName(slot) })}>
            <Icon name="plus" size={18} />
          </Link>
        )}
      </div>
      {profile.editable && <Planned slot={slot} profile={profile} day={day} />}
      {entries.length === 0 ? (
        profile.editable ? (
          <EmptyMeal slot={slot} profile={profile} day={day} today={today} addLink={addLink} />
        ) : (
          <div className="rounded-[18px] border-[1.5px] border-dashed px-4 py-3 text-sm font-bold text-ink-3" style={{ borderColor: "var(--line-strong)" }}>
            {t("meal.empty")}
          </div>
        )
      ) : (
        <ul className="glass overflow-hidden rounded-3xl">
          {entries.map((e, n) => (
            <EntryRow key={e.id} entry={e} first={n === 0} hideNumbers={hideNumbers} icon={look} onOpen={profile.editable ? () => setEditing(e.id) : undefined} />
          ))}
        </ul>
      )}
      {editing && entries.find((e) => e.id === editing) && (
        <EditSheet
          entry={entries.find((e) => e.id === editing)!}
          meals={data.meals}
          onClose={() => setEditing(null)}
          onDelete={(e) => {
            setEditing(null);
            onDelete(e);
          }}
        />
      )}
    </section>
  );
}

function EmptyMeal({ slot, profile, day, today, addLink }: { slot: MealSlot; profile: Profile; day: string; today: string; addLink: string }) {
  const { data: last } = useLastMeal(profile.id, slot.key, day, day <= today);
  const repeat = useRepeatMeal(profile.id);
  const del = useDeleteMeal();
  const when = last && last.day === addDays(day, -1) ? t("today.yesterdayWhen") : t("today.lastWeekday");
  return (
    <div className="flex gap-2">
      <Link to={addLink} className="press flex min-h-[52px] flex-1 items-center gap-2 rounded-[18px] border-[1.5px] border-dashed px-4 text-sm font-bold text-ink-3" style={{ borderColor: "var(--line-strong)" }}>
        <Icon name="plus" size={18} /> {t("today.addTo", { meal: mealName(slot).toLowerCase() })}
      </Link>
      {last && (
        <button
          disabled={repeat.isPending}
          onClick={() =>
            repeat.mutate(
              { fromDay: last.day, meal: slot.key, toDay: day },
              {
                onSuccess: (r) =>
                  toast(t("today.repeated", { when }), {
                    label: t("today.undo"),
                    run: () => r.entryIds.forEach((id) => del.mutate(id)),
                  }),
              },
            )
          }
          className="press flex max-w-[46%] flex-col items-start justify-center rounded-[18px] px-3 py-1.5 text-left"
          style={{ background: "var(--accent-soft)" }}
          title={last.names.join(", ")}
        >
          <span className="flex items-center gap-1 text-sm font-extrabold text-accent">
            <Icon name="repeat" size={16} /> {t("today.asBefore", { when })}
          </span>
          <span className="w-full truncate text-[11px] font-semibold text-ink-2">{t("today.asBeforeHint", { names: last.names.join(", "), kcal: int(last.kcal) })}</span>
        </button>
      )}
    </div>
  );
}

function EntryRow({ entry, first, hideNumbers, icon, onOpen }: { entry: Entry; first: boolean; hideNumbers: boolean; icon: ReturnType<typeof mealLook>; onOpen?: () => void }) {
  const a = entry.items.reduce(
    (s, i) => ({ kcal: s.kcal + i.amounts.kcal, p: s.p + i.amounts.protein, f: s.f + i.amounts.fat, c: s.c + i.amounts.carbs, g: s.g + i.grams }),
    { kcal: 0, p: 0, f: 0, c: 0, g: 0 },
  );
  const photo = entry.photoIds[0];
  const [expanded, setExpanded] = useState(false);
  const many = entry.items.length > 1;
  return (
    <li className={first ? "" : "border-t border-line"}>
      <div className="flex items-center gap-3 px-3.5 py-2.5">
        <button onClick={onOpen} disabled={!onOpen} className="flex min-w-0 flex-1 items-center gap-3 text-left">
          {photo ? (
            <img src={`/api/photos/${photo}`} alt="" loading="lazy" className="size-11 shrink-0 rounded-xl object-cover" />
          ) : (
            <span className="grid size-11 shrink-0 place-items-center rounded-xl" style={{ background: `color-mix(in oklab, ${icon.color} 12%, transparent)`, color: icon.color }}>
              <Icon name={icon.icon} size={20} />
            </span>
          )}
          <span className="min-w-0 flex-1">
            <span className="block truncate text-[15px] font-bold leading-5">{entry.items.map((i) => i.name).join(", ")}</span>
            <span className="num block truncate text-xs font-semibold text-ink-2">
              {int(a.g)} {t("n.g")}
              {!hideNumbers && ` · ${t("n.protein1")} ${int(a.p)} · ${t("n.fat1")} ${int(a.f)} · ${t("n.carbs1")} ${int(a.c)}`}
            </span>
            {entry.prompt && <span className="block truncate text-xs italic text-ink-3">«{entry.prompt.replace(/\n/g, " · ")}»</span>}
          </span>
        </button>
        {!hideNumbers && (
          <span className="num shrink-0 text-right">
            <span className="text-base font-extrabold">{int(a.kcal)}</span>
            <span className="block text-[11px] font-semibold leading-3 text-ink-3">{t("n.kcal")}</span>
          </span>
        )}
        {many && (
          <button onClick={() => setExpanded(!expanded)} className="-mr-1 grid size-8 shrink-0 place-items-center rounded-full text-ink-3" aria-expanded={expanded} aria-label="…">
            <Icon name={expanded ? "up" : "down"} size={18} />
          </button>
        )}
      </div>
      {expanded && (
        <ul className="fade space-y-1 pb-2.5 pl-[70px] pr-4 text-[13px] font-semibold">
          {entry.items.map((i) => (
            <li key={i.id} className="flex gap-2">
              <span className="min-w-0 flex-1 truncate">{i.name}</span>
              <span className="num text-ink-2">
                {num(i.grams)} {t("n.g")}
                {!hideNumbers && ` · ${int(i.amounts.kcal)} ${t("n.kcal")}`}
              </span>
            </li>
          ))}
        </ul>
      )}
    </li>
  );
}

function EditSheet({ entry, meals, onClose, onDelete }: { entry: Entry; meals: MealSlot[]; onClose: () => void; onDelete: (e: Entry) => void }) {
  const edit = useEditEntry();
  const [grams, setGrams] = useState<Record<string, string>>({});
  function saveGrams(itemId: string, original: number) {
    const v = Number(grams[itemId]);
    if (grams[itemId] === undefined || !(v > 0) || v === original) return;
    edit.grams.mutate({ entryId: entry.id, itemId, grams: v });
  }
  const step = (itemId: string, current: number, d: number) => {
    const v = Math.max(5, Math.round((Number(grams[itemId] ?? current) + d) / 5) * 5);
    setGrams({ ...grams, [itemId]: String(v) });
    edit.grams.mutate({ entryId: entry.id, itemId, grams: v });
    navigator.vibrate?.(8);
  };
  return (
    <Sheet title={t("today.edit")} onClose={onClose}>
      {(entry.photoIds.length > 0 || entry.prompt) && (
        <div className="mb-4 flex items-start gap-2 rounded-2xl bg-surface-2 p-3">
          {entry.photoIds.map((id) => (
            <img key={id} src={`/api/photos/${id}`} alt="" className="size-16 shrink-0 rounded-xl object-cover" />
          ))}
          {entry.prompt && <p className="text-sm italic text-ink-2">«{entry.prompt.replace(/\n/g, " · ")}»</p>}
        </div>
      )}
      <ul className="divide-y divide-line">
        {entry.items.map((i) => {
          const g = grams[i.id] ?? String(i.grams);
          const k = Number(g) > 0 ? Number(g) / i.grams : 1;
          return (
            <li key={i.id} className="flex items-center gap-2 py-2.5">
              <div className="min-w-0 flex-1">
                <div className="truncate text-[15px] font-bold">{i.name}</div>
                <div className="num text-xs font-semibold text-ink-2">
                  {int(i.amounts.kcal * k)} {t("n.kcal")} · {t("n.protein1")} {num(i.amounts.protein * k)} · {t("n.fat1")} {num(i.amounts.fat * k)} · {t("n.carbs1")} {num(i.amounts.carbs * k)}
                </div>
              </div>
              <div className="flex h-9 shrink-0 items-center rounded-xl bg-surface-2">
                <button className="grid h-9 w-8 place-items-center text-ink-2" onClick={() => step(i.id, i.grams, -10)} aria-label="−10">
                  −
                </button>
                <input
                  type="number"
                  inputMode="decimal"
                  className="num w-12 bg-transparent text-center text-[15px] font-bold outline-none"
                  value={g}
                  aria-label={t("add.grams")}
                  onChange={(e) => setGrams({ ...grams, [i.id]: e.target.value })}
                  onBlur={() => saveGrams(i.id, i.grams)}
                  onKeyDown={(e) => e.key === "Enter" && (e.target as HTMLInputElement).blur()}
                />
                <button className="grid h-9 w-8 place-items-center text-ink-2" onClick={() => step(i.id, i.grams, 10)} aria-label="+10">
                  +
                </button>
              </div>
              <span className="text-xs font-semibold text-ink-3">{t("n.g")}</span>
              <button onClick={() => edit.removeItem.mutate({ entryId: entry.id, itemId: i.id })} className="grid size-8 place-items-center rounded-full text-ink-3 hover:text-danger" aria-label={t("today.delete")}>
                <Icon name="close" size={18} />
              </button>
            </li>
          );
        })}
      </ul>
      {meals.length > 1 && (
        <div className="mt-4">
          <div className="mb-2 text-[13px] font-bold uppercase tracking-wider text-ink-2">{t("meal.moveTo")}</div>
          <div className="flex flex-wrap gap-1.5">
            {meals
              .filter((m) => m.key !== entry.meal)
              .map((m) => (
                <button
                  key={m.key}
                  onClick={() => {
                    edit.move.mutate({ entryId: entry.id, meal: m.key });
                    onClose();
                  }}
                  className="press flex items-center gap-1.5 rounded-full bg-surface-2 px-3 py-1.5 text-sm font-bold"
                >
                  <span style={{ color: mealLook(m).color }}>
                    <Icon name={mealLook(m).icon} size={16} />
                  </span>
                  {mealName(m)}
                </button>
              ))}
          </div>
        </div>
      )}
      <div className="mt-5 flex gap-2">
        <button className="btn btn-ghost flex-1 !text-danger" style={{ background: "color-mix(in oklab, var(--bad) 10%, transparent)" }} onClick={() => onDelete(entry)}>
          <Icon name="trash" size={18} /> {t("meal.deleteEntry")}
        </button>
        <button className="btn flex-1" onClick={onClose}>
          <Icon name="check" size={18} /> {t("meal.done")}
        </button>
      </div>
    </Sheet>
  );
}

/** Vitamins and minerals: the three most lacking, the rest on demand. */
function Micro({ day }: { day: DayView }) {
  const [all, setAll] = useState(false);
  const s = day.totals;
  const list = Object.entries(day.targets.micro)
    .map(([key, target]) => ({ key, target, value: s.nutrients[key] ?? 0, pct: target > 0 ? (s.nutrients[key] ?? 0) / target : 1 }))
    .sort((a, b) => a.pct - b.pct);
  if (list.length === 0) return null;
  const sources = (key: string) =>
    day.entries
      .flatMap((e) => e.items)
      .filter((i) => (i.amounts.nutrients[key] ?? 0) > 0)
      .sort((a, b) => (b.amounts.nutrients[key] ?? 0) - (a.amounts.nutrients[key] ?? 0))
      .slice(0, 2)
      .map((i) => i.name.toLowerCase());
  const unit = (key: string) => t(key.endsWith("_ug") ? "unit.ug" : "unit.mg");
  return (
    <section className="glass rise rounded-3xl p-4">
      <div className="mb-3 flex items-center">
        <h2 className="flex-1 text-[17px] font-extrabold">{all ? t("today.micro") : t("today.lacking")}</h2>
        <button className="text-sm font-bold text-accent" onClick={() => setAll(!all)}>
          {all ? t("today.hideMicro") : `${t("today.allMicro", { n: list.length })} ›`}
        </button>
      </div>
      {all ? (
        <div className="grid grid-cols-2 gap-x-4 gap-y-3">
          {list.map((m) => (
            <MacroBar key={m.key} label={t(`n.${m.key}` as MessageKey)} value={m.value} target={m.target} color={m.pct < 0.5 ? "var(--warn)" : "var(--good)"} unit={unit(m.key)} />
          ))}
        </div>
      ) : (
        <ul className="space-y-2.5">
          {list.slice(0, 3).map((m) => {
            const src = sources(m.key);
            return (
              <li key={m.key} className="flex items-center gap-3">
                <MiniRing value={m.value} target={m.target} color={m.pct < 0.5 ? "var(--warn)" : "var(--good)"} size={34} stroke={4}>
                  <span className="num text-[9px] font-extrabold">{Math.round(m.pct * 100)}</span>
                </MiniRing>
                <span className="min-w-0 flex-1">
                  <span className="block text-[15px] font-bold">{t(`n.${m.key}` as MessageKey)}</span>
                  <span className="block truncate text-xs font-semibold text-ink-2">
                    {num(m.value)} / {num(m.target)} {unit(m.key)}
                    {src.length > 0 && ` · ${t("today.foundIn", { names: src.join(", ") })}`}
                  </span>
                </span>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}

/** A dish from the plan for this meal that the person has not eaten yet: one tap logs it. */
function Planned({ slot, profile, day }: { slot: MealSlot; profile: Profile; day: string }) {
  const { data } = usePlan(day, 1);
  const eat = useEatPlanned();
  const rows = (data?.items ?? []).flatMap((i) =>
    i.day === day && i.meal === slot.key ? i.portions.filter((p) => p.profileId === profile.id && p.entryId == null && p.grams != null).map((p) => ({ item: i, grams: p.grams! })) : [],
  );
  if (rows.length === 0) return null;
  return (
    <div className="mb-2 space-y-1.5">
      {rows.map(({ item, grams }) => (
        <div key={item.id} className="flex items-center gap-2 rounded-[18px] border-[1.5px] border-dashed px-3 py-2" style={{ borderColor: "var(--line-strong)" }}>
          <Icon name="calendar" size={16} className="shrink-0 text-ink-3" />
          <span className="min-w-0 flex-1 truncate text-sm font-semibold text-ink-2">
            {t("plan.byPlan", { name: item.name })} · {int(grams)} {t("n.g")}
          </span>
          <button
            className="press shrink-0 rounded-full px-3 py-1 text-[13px] font-bold text-accent"
            style={{ background: "var(--accent-soft)" }}
            disabled={eat.isPending}
            onClick={() => eat.mutate({ id: item.id, profileId: profile.id }, { onSuccess: (r) => toast(eatenText(r.ranOut)) })}
          >
            {t("plan.ateShort")}
          </button>
        </div>
      ))}
    </div>
  );
}
