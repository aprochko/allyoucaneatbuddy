import { useState } from "react";
import { useNavigate } from "react-router";
import { useAddWeight, useMe, useProfiles, useStats, useTips } from "../api/hooks";
import type { Profile, Stats } from "../api/types";
import { DayCalendar, EnergyBars, Sparkline, StackBar, WeightLine } from "../components/Charts";
import { Icon } from "../components/Icon";
import { ProfileChips } from "../components/ProfileChips";
import { ReviewCard } from "../components/ReviewCard";
import { Screen } from "../components/Screen";
import { Sheet } from "../components/Sheet";
import { TipCard } from "../components/TipCard";
import { int, isoDay, num, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";
import { addDays, change } from "../lib/chart";
import { mealLook, mealName } from "../lib/meals";
import { shown, useSelectedProfile } from "../lib/selected";
import { dismissTip, visibleTips } from "../lib/tips";

const RANGES = [
  { days: 7, label: "stats.week" },
  { days: 30, label: "stats.month" },
  { days: 90, label: "stats.quarter" },
] as const;

export function Progress() {
  const { data: me } = useMe();
  const { data: all } = useProfiles();
  const profiles = shown(me, all);
  const [profile, select] = useSelectedProfile(me, profiles);
  const [days, setDays] = useState<number>(7);
  return (
    <Screen title={t("stats.title")}>
      <div className="space-y-4">
        {(profiles?.length ?? 0) > 1 && <ProfileChips profiles={profiles ?? []} current={profile} onSelect={select} />}
        <div className="grid grid-cols-3 rounded-full bg-surface-3 p-1" role="tablist">
          {RANGES.map((r) => (
            <button
              key={r.days}
              role="tab"
              aria-selected={days === r.days}
              onClick={() => {
                setDays(r.days);
                navigator.vibrate?.(8);
              }}
              className={`rounded-full py-2 text-sm font-bold transition ${days === r.days ? "bg-surface text-ink shadow-sm" : "text-ink-2"}`}
            >
              {t(r.label)}
            </button>
          ))}
        </div>
        {profile && <Body key={`${profile.id}-${days}`} profile={profile} days={days} />}
      </div>
    </Screen>
  );
}

function Body({ profile, days }: { profile: Profile; days: number }) {
  const today = isoDay(new Date());
  const { data: s } = useStats(profile.id, days);
  const { data: tips } = useTips(profile.id, today);
  const [, rerender] = useState(0);
  const navigate = useNavigate();
  const hideNumbers = profile.teen && profile.me && profile.teenView !== "FULL";
  if (!s) {
    return (
      <div className="space-y-4">
        <div className="skeleton h-64 rounded-3xl" />
        <div className="grid grid-cols-2 gap-3">
          <div className="skeleton h-32 rounded-3xl" />
          <div className="skeleton h-32 rounded-3xl" />
        </div>
      </div>
    );
  }
  const week = visibleTips(profile.id, (tips ?? []).filter((x) => x.scope === "WEEK"));
  // At most three, and praise first when there is any.
  const praise = week.find((x) => x.tone === "POSITIVE");
  const shown = (praise ? [praise, ...week.filter((x) => x !== praise)] : week).slice(0, 3);

  if (s.loggedDays < 3) {
    return (
      <>
        <Streak s={s} />
        <section className="glass rise rounded-3xl p-6 text-center">
          <div className="mx-auto mb-3 grid size-14 place-items-center rounded-2xl text-accent" style={{ background: "var(--accent-soft)" }}>
            <Icon name="chart" size={26} />
          </div>
          <h2 className="text-[17px] font-extrabold">{t("stats.emptyTitle")}</h2>
          <p className="mx-auto mt-1 max-w-xs text-[13px] font-medium text-ink-2">{t("stats.emptyText", { n: 3 - s.loggedDays })}</p>
          <div className="mx-auto mt-4 flex max-w-[180px] gap-1.5">
            {[0, 1, 2].map((i) => (
              <span key={i} className="h-1.5 flex-1 rounded-full" style={{ background: i < s.loggedDays ? "var(--accent)" : "var(--surface-3)" }} />
            ))}
          </div>
        </section>
        {shown.length > 0 && <Tips tips={shown} profileId={profile.id} onChange={() => rerender((x) => x + 1)} />}
      </>
    );
  }

  const avgPct = s.avg.target.kcal ? Math.round((s.avg.kcal / s.avg.target.kcal) * 100) : 0;
  return (
    <>
      {!hideNumbers && (
        <section className="glass rise rounded-3xl p-5">
          <div className="text-[13px] font-semibold text-ink-2">{t("stats.avgPerDay")}</div>
          <div className="flex items-baseline gap-2">
            <span className="num text-[28px] font-extrabold leading-8 tracking-tight">{int(s.avg.kcal)}</span>
            <span className="text-[13px] font-semibold text-ink-2">{t("stats.ofTarget", { pct: avgPct })}</span>
            <Trend now={s.avg.kcal} before={s.prev?.kcal} />
          </div>
          <div className="mb-3 text-xs font-semibold text-ink-3">
            {t("stats.inRange", { k: s.hit.kcal, n: s.fullDays })} · {t("stats.fullDays", { k: s.fullDays, n: s.days.length })}
          </div>
          <EnergyBars days={s.days} today={today} onPick={(d) => navigate(d === today ? "/" : `/?day=${d}`)} />
          <p className="mt-2 text-[11px] font-semibold text-ink-3">{t("stats.fullDaysHint")}</p>
        </section>
      )}

      <div className="grid grid-cols-2 gap-3">
        <Streak s={s} />
        {!s.weightHidden && <WeightTile s={s} profile={profile} />}
      </div>

      {!s.weightHidden && s.weights.length > 1 && (
        <section className="glass rise rounded-3xl p-5">
          <h2 className="mb-3 text-[17px] font-extrabold">{t("stats.weight")}</h2>
          <WeightLine weights={s.weights} goal={s.targetWeightKg} />
        </section>
      )}

      {days >= 30 && (
        <section className="glass rise rounded-3xl p-5">
          <h2 className="mb-3 text-[17px] font-extrabold">{t("stats.calendar")}</h2>
          <DayCalendar days={s.days} today={today} onPick={(d) => navigate(d === today ? "/" : `/?day=${d}`)} />
        </section>
      )}

      <ReviewCard profileId={profile.id} />

      {shown.length > 0 && <Tips tips={shown} profileId={profile.id} onChange={() => rerender((x) => x + 1)} />}

      {!hideNumbers && <Averages s={s} />}
      {!hideNumbers && <Meals s={s} />}
      {!hideNumbers && <Sources s={s} />}
      <p className="pt-1 text-center text-xs font-semibold text-ink-3">{`${addDays(s.from, 0).split("-").reverse().join(".")} – ${s.to.split("-").reverse().join(".")}`}</p>
    </>
  );
}

function Trend({ now, before, invert }: { now: number; before: number | null | undefined; invert?: boolean }) {
  const c = change(now, before);
  if (c === null || c === 0) return null;
  const good = invert ? c < 0 : c > 0;
  return (
    <span className="num ml-auto rounded-full px-2 py-0.5 text-xs font-extrabold" style={{ color: good ? "var(--good)" : "var(--ink-2)", background: "var(--surface-2)" }} title={t("stats.vsPrev")}>
      {c > 0 ? "↑" : "↓"} {Math.abs(c)}%
    </span>
  );
}

function Streak({ s }: { s: Stats }) {
  const last7 = s.days.slice(-7);
  return (
    <section className="glass rise rounded-3xl p-4">
      <div className="flex items-center gap-1.5 text-[13px] font-bold text-ink-2">
        <span style={{ color: "var(--energy)" }}>
          <Icon name="flame" size={18} />
        </span>
        {t("stats.streak")}
      </div>
      <div className="num mt-1 text-[24px] font-extrabold leading-7">{t("stats.days", { n: s.streak.current })}</div>
      <div className="text-xs font-semibold text-ink-3">{t("stats.best", { n: s.streak.best })}</div>
      <div className="mt-2.5 flex gap-1">
        {last7.map((d) => (
          <span
            key={d.date}
            className="size-3.5 rounded-full"
            style={{ background: d.logged ? (d.kcalHit ? "var(--good)" : "var(--energy)") : "transparent", boxShadow: d.logged ? undefined : "inset 0 0 0 1.5px var(--line-strong)" }}
            title={d.date}
          />
        ))}
      </div>
    </section>
  );
}

function WeightTile({ s, profile }: { s: Stats; profile: Profile }) {
  const [open, setOpen] = useState(false);
  const last = s.weights[s.weights.length - 1];
  const first = s.weights[0];
  const delta = last && first && s.weights.length > 1 ? last.kg - first.kg : null;
  const towards = delta !== null && ((s.goal === "LOSE" && delta < 0) || (s.goal === "GAIN" && delta > 0));
  return (
    <section className="glass rise rounded-3xl p-4">
      <div className="flex items-center gap-1.5 text-[13px] font-bold text-ink-2">
        <span style={{ color: "var(--carbs)" }}>
          <Icon name="scale" size={18} />
        </span>
        <span className="flex-1">{t("stats.weight")}</span>
        {profile.editable && (
          <button onClick={() => setOpen(true)} className="press -my-1 grid size-7 place-items-center rounded-full text-accent" style={{ background: "var(--accent-soft)" }} aria-label={t("stats.weightSheet")}>
            <Icon name="plus" size={16} />
          </button>
        )}
      </div>
      {last ? (
        <>
          <div className="num mt-1 text-[24px] font-extrabold leading-7">
            {num(last.kg)} <span className="text-sm text-ink-3">кг</span>
          </div>
          <div className="num text-xs font-bold" style={{ color: delta === null ? "var(--ink-3)" : towards ? "var(--good)" : "var(--ink-2)" }}>
            {delta === null ? " " : `${delta > 0 ? "+" : ""}${num(Math.round(delta * 10) / 10)} кг`}
          </div>
          <div className="mt-1.5">
            <Sparkline values={s.weights.map((w) => w.kg)} color="var(--carbs)" width={120} height={22} />
          </div>
        </>
      ) : (
        <p className="mt-2 text-[13px] font-semibold text-ink-3">{t("stats.noWeight")}</p>
      )}
      {open && <WeightSheet profileId={profile.id} initial={last?.kg ?? profile.weightKg} onClose={() => setOpen(false)} />}
    </section>
  );
}

function WeightSheet({ profileId, initial, onClose }: { profileId: string; initial: number; onClose: () => void }) {
  const today = isoDay(new Date());
  const [kg, setKg] = useState(String(initial));
  const [date, setDate] = useState(today);
  const save = useAddWeight(profileId);
  const v = Number(kg.replace(",", "."));
  const step = (d: number) => {
    setKg(String(Math.round((v + d) * 10) / 10));
    navigator.vibrate?.(8);
  };
  return (
    <Sheet title={t("stats.weightSheet")} onClose={onClose}>
      <div className="mb-4 flex items-center justify-center gap-4">
        <button className="press grid size-12 place-items-center rounded-full bg-surface-2 text-2xl font-bold" onClick={() => step(-0.1)} aria-label="−0,1">
          −
        </button>
        <input
          className="num w-32 bg-transparent text-center text-[44px] font-extrabold tracking-tight outline-none"
          inputMode="decimal"
          value={kg}
          onChange={(e) => setKg(e.target.value)}
          aria-label={t("stats.weightKg")}
        />
        <button className="press grid size-12 place-items-center rounded-full bg-surface-2 text-2xl font-bold" onClick={() => step(0.1)} aria-label="+0,1">
          +
        </button>
      </div>
      <label className="mb-4 block">
        <span className="mb-1 block text-[13px] font-bold text-ink-2">{t("stats.date")}</span>
        <input type="date" lang="ru" className="field" max={today} value={date} onChange={(e) => setDate(e.target.value)} />
      </label>
      <button className="btn w-full" disabled={!(v >= 20 && v <= 300) || save.isPending} onClick={() => save.mutate({ date, weightKg: v }, { onSuccess: onClose })}>
        <Icon name="check" size={18} /> {t("stats.save")}
      </button>
    </Sheet>
  );
}

function Tips({ tips, profileId, onChange }: { tips: import("../api/types").Tip[]; profileId: string; onChange: () => void }) {
  return (
    <section className="space-y-2">
      <h2 className="px-1 text-[13px] font-bold uppercase tracking-wider text-ink-2">{t("tip.weekTitle")}</h2>
      {tips.map((tip) => (
        <TipCard
          key={tip.key}
          tip={tip}
          onDismiss={() => {
            dismissTip(profileId, tip);
            onChange();
          }}
        />
      ))}
    </section>
  );
}

const AVERAGES: { key: "protein" | "fiber" | "fat" | "carbs" | "sugar" | "salt"; label: MessageKey; color: string; max?: boolean }[] = [
  { key: "protein", label: "n.protein", color: "var(--protein)" },
  { key: "fiber", label: "n.fiber", color: "var(--fiber)" },
  { key: "fat", label: "n.fat", color: "var(--fat)" },
  { key: "carbs", label: "n.carbs", color: "var(--carbs)" },
  { key: "sugar", label: "n.sugar", color: "var(--sugar)", max: true },
  { key: "salt", label: "n.salt", color: "var(--ink-2)", max: true },
];

function Averages({ s }: { s: Stats }) {
  const tg = s.avg.target;
  const target = { protein: tg.protein, fiber: tg.fiber, fat: tg.fat, carbs: tg.carbs, sugar: tg.sugarMax, salt: tg.saltMax };
  const kcal = s.avg.protein * 4 + s.avg.fat * 9 + s.avg.carbs * 4 || 1;
  return (
    <section className="glass rise rounded-3xl p-5">
      <h2 className="mb-3 text-[17px] font-extrabold">{t("stats.averages")}</h2>
      <div className="grid grid-cols-2 gap-x-4 gap-y-4">
        {AVERAGES.map((a) => {
          const v = s.avg[a.key];
          const tv = target[a.key];
          const over = a.max && v > tv;
          return (
            <div key={a.key}>
              <div className="flex items-center text-xs font-bold text-ink-2">
                <span className="flex-1">
                  {t(a.label)}
                  {a.max ? ` · ${t("stats.max")}` : ""}
                </span>
                <Trend now={v} before={s.prev?.[a.key]} invert={a.max} />
              </div>
              <div className="num text-[17px] font-extrabold">
                {a.key === "salt" ? num(v) : int(v)}
                <span className="text-xs font-semibold text-ink-3">
                  {" "}
                  / {a.key === "salt" ? num(tv) : int(tv)} {t("n.g")}
                </span>
              </div>
              <div className="mt-1 h-1.5 overflow-hidden rounded-full bg-surface-3">
                <div className="h-full rounded-full" style={{ width: `${Math.min(100, (v / (tv || 1)) * 100)}%`, background: over ? "var(--warn)" : a.color, transition: "width .9s cubic-bezier(.2,.8,.2,1)" }} />
              </div>
            </div>
          );
        })}
      </div>
      <div className="mt-5">
        <div className="mb-1.5 text-xs font-bold text-ink-2">{t("stats.macroSplit")}</div>
        <StackBar
          parts={[
            { value: s.avg.protein * 4, color: "var(--protein)", label: t("n.protein") },
            { value: s.avg.fat * 9, color: "var(--fat)", label: t("n.fat") },
            { value: s.avg.carbs * 4, color: "var(--carbs)", label: t("n.carbs") },
          ]}
        />
        <div className="num mt-1.5 flex justify-between text-xs font-bold text-ink-2">
          <span>
            {t("n.protein1")} {Math.round(((s.avg.protein * 4) / kcal) * 100)}%
          </span>
          <span>
            {t("n.fat1")} {Math.round(((s.avg.fat * 9) / kcal) * 100)}%
          </span>
          <span>
            {t("n.carbs1")} {Math.round(((s.avg.carbs * 4) / kcal) * 100)}%
          </span>
        </div>
      </div>
    </section>
  );
}

function Meals({ s }: { s: Stats }) {
  const meals = s.meals.filter((m) => m.days > 0);
  if (meals.length === 0) return null;
  const colors = meals.map((m) => mealLook({ key: m.key, name: m.name, startsAt: null }).color);
  return (
    <section className="glass rise rounded-3xl p-5">
      <h2 className="mb-3 text-[17px] font-extrabold">{t("stats.meals")}</h2>
      <StackBar parts={meals.map((m, i) => ({ value: m.share, color: colors[i], label: mealName({ key: m.key, name: m.name, startsAt: null }) }))} />
      <ul className="mt-3 divide-y divide-line">
        {meals.map((m, i) => {
          const slot = { key: m.key, name: m.name, startsAt: null };
          const look = mealLook(slot);
          return (
            <li key={m.key} className="flex items-center gap-3 py-2.5">
              <span className="grid size-8 shrink-0 place-items-center rounded-[10px]" style={{ background: `color-mix(in oklab, ${colors[i]} 15%, transparent)`, color: look.color }}>
                <Icon name={look.icon} size={18} />
              </span>
              <span className="min-w-0 flex-1">
                <span className="block truncate text-[15px] font-bold">
                  {mealName(slot)}
                  {m.avgTime && <span className="ml-1.5 text-xs font-semibold text-ink-3">{m.avgTime}</span>}
                </span>
                <span className="num block truncate text-xs font-semibold text-ink-2">
                  {t("n.protein1")} {int(m.avgProtein)} · {t("n.fiber")} {int(m.avgFiber)} {t("n.g")} · {t("stats.mealLine", { days: m.days, n: s.fullDays })}
                </span>
              </span>
              <span className="num shrink-0 text-right">
                <span className="text-base font-extrabold">{int(m.avgKcal)}</span>
                <span className="block text-[11px] font-semibold leading-3 text-ink-3">{Math.round(m.share * 100)}%</span>
              </span>
            </li>
          );
        })}
      </ul>
    </section>
  );
}

const SOURCE_TABS = [
  { key: "kcal", label: "n.energy", color: "var(--energy)", unit: "n.kcal" },
  { key: "protein", label: "n.protein", color: "var(--protein)", unit: "n.g" },
  { key: "sugar", label: "n.sugar", color: "var(--sugar)", unit: "n.g" },
  { key: "fiber", label: "n.fiber", color: "var(--fiber)", unit: "n.g" },
] as const;

function Sources({ s }: { s: Stats }) {
  const [tab, setTab] = useState<(typeof SOURCE_TABS)[number]["key"]>("kcal");
  const cur = SOURCE_TABS.find((x) => x.key === tab)!;
  const list = s.top[tab];
  return (
    <section className="glass rise rounded-3xl p-5">
      <h2 className="mb-3 text-[17px] font-extrabold">{t("stats.sources")}</h2>
      <div className="-mx-1 mb-3 flex gap-1.5 overflow-x-auto px-1 [scrollbar-width:none]">
        {SOURCE_TABS.map((x) => (
          <button
            key={x.key}
            onClick={() => setTab(x.key)}
            className="shrink-0 rounded-full px-3 py-1.5 text-sm font-bold transition"
            style={tab === x.key ? { background: `color-mix(in oklab, ${x.color} 15%, transparent)`, color: x.color } : { background: "var(--surface-2)", color: "var(--ink-2)" }}
          >
            {t(x.label)}
          </button>
        ))}
      </div>
      <ul className="space-y-2.5">
        {list.map((src) => (
          <li key={src.name}>
            <div className="flex items-baseline gap-2 text-[15px]">
              <span className="min-w-0 flex-1 truncate font-bold">{src.name}</span>
              <span className="num shrink-0 text-sm font-bold text-ink-2">
                {int(src.amount)} {t(cur.unit)}
              </span>
              <span className="num w-10 shrink-0 text-right text-sm font-extrabold">{Math.round(src.share * 100)}%</span>
            </div>
            <div className="mt-1 h-1.5 overflow-hidden rounded-full bg-surface-3">
              <div className="h-full rounded-full" style={{ width: `${src.share * 100}%`, background: cur.color }} />
            </div>
          </li>
        ))}
      </ul>
    </section>
  );
}
