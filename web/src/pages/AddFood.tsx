import { useState, type FormEvent } from "react";
import { Link, useNavigate, useSearchParams } from "react-router";
import { useQueryClient } from "@tanstack/react-query";
import { api } from "../api/client";
import { useAddMeal, useAiStatus, useDeleteMeal, useDishes, useFavorites, useFoodSearch, useFrequent, useMe, useMealSlots, useProfiles, useSetFavorite } from "../api/hooks";
import { toast } from "../components/Toast";
import type { Food } from "../api/types";
import { Icon } from "../components/Icon";
import { MealChat } from "../components/MealChat";
import { MealChips } from "../components/MealChips";
import { ProfileChips } from "../components/ProfileChips";
import { Card, Screen } from "../components/Screen";
import { int, isoDay, num, t } from "../i18n";
import { guessMeal, mealName } from "../lib/meals";
import type { MessageKey } from "../i18n/ru";
import { useSelectedProfile } from "../lib/selected";


export function AddFood() {
  const { data: me } = useMe();
  const { data: profiles } = useProfiles();
  const [profile, select] = useSelectedProfile(me, profiles);
  const [params] = useSearchParams();
  const today = isoDay(new Date());
  const day = params.get("day") ?? today;
  const [mealPick, setMealPick] = useState<string | undefined>(params.get("meal") ?? undefined);
  const nav = useNavigate();
  const { data: ai } = useAiStatus();
  const [search, setSearch] = useState(false);
  const [q, setQ] = useState("");
  const [picked, setPicked] = useState<Food | null>(null);
  const [creating, setCreating] = useState(false);
  const { data: found, isFetching } = useFoodSearch(q);
  const { data: dishes } = useDishes();
  const dishIds = new Set((dishes ?? []).map((d) => d.id));
  const editable = (profiles ?? []).filter((p) => p.editable);
  const done = (d: string) => nav(d === today ? "/" : `/?day=${d}`);
  const chat = ai?.enabled && !search;
  const { data: slots } = useMealSlots(profile?.id);
  // the chosen meal if this profile has it, else a guess from the time of day
  const meal = slots ? (slots.some((s) => s.key === mealPick) ? mealPick : guessMeal(slots)) : undefined;

  return (
    <Screen
      title={chat ? t("chat.title") : t("add.title")}
      action={
        ai?.enabled && (
          <button className="rounded-full bg-accent/10 px-3 py-1.5 text-sm font-semibold text-accent" onClick={() => setSearch(!search)}>
            {search ? t("chat.backToChat") : t("chat.search")}
          </button>
        )
      }
    >
      {editable.length > 1 && (
        <div className="mb-4">
          <ProfileChips profiles={editable} current={profile} onSelect={select} />
        </div>
      )}

      {profile && profile.editable && !creating && slots && slots.length > 1 && (
        <div className="-mx-4 mb-4 overflow-x-auto px-4 [scrollbar-width:none]">
          <MealChips slots={slots} value={meal} onChange={setMealPick} nowrap />
        </div>
      )}

      {profile && profile.editable && !picked && !creating && <FavoriteChips profileId={profile.id} day={day} meal={meal} />}
      {profile && profile.editable && !picked && !creating && <FrequentChips profileId={profile.id} day={day} meal={meal} />}

      {chat && profile ? (
        <MealChat key={profile.id} profileId={profile.id} day={day} meal={meal} onMealChange={setMealPick} />
      ) : picked && profile ? (
        <PickGrams food={picked} profileId={profile.id} day={day} meal={meal} onDone={done} onCancel={() => setPicked(null)} />
      ) : creating ? (
        <NewFood
          initialName={q}
          onCancel={() => setCreating(false)}
          onCreated={(f) => {
            setCreating(false);
            setPicked(f);
          }}
        />
      ) : (
        <>
          <Card>
            <label className="relative block">
              <Icon name="search" className="absolute left-3.5 top-1/2 -translate-y-1/2 text-muted" />
              <input className="field pl-11" placeholder={t("add.search")} value={q} onChange={(e) => setQ(e.target.value)} />
            </label>
            <ul className="mt-3 divide-y divide-line">
              {(found ?? []).map((f) => (
                <li key={f.id}>
                  <button onClick={() => setPicked(f)} className="flex w-full items-center justify-between gap-3 py-3 text-left">
                    <span className="min-w-0">
                      <span className="flex items-center gap-1.5 font-semibold">
                        {dishIds.has(f.id) && <Icon name="bowl" size={16} className="shrink-0 text-accent" />}
                        <span className="truncate">{f.name}</span>
                      </span>
                      {f.brand && <span className="block truncate text-sm text-muted">{f.brand}</span>}
                    </span>
                    <span className="shrink-0 text-sm text-muted">
                      {int(f.kcal)} {t("n.kcal")} · {t("add.per100")}
                    </span>
                  </button>
                </li>
              ))}
            </ul>
            {q.trim().length >= 2 && !isFetching && found?.length === 0 && <p className="py-3 text-muted">{t("add.notFound")}</p>}
            <div className="mt-3 grid grid-cols-2 gap-2">
              <button onClick={() => setCreating(true)} className="btn btn-ghost w-full">
                <Icon name="plus" size={18} /> {t("add.newFood")}
              </button>
              <Link to="/dishes/new" className="btn btn-ghost w-full">
                <Icon name="bowl" size={18} /> {t("dish.new")}
              </Link>
            </div>
          </Card>
        </>
      )}
    </Screen>
  );
}

function PickGrams({
  food,
  profileId,
  day,
  meal,
  onDone,
  onCancel,
}: {
  food: Food;
  profileId: string;
  day: string;
  meal?: string;
  onDone: (day: string) => void;
  onCancel: () => void;
}) {
  const { data: favorites } = useFavorites(profileId);
  const { data: dishes } = useDishes();
  const favorite = favorites?.find((f) => f.food.id === food.id);
  const usual = favorite?.grams ?? dishes?.find((d) => d.id === food.id)?.portionGrams;
  const [typed, setGrams] = useState<number | null>(null);
  const grams = typed ?? usual ?? 100;
  const star = useSetFavorite(profileId);
  const add = useAddMeal(profileId);
  const k = grams / 100;

  async function save() {
    if (!meal) return;
    await add.mutateAsync({ day, meal, items: [{ foodId: food.id, grams }] });
    onDone(day);
  }

  return (
    <Card>
      <div className="mb-4 flex items-start justify-between gap-3">
        <h2 className="min-w-0 flex-1 text-xl font-bold">{food.name}</h2>
        <button
          onClick={() => {
            star.mutate({ foodId: food.id, grams: favorite ? null : grams });
            navigator.vibrate?.(8);
            if (!favorite) toast(t("fav.added", { name: food.name, g: num(grams) }));
          }}
          disabled={star.isPending || !favorites}
          className="press grid size-9 shrink-0 place-items-center rounded-full"
          style={{ color: favorite ? "var(--energy)" : "var(--ink-3)", background: favorite ? "color-mix(in oklab, var(--energy) 14%, transparent)" : "var(--surface-2)" }}
          aria-pressed={!!favorite}
          aria-label={favorite ? t("fav.remove") : t("fav.add")}
          title={favorite ? t("fav.remove") : t("fav.add")}
        >
          <Icon name="star" size={18} filled={!!favorite} />
        </button>
        <button onClick={onCancel} className="rounded-full p-1 text-muted" aria-label="×">
          <Icon name="close" />
        </button>
      </div>
      <div className="mb-2 flex items-baseline justify-between">
        <span className="font-semibold">{t("add.grams")}</span>
        <input
          type="number"
          inputMode="decimal"
          className="field w-28 text-right text-lg font-bold"
          value={grams}
          min={1}
          max={2000}
          onChange={(e) => setGrams(Math.max(0, Number(e.target.value)))}
        />
      </div>
      <input type="range" min={5} max={800} step={5} value={grams} onChange={(e) => setGrams(Number(e.target.value))} className="mb-4 w-full accent-[var(--accent)]" />
      <div className="mb-5 grid grid-cols-4 gap-2 text-center text-sm">
        <Macro label={t("n.kcal")} value={int(food.kcal * k)} color="var(--accent)" />
        <Macro label={t("n.protein")} value={num(food.protein * k)} color="var(--protein)" />
        <Macro label={t("n.fat")} value={num(food.fat * k)} color="var(--fat)" />
        <Macro label={t("n.carbs")} value={num(food.carbs * k)} color="var(--carbs)" />
      </div>
      <button className="btn w-full" onClick={save} disabled={add.isPending || grams <= 0 || !meal}>
        <Icon name="check" size={18} /> {t("add.save")}
      </button>
    </Card>
  );
}

function Macro({ label, value, color }: { label: string; value: string; color: string }) {
  return (
    <div className="rounded-2xl py-2" style={{ background: `color-mix(in srgb, ${color} 12%, transparent)` }}>
      <div className="text-lg font-bold" style={{ color }}>
        {value}
      </div>
      <div className="text-xs text-muted">{label}</div>
    </div>
  );
}

function NewFood({ initialName, onCancel, onCreated }: { initialName: string; onCancel: () => void; onCreated: (f: Food) => void }) {
  const qc = useQueryClient();
  const [form, setForm] = useState({ name: initialName, brand: "", kcal: "", protein: "", fat: "", carbs: "", fiber: "", sugar: "", salt: "" });
  const [busy, setBusy] = useState(false);
  const set = (k: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [k]: e.target.value });
  const n = (v: string) => (v.trim() === "" ? null : Number(v.replace(",", ".")));

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    try {
      const food = await api<Food>("/api/foods", {
        body: {
          name: form.name,
          brand: form.brand || null,
          kcal: n(form.kcal) ?? 0,
          protein: n(form.protein) ?? 0,
          fat: n(form.fat) ?? 0,
          carbs: n(form.carbs) ?? 0,
          fiber: n(form.fiber),
          sugar: n(form.sugar),
          salt: n(form.salt),
        },
      });
      qc.invalidateQueries({ queryKey: ["foods"] });
      onCreated(food);
    } finally {
      setBusy(false);
    }
  }

  const numField = (k: keyof typeof form, label: MessageKey, required = false) => (
    <label className="block">
      <span className="mb-1 block text-sm font-semibold">{t(label)}</span>
      <input className="field" inputMode="decimal" value={form[k]} onChange={set(k)} required={required} />
    </label>
  );

  return (
    <Card>
      <form onSubmit={submit} className="space-y-3">
        <div className="flex items-center justify-between">
          <h2 className="text-xl font-bold">{t("add.newFood")}</h2>
          <button type="button" onClick={onCancel} className="rounded-full p-1 text-muted" aria-label="×">
            <Icon name="close" />
          </button>
        </div>
        <label className="block">
          <span className="mb-1 block text-sm font-semibold">{t("food.name")}</span>
          <input className="field" value={form.name} onChange={set("name")} required />
        </label>
        <label className="block">
          <span className="mb-1 block text-sm font-semibold">{t("food.brand")}</span>
          <input className="field" value={form.brand} onChange={set("brand")} />
        </label>
        <div className="grid grid-cols-2 gap-3">
          {numField("kcal", "food.kcal", true)}
          {numField("protein", "food.protein", true)}
          {numField("fat", "food.fat", true)}
          {numField("carbs", "food.carbs", true)}
          {numField("fiber", "food.fiber")}
          {numField("sugar", "food.sugar")}
          {numField("salt", "food.salt")}
        </div>
        <button className="btn w-full" disabled={busy}>
          {t("food.create")}
        </button>
      </form>
    </Card>
  );
}

/** Starred foods with their usual portion: one tap logs it. */
function FavoriteChips({ profileId, day, meal: given }: { profileId: string; day: string; meal?: string }) {
  const { data: slots } = useMealSlots(profileId);
  const meal = given ?? (slots ? guessMeal(slots) : undefined);
  const { data: list } = useFavorites(profileId);
  if (!meal || !list || list.length === 0) return null;
  return (
    <QuickChips
      profileId={profileId}
      day={day}
      meal={meal}
      title={t("fav.title")}
      star
      items={list.map((f) => ({ foodId: f.food.id, name: f.food.name, grams: f.grams, kcal: (f.food.kcal * f.grams) / 100 }))}
    />
  );
}

/** "The usual": the foods most often logged in this meal, one tap logs the last portion again. */
function FrequentChips({ profileId, day, meal: given }: { profileId: string; day: string; meal?: string }) {
  const { data: slots } = useMealSlots(profileId);
  const meal = given ?? (slots ? guessMeal(slots) : undefined);
  const { data: list } = useFrequent(profileId, meal);
  if (!meal || !list || list.length === 0) return null;
  const slot = slots?.find((s) => s.key === meal);
  return <QuickChips profileId={profileId} day={day} meal={meal} title={t("add.frequent", { meal: mealName(slot, meal) })} items={list} />;
}

interface Quick {
  foodId: string;
  name: string;
  grams: number;
  kcal: number;
}

function QuickChips({ profileId, day, meal, title, items: list, star }: { profileId: string; day: string; meal: string; title: string; items: Quick[]; star?: boolean }) {
  const add = useAddMeal(profileId);
  const del = useDeleteMeal();
  return (
    <section className="mb-4">
      <h2 className="mb-2 flex items-center gap-1.5 px-1 text-[13px] font-bold uppercase tracking-wider text-ink-2">
        {star && <Icon name="star" size={14} filled className="text-[var(--energy)]" />}
        {title}
      </h2>
      <div className="-mx-4 flex gap-2 overflow-x-auto px-4 pb-1 [mask-image:linear-gradient(to_right,transparent,black_1rem,black_calc(100%-2rem),transparent)] [scrollbar-width:none]">
        {list.map((f) => (
          <button
            key={f.foodId}
            disabled={add.isPending}
            onClick={() =>
              add.mutate(
                { day, meal, items: [{ foodId: f.foodId, grams: f.grams }] },
                {
                  onSuccess: (view) => {
                    const mine = view.entries.filter((e) => e.meal === meal).sort((a, b) => (a.eatenAt < b.eatenAt ? 1 : -1))[0];
                    toast(t("add.added", { name: f.name }), mine ? { label: t("today.undo"), run: () => del.mutate(mine.id) } : undefined);
                  },
                },
              )
            }
            className="glass press flex shrink-0 flex-col items-start rounded-2xl px-3.5 py-2 text-left"
          >
            <span className="max-w-[11rem] truncate text-sm font-bold">{f.name}</span>
            <span className="num text-xs font-semibold text-ink-2">
              {num(f.grams)} {t("n.g")} · {int(f.kcal)} {t("n.kcal")}
            </span>
          </button>
        ))}
      </div>
    </section>
  );
}
