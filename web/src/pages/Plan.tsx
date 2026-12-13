import { useRef, useState, type ChangeEvent } from "react";
import { useSearchParams } from "react-router";
import { ApiError } from "../api/client";
import {
  useAddPlanItem,
  useAiStatus,
  useDeletePlanItem,
  useEatPlanned,
  useFridge,
  useMe,
  usePlan,
  usePlanJob,
  usePlanNow,
  useProfiles,
  useReplacePlanItem,
  useShopping,
  useStartWeek,
  type PlanAsk,
} from "../api/hooks";
import { PLAN_MEALS, type PlanDish, type PlanItem, type PlanMeal, type PlanNow, type PlanPersonDay, type Profile } from "../api/types";
import { FridgeCard } from "../components/Fridge";
import { Icon } from "../components/Icon";
import { shrink } from "../components/MealChat";
import { Card, Screen } from "../components/Screen";
import { Sheet } from "../components/Sheet";
import { toast } from "../components/Toast";
import { dayLabel, int, isoDay, num, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";

const mealOf = (m: string) => t(`meal.${m}` as MessageKey);

/** The meal for "cook now" by the clock: before 10 breakfast, before 15 lunch, before 21 dinner, then a snack. */
export function mealByClock(hour: number): PlanMeal {
  return hour < 10 ? "BREAKFAST" : hour < 15 ? "LUNCH" : hour < 21 ? "DINNER" : "SNACK";
}

/** «Записано в дневник» and what ran out in the fridge */
export const eatenText = (ranOut: string[] | null | undefined) =>
  ranOut?.length ? `${t("plan.eatenAll")}. ${t("fridge.ranOut", { names: ranOut.join(", ") })}` : t("plan.eatenAll");

const errorText = (e: unknown) => t(`error.${e instanceof ApiError ? e.code : "generic"}` as MessageKey);

/** «План»: cook now from what is at home, the week's menu, the shopping list. */
export function Plan() {
  const today = isoDay(new Date());
  const { data: plan } = usePlan(today, 7);
  const { data: profiles } = useProfiles();
  const { data: ai } = useAiStatus();
  const running = plan?.job?.status === "RUNNING";
  const { data: job } = usePlanJob(running);
  const busy = running && job?.status !== "DONE" && job?.status !== "FAILED";
  const [params, setParams] = useSearchParams();
  const cook = params.get("cook");
  const [sheet, setSheet] = useState<"now" | "week" | null>(cook ? "now" : null);
  const [wish, setWish] = useState(cook ? t("fridge.useFirst", { names: cook }) : "");
  const family = profiles ?? [];
  const cookNow = (message: string) => {
    setWish(message);
    setSheet("now");
  };
  const close = () => {
    setSheet(null);
    setWish("");
    if (cook) setParams({}, { replace: true });
  };

  return (
    <Screen title={t("plan.title")}>
      <div className="space-y-4">
        {ai && !ai.enabled && (
          <Card>
            <p className="text-[14px] font-medium text-ink-2">{t("error.ai_disabled")}</p>
          </Card>
        )}
        <div className="grid grid-cols-2 gap-3">
          <button className="glass rise press flex flex-col items-start gap-2 rounded-3xl p-4 text-left" onClick={() => cookNow("")} disabled={!ai?.enabled}>
            <span className="grid size-11 place-items-center rounded-2xl text-accent" style={{ background: "var(--accent-soft)" }}>
              <Icon name="utensils" size={22} />
            </span>
            <span className="text-[15px] font-extrabold leading-5">{t("plan.now")}</span>
            <span className="text-[12px] font-medium leading-4 text-ink-2">{t("plan.nowHint")}</span>
          </button>
          <button className="glass rise press flex flex-col items-start gap-2 rounded-3xl p-4 text-left" onClick={() => setSheet("week")} disabled={!ai?.enabled || busy}>
            <span className="grid size-11 place-items-center rounded-2xl text-accent" style={{ background: "var(--accent-soft)" }}>
              <Icon name="calendar" size={22} />
            </span>
            <span className="text-[15px] font-extrabold leading-5">{t("plan.week")}</span>
            <span className="text-[12px] font-medium leading-4 text-ink-2">{t("plan.weekHint")}</span>
          </button>
        </div>

        {busy && (
          <Card className="flex items-center gap-3">
            <span className="size-5 shrink-0 animate-spin rounded-full border-2 border-accent/30 border-t-accent" />
            <span className="text-[14px] font-bold">{t("plan.making")}</span>
          </Card>
        )}
        {!busy && job && job.status === "FAILED" && (
          <p className="text-center text-[13px] font-semibold" style={{ color: "var(--bad)" }} role="alert">
            {t(`error.${job.error ?? "generic"}` as MessageKey)}
          </p>
        )}
        {!busy && plan?.job?.status === "DONE" && plan.job.comment && <p className="px-1 text-[13px] font-medium text-ink-2">{plan.job.comment}</p>}

        <FridgeCard onCook={cookNow} />
        {plan && <Week items={plan.items} days={plan.days} today={today} family={family} />}
        {plan && <Shopping list={plan.shopping} />}
      </div>
      {sheet === "now" && family.length > 0 && <NowSheet family={family} today={today} wish={wish} onClose={close} />}
      {sheet === "week" && <WeekSheet family={family} today={today} onClose={close} />}
    </Screen>
  );
}

// --- asking: photos, text, who eats -------------------------------------------------------------------------------

function useAsk(family: Profile[], wish = "") {
  const { data: me } = useMe();
  const [photos, setPhotos] = useState<{ blob: Blob; url: string }[]>([]);
  const [message, setMessage] = useState(wish);
  const [who, setWho] = useState<string[]>(() => family.map((p) => p.id));
  const ask: PlanAsk = { photos: photos.map((p) => p.blob), message, profileIds: who.length ? who : me?.profileId ? [me.profileId] : [] };
  return { photos, setPhotos, message, setMessage, who, setWho, ask };
}

function AskFields({ family, state, placeholder, stocked = false }: { family: Profile[]; state: ReturnType<typeof useAsk>; placeholder: string; stocked?: boolean }) {
  const cameraRef = useRef<HTMLInputElement>(null);
  const fileRef = useRef<HTMLInputElement>(null);
  async function onFiles(e: ChangeEvent<HTMLInputElement>) {
    const files = [...(e.target.files ?? [])].slice(0, 6 - state.photos.length);
    e.target.value = "";
    const added = await Promise.all(
      files.map(async (f) => {
        const blob = await shrink(f);
        return { blob, url: URL.createObjectURL(blob) };
      }),
    );
    state.setPhotos([...state.photos, ...added]);
  }
  const toggle = (id: string) => state.setWho(state.who.includes(id) ? state.who.filter((x) => x !== id) : [...state.who, id]);
  return (
    <div className="space-y-3">
      <div>
        <p className="mb-1.5 text-[13px] font-semibold text-ink-2">{stocked ? t("fridge.photosOptional") : t("plan.home")}</p>
        <div className="flex flex-wrap items-center gap-2">
          {state.photos.map((p, i) => (
            <span key={p.url} className="relative">
              <img src={p.url} alt="" className="size-16 rounded-2xl object-cover" />
              <button className="absolute -right-1.5 -top-1.5 grid size-6 place-items-center rounded-full bg-surface-3 text-ink-2" onClick={() => state.setPhotos(state.photos.filter((_, j) => j !== i))} aria-label="✕">
                <Icon name="close" size={14} />
              </button>
            </span>
          ))}
          {state.photos.length < 6 && (
            <>
              <button type="button" onClick={() => cameraRef.current?.click()} className="grid size-16 place-items-center rounded-2xl text-accent" style={{ background: "var(--accent-soft)" }} aria-label={t("ai.camera")}>
                <Icon name="camera" size={24} />
              </button>
              <button type="button" onClick={() => fileRef.current?.click()} className="grid size-16 place-items-center rounded-2xl text-accent" style={{ background: "var(--accent-soft)" }} aria-label={t("ai.gallery")}>
                <Icon name="photo" size={24} />
              </button>
            </>
          )}
          <input ref={cameraRef} type="file" accept="image/*" capture="environment" className="hidden" onChange={onFiles} />
          <input ref={fileRef} type="file" accept="image/*" multiple className="hidden" onChange={onFiles} />
        </div>
      </div>
      <textarea className="field min-h-20 w-full resize-none" placeholder={placeholder} value={state.message} maxLength={500} onChange={(e) => state.setMessage(e.target.value)} />
      {family.length > 1 && (
        <div>
          <p className="mb-1.5 text-[13px] font-semibold text-ink-2">{t("plan.who")}</p>
          <div className="flex flex-wrap gap-2">
            {family.map((p) => (
              <button key={p.id} type="button" onClick={() => toggle(p.id)} className={`rounded-full px-3.5 py-2 text-[13px] font-bold transition ${state.who.includes(p.id) ? "bg-accent text-accent-ink" : "bg-accent/10 text-accent"}`}>
                {p.name}
              </button>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}

function MealPick({ value, multi, onChange }: { value: string[]; multi: boolean; onChange: (v: string[]) => void }) {
  return (
    <div className="flex flex-wrap gap-2">
      {PLAN_MEALS.map((m) => {
        const on = value.includes(m);
        return (
          <button
            key={m}
            type="button"
            onClick={() => onChange(multi ? (on ? value.filter((x) => x !== m) : PLAN_MEALS.filter((x) => x === m || value.includes(x))) : [m])}
            className={`rounded-full px-3.5 py-2 text-[13px] font-bold transition ${on ? "bg-accent text-accent-ink" : "bg-accent/10 text-accent"}`}
          >
            {mealOf(m)}
          </button>
        );
      })}
    </div>
  );
}

// --- cook now -----------------------------------------------------------------------------------------------------

function NowSheet({ family, today, wish, onClose }: { family: Profile[]; today: string; wish: string; onClose: () => void }) {
  const state = useAsk(family, wish);
  const [meal, setMeal] = useState<string>(mealByClock(new Date().getHours()));
  const now = usePlanNow();
  const { data: fridge } = useFridge();
  const stocked = (fridge?.items.length ?? 0) > 0;
  const ready = stocked || state.ask.photos.length > 0 || state.message.trim().length > 0;
  return (
    <Sheet title={t("plan.now")} onClose={onClose}>
      {!now.data ? (
        <div className="space-y-4">
          <MealPick value={[meal]} multi={false} onChange={(v) => setMeal(v[0])} />
          {stocked && <p className="text-[13px] font-medium text-ink-2">{t("fridge.fromFridge", { n: fridge!.items.length })}</p>}
          <AskFields family={family} state={state} placeholder={t("plan.nowPlaceholder")} stocked={stocked} />
          {now.error && (
            <p className="text-[13px] font-semibold" style={{ color: "var(--bad)" }} role="alert">
              {errorText(now.error)}
            </p>
          )}
          <button className="btn w-full" disabled={!ready || now.isPending || state.ask.profileIds.length === 0} onClick={() => now.mutate({ ...state.ask, meal, day: today })}>
            {now.isPending ? t("plan.thinking") : t("plan.suggest")}
          </button>
        </div>
      ) : (
        <NowResult result={now.data} meal={meal} today={today} onAgain={() => now.reset()} onDone={onClose} />
      )}
    </Sheet>
  );
}

function NowResult({ result, meal, today, onAgain, onDone }: { result: PlanNow; meal: string; today: string; onAgain: () => void; onDone: () => void }) {
  const add = useAddPlanItem();
  const eat = useEatPlanned();
  const { data: profiles } = useProfiles();
  const editable = new Set((profiles ?? []).filter((p) => p.editable).map((p) => p.id));
  const portions = (d: PlanDish) => d.portions.filter((p) => p.grams != null).map((p) => ({ profileId: p.profileId, grams: p.grams! }));

  async function plan(d: PlanDish, eaten: boolean) {
    const item = await add.mutateAsync({ day: today, meal, dish: d, portions: portions(d) });
    const ranOut: string[] = [];
    if (eaten) {
      for (const p of item.portions)
        if (editable.has(p.profileId)) ranOut.push(...((await eat.mutateAsync({ id: item.id, profileId: p.profileId })).ranOut ?? []));
    }
    toast(eaten ? eatenText(ranOut) : t("plan.planned", { meal: mealOf(meal).toLowerCase() }));
    onDone();
  }

  return (
    <div className="space-y-3">
      {result.comment && <p className="text-[14px] font-medium text-ink-2">{result.comment}</p>}
      {result.dishes.length === 0 && <p className="text-[14px] font-semibold">{t("plan.nothing")}</p>}
      {result.dishes.map((d, i) => (
        <div key={i} className="space-y-2 rounded-3xl bg-surface-2 p-4">
          <div className="text-[16px] font-extrabold leading-5">{d.name}</div>
          {d.why && <p className="text-[13px] font-medium leading-5 text-ink-2">{d.why}</p>}
          <Ingredients list={d.ingredients} />
          <PortionChips portions={d.portions} kcal100={d.kcal100} />
          <div className="flex gap-2 pt-1">
            <button className="btn btn-ghost flex-1" disabled={add.isPending || eat.isPending || portions(d).length === 0} onClick={() => plan(d, false)}>
              {t("plan.toPlan")}
            </button>
            <button className="btn flex-1" disabled={add.isPending || eat.isPending || portions(d).length === 0} onClick={() => plan(d, true)}>
              {t("plan.ateNow")}
            </button>
          </div>
        </div>
      ))}
      {(add.error || eat.error) && (
        <p className="text-[13px] font-semibold" style={{ color: "var(--bad)" }} role="alert">
          {errorText(add.error ?? eat.error)}
        </p>
      )}
      <button className="mx-auto block text-[13px] font-bold text-ink-3" onClick={onAgain}>
        {t("plan.again")}
      </button>
    </div>
  );
}

function Ingredients({ list }: { list: { name: string; grams: number; atHome?: boolean }[] }) {
  if (list.length === 0) return null;
  return (
    <p className="text-[13px] font-medium leading-5 text-ink-2">
      {list.map((i, n) => (
        <span key={n}>
          {n > 0 && " · "}
          <span className={i.atHome ? "font-bold text-accent" : undefined}>{i.name}</span> {int(i.grams)} {t("n.g")}
        </span>
      ))}
    </p>
  );
}

function PortionChips({ portions, kcal100 }: { portions: { profileId: string; name: string; grams: number | null; entryId: string | null }[]; kcal100: number }) {
  return (
    <div className="flex flex-wrap gap-1.5">
      {portions.map((p) => (
        <span key={p.profileId} className="rounded-full bg-surface px-2.5 py-1 text-[12px] font-bold" style={p.grams == null ? { color: "var(--ink-3)" } : undefined}>
          {p.name} · {p.grams == null ? t("plan.full") : `${int(p.grams)} ${t("n.g")} · ${int((p.grams * kcal100) / 100)} ${t("n.kcal")}`}
          {p.entryId && " ✓"}
        </span>
      ))}
    </div>
  );
}

// --- the week -----------------------------------------------------------------------------------------------------

function WeekSheet({ family, today, onClose }: { family: Profile[]; today: string; onClose: () => void }) {
  const { data: fridge } = useFridge();
  const stocked = (fridge?.items.length ?? 0) > 0;
  const state = useAsk(family);
  const [meals, setMeals] = useState<string[]>(["LUNCH", "DINNER"]);
  const [from, setFrom] = useState(today);
  const start = useStartWeek();
  const tomorrow = isoDay(new Date(Date.now() + 86400000));
  return (
    <Sheet title={t("plan.week")} onClose={onClose}>
      <div className="space-y-4">
        <div>
          <p className="mb-1.5 text-[13px] font-semibold text-ink-2">{t("plan.from")}</p>
          <div className="flex gap-2">
            {[today, tomorrow].map((d) => (
              <button key={d} type="button" onClick={() => setFrom(d)} className={`rounded-full px-3.5 py-2 text-[13px] font-bold ${from === d ? "bg-accent text-accent-ink" : "bg-accent/10 text-accent"}`}>
                {dayLabel(d, today)}
              </button>
            ))}
          </div>
        </div>
        <div>
          <p className="mb-1.5 text-[13px] font-semibold text-ink-2">{t("plan.meals")}</p>
          <MealPick value={meals} multi onChange={setMeals} />
        </div>
        {stocked && <p className="text-[13px] font-medium text-ink-2">{t("fridge.fromFridge", { n: fridge!.items.length })}</p>}
        <AskFields family={family} state={state} placeholder={t("plan.weekPlaceholder")} stocked={stocked} />
        <p className="text-xs text-ink-3">{t("plan.weekNote")}</p>
        {start.error && (
          <p className="text-[13px] font-semibold" style={{ color: "var(--bad)" }} role="alert">
            {errorText(start.error)}
          </p>
        )}
        <button
          className="btn w-full"
          disabled={meals.length === 0 || start.isPending || state.ask.profileIds.length === 0}
          onClick={() => start.mutate({ ...state.ask, meals, from }, { onSuccess: onClose })}
        >
          {t("plan.make")}
        </button>
      </div>
    </Sheet>
  );
}

function Week({ items, days, today, family }: { items: PlanItem[]; days: { day: string; people: PlanPersonDay[] }[]; today: string; family: Profile[] }) {
  if (items.length === 0) {
    return (
      <Card>
        <p className="text-[14px] font-medium text-ink-2">{t("plan.empty")}</p>
      </Card>
    );
  }
  const byDay = new Map<string, PlanItem[]>();
  for (const i of items) byDay.set(i.day, [...(byDay.get(i.day) ?? []), i]);
  return (
    <div className="space-y-4">
      {[...byDay.entries()].map(([day, list]) => {
        const check = days.find((d) => d.day === day)?.people ?? [];
        const date = new Date(day + "T12:00:00").toLocaleDateString("ru", { weekday: "long", day: "numeric", month: "long" });
        return (
          <section key={day} className="rise space-y-2">
            <div className="flex flex-wrap items-baseline gap-x-2 px-1">
              <h2 className="text-[17px] font-extrabold">{dayLabel(day, today)}</h2>
              {dayLabel(day, today) !== date && <span className="text-xs font-semibold text-ink-3">{date}</span>}
            </div>
            {check.length > 0 && (
              <div className="flex flex-wrap gap-1.5 px-1">
                {check.map((c) => (
                  <span key={c.profileId} className="rounded-full px-2.5 py-1 text-[12px] font-bold" style={statusStyle(c.status)} title={t("plan.checkHint", { planned: int(c.plannedKcal), expected: int(c.expectedKcal) })}>
                    {c.name}: {t(`plan.status.${c.status}` as MessageKey)}
                  </span>
                ))}
              </div>
            )}
            <ul className="glass overflow-hidden rounded-3xl">
              {PLAN_MEALS.flatMap((m) => list.filter((i) => i.meal === m)).map((i, n) => (
                <PlanRow key={i.id} item={i} first={n === 0} today={today} family={family} />
              ))}
            </ul>
          </section>
        );
      })}
    </div>
  );
}

function statusStyle(s: PlanPersonDay["status"]) {
  const c = s === "OK" ? "var(--good)" : "var(--warn)";
  return { background: `color-mix(in oklab, ${c} 14%, transparent)`, color: c };
}

function PlanRow({ item, first, today, family }: { item: PlanItem; first: boolean; today: string; family: Profile[] }) {
  const [open, setOpen] = useState(false);
  const editable = new Set(family.filter((p) => p.editable).map((p) => p.id));
  const eat = useEatPlanned();
  const del = useDeletePlanItem();
  const replace = useReplacePlanItem();
  const [wish, setWish] = useState("");
  const eaten = item.portions.some((p) => p.entryId);
  const canEat = item.day <= today;
  return (
    <li className={first ? "" : "border-t border-line"}>
      <button className="flex w-full items-start gap-3 p-4 text-left" onClick={() => setOpen(!open)}>
        <span className="min-w-0 flex-1">
          <span className="block text-xs font-bold text-ink-3">{mealOf(item.meal)}</span>
          <span className="block text-[15px] font-extrabold leading-5">{item.name}</span>
          <span className="mt-1.5 block">
            <PortionChips portions={item.portions} kcal100={item.kcal100} />
          </span>
        </span>
        <Icon name={open ? "up" : "down"} size={18} className="mt-1 text-ink-3" />
      </button>
      {open && (
        <div className="space-y-3 px-4 pb-4">
          {item.note && <p className="text-[13px] font-medium leading-5 text-ink-2">{item.note}</p>}
          <Ingredients list={item.ingredients} />
          <p className="text-xs font-semibold text-ink-3">
            {t("plan.per100", { kcal: int(item.kcal100), p: num(item.protein100), f: num(item.fat100), c: num(item.carbs100) })}
          </p>
          {canEat && (
            <div className="flex flex-wrap gap-2">
              {item.portions
                .filter((p) => !p.entryId && editable.has(p.profileId))
                .map((p) => (
                  <button key={p.profileId} className="btn !px-3.5 !py-2 text-[13px]" disabled={eat.isPending} onClick={() => eat.mutate({ id: item.id, profileId: p.profileId }, { onSuccess: (r) => toast(eatenText(r.ranOut)) })}>
                    <Icon name="check" size={16} /> {t("plan.ate", { name: p.name })}
                  </button>
                ))}
            </div>
          )}
          {!eaten && (
            <div className="flex items-center gap-2">
              <input className="field min-w-0 flex-1 !py-2 text-[14px]" placeholder={t("plan.wish")} value={wish} maxLength={300} onChange={(e) => setWish(e.target.value)} />
              <button className="btn btn-ghost shrink-0 !px-3 !py-2 text-[13px]" disabled={replace.isPending} onClick={() => replace.mutate({ id: item.id, message: wish }, { onSuccess: () => setWish("") })}>
                {replace.isPending ? <span className="size-4 animate-spin rounded-full border-2 border-current/30 border-t-current" /> : <Icon name="repeat" size={16} />} {t("plan.replace")}
              </button>
            </div>
          )}
          {(eat.error || replace.error || del.error) && (
            <p className="text-[13px] font-semibold" style={{ color: "var(--bad)" }} role="alert">
              {errorText(eat.error ?? replace.error ?? del.error)}
            </p>
          )}
          <button className="flex items-center gap-1.5 text-[13px] font-bold" style={{ color: "var(--bad)" }} disabled={del.isPending} onClick={() => del.mutate(item.id)}>
            <Icon name="trash" size={16} /> {t("plan.remove")}
          </button>
        </div>
      )}
    </li>
  );
}

// --- shopping -----------------------------------------------------------------------------------------------------

function Shopping({ list }: { list: { id: string; name: string; grams: number | null; done: boolean }[] }) {
  const s = useShopping();
  const [name, setName] = useState("");
  const add = () => {
    const n = name.trim();
    if (!n) return;
    s.add.mutate({ name: n }, { onSuccess: () => setName("") });
  };
  return (
    <Card className="space-y-3">
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-lg font-bold">{t("plan.shopping")}</h2>
        {list.some((x) => x.done) && (
          <button className="text-[13px] font-bold text-ink-3" onClick={() => s.clearDone.mutate()}>
            {t("plan.clearDone")}
          </button>
        )}
      </div>
      {list.length === 0 && <p className="text-[13px] font-medium text-ink-2">{t("plan.shoppingEmpty")}</p>}
      <ul className="space-y-1">
        {list.map((x) => (
          <li key={x.id} className="flex items-center gap-3">
            <button
              className="grid size-6 shrink-0 place-items-center rounded-lg border-2"
              style={x.done ? { background: "var(--accent)", borderColor: "var(--accent)", color: "var(--accent-ink)" } : { borderColor: "var(--line-strong)" }}
              onClick={() => s.done.mutate({ id: x.id, done: !x.done })}
              aria-label={x.name}
            >
              {x.done && <Icon name="check" size={14} />}
            </button>
            <span className={`min-w-0 flex-1 py-1.5 text-[15px] font-semibold ${x.done ? "text-ink-3 line-through" : ""}`}>{x.name}</span>
            {x.grams != null && x.grams > 0 && <span className="num text-[13px] font-bold text-ink-2">{grams(x.grams)}</span>}
            <button className="p-1 text-ink-3" onClick={() => s.remove.mutate(x.id)} aria-label={t("plan.remove")}>
              <Icon name="close" size={16} />
            </button>
          </li>
        ))}
      </ul>
      <form
        className="flex gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          add();
        }}
      >
        <input className="field min-w-0 flex-1 !py-2" placeholder={t("plan.addItem")} value={name} maxLength={100} onChange={(e) => setName(e.target.value)} />
        <button type="submit" className="btn shrink-0 !px-3.5 !py-2" disabled={!name.trim()} aria-label={t("plan.addItem")}>
          <Icon name="plus" size={18} />
        </button>
      </form>
    </Card>
  );
}

/** 650 г, 1,2 кг */
export function grams(g: number): string {
  return g >= 1000 ? `${num(Math.round(g / 100) / 10)} ${t("plan.kg")}` : `${int(g)} ${t("n.g")}`;
}
