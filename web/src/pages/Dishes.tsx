import { useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router";
import { api, ApiError } from "../api/client";
import { useDeleteDish, useDishes, useFoodSearch, useSaveDish } from "../api/hooks";
import type { Dish, Food } from "../api/types";
import { Icon } from "../components/Icon";
import { Card, Screen } from "../components/Screen";
import { toast } from "../components/Toast";
import { int, num, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";
import { dishTotals } from "../lib/dish";

/** The family's own dishes: what's in them and what a portion gives. */
export function Dishes() {
  const { data: dishes } = useDishes();
  const nav = useNavigate();
  return (
    <Screen
      title={t("dish.title")}
      back="/settings"
      action={
        <Link to="/dishes/new" className="press grid size-11 place-items-center rounded-full bg-accent text-accent-ink" aria-label={t("dish.new")}>
          <Icon name="plus" size={22} />
        </Link>
      }
    >
      {!dishes ? (
        <div className="skeleton h-40 rounded-3xl" />
      ) : dishes.length === 0 ? (
        <Card className="text-center">
          <div className="mx-auto mb-3 grid size-14 place-items-center rounded-2xl text-accent" style={{ background: "var(--accent-soft)" }}>
            <Icon name="bowl" size={28} />
          </div>
          <h2 className="text-[17px] font-extrabold">{t("dish.emptyTitle")}</h2>
          <p className="mx-auto mt-1 max-w-xs text-[13px] font-medium text-ink-2">{t("dish.emptyText")}</p>
          <button className="btn mt-4 w-full" onClick={() => nav("/dishes/new")}>
            <Icon name="plus" size={18} /> {t("dish.new")}
          </button>
        </Card>
      ) : (
        <ul className="glass rise divide-y divide-line overflow-hidden rounded-3xl">
          {dishes.map((d) => (
            <li key={d.id}>
              <Link to={`/dishes/${d.id}`} className="press flex items-center gap-3 px-4 py-3.5">
                <span className="grid size-10 shrink-0 place-items-center rounded-xl text-accent" style={{ background: "var(--accent-soft)" }}>
                  <Icon name="bowl" size={20} />
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-[15px] font-bold">{d.name}</span>
                  <span className="block truncate text-xs font-semibold text-ink-3">{d.ingredients.map((i) => i.name).join(", ")}</span>
                </span>
                <span className="num shrink-0 text-right">
                  <span className="block text-[15px] font-extrabold">{int((d.food.kcal * d.portionGrams) / 100)}</span>
                  <span className="block text-[11px] font-semibold text-ink-3">{t("dish.perPortionShort", { g: int(d.portionGrams) })}</span>
                </span>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </Screen>
  );
}

export function DishPage() {
  const { id } = useParams();
  const { data: dishes } = useDishes();
  if (id === "new") return <DishEditor />;
  const dish = dishes?.find((d) => d.id === id);
  if (!dishes) return <Screen title={t("dish.title")} back="/dishes"><div className="skeleton h-64 rounded-3xl" /></Screen>;
  if (!dish) return <Screen title={t("dish.title")} back="/dishes"><Card>{t("error.unknown_food")}</Card></Screen>;
  return <DishEditor key={dish.id} dish={dish} />;
}

interface Row {
  foodId: string;
  name: string;
  grams: string;
  food: Pick<Food, "kcal" | "protein" | "fat" | "carbs">;
}

function DishEditor({ dish }: { dish?: Dish }) {
  const nav = useNavigate();
  const save = useSaveDish();
  const del = useDeleteDish();
  const [name, setName] = useState(dish?.name ?? "");
  const [rows, setRows] = useState<Row[]>(
    () =>
      dish?.ingredients.map((i) => ({
        foodId: i.foodId,
        name: i.name,
        grams: String(i.grams),
        food: { kcal: 0, protein: 0, fat: 0, carbs: 0 },
      })) ?? [],
  );
  // The stored ingredients carry names and grams; their values come from the foods themselves.
  useEffect(() => {
    if (!dish) return;
    let live = true;
    Promise.all(dish.ingredients.map((i) => api<Food>(`/api/foods/${i.foodId}`).catch(() => null))).then((foods) => {
      if (!live) return;
      setRows((rs) => rs.map((r) => ({ ...r, food: foods.find((f) => f?.id === r.foodId) ?? r.food })));
    });
    return () => {
      live = false;
    };
  }, [dish]);
  const [cooked, setCooked] = useState(dish?.cookedGrams ? String(dish.cookedGrams) : "");
  const n = (v: string) => Number(v.replace(",", ".")) || 0;
  const parts = rows.map((r) => ({ food: r.food, grams: n(r.grams) }));
  const totals = dishTotals(parts, n(cooked) || null);
  const [servings, setServings] = useState(() => (dish ? Math.max(1, Math.round(totals.weight / dish.portionGrams)) : 1));
  const portion = totals.weight / Math.max(1, servings);
  const k = portion / 100;
  const mine = !dish || dish.mine;
  const [adding, setAdding] = useState(!dish);
  const error = save.error ? `error.${save.error instanceof ApiError ? save.error.code : "generic"}` : null;

  async function submit() {
    const input = {
      name: name.trim(),
      ingredients: rows.map((r) => ({ foodId: r.foodId, grams: n(r.grams) })),
      cookedGrams: n(cooked) || null,
      portionGrams: Math.max(1, Math.round(portion)),
    };
    const saved = await save.mutateAsync({ id: dish?.id, input });
    toast(t("dish.saved", { name: saved.name }));
    nav("/dishes");
  }

  const view = { kcal: totals.per100.kcal * k, protein: totals.per100.protein * k, fat: totals.per100.fat * k, carbs: totals.per100.carbs * k };
  const valid = name.trim() && rows.length > 0 && rows.every((r) => n(r.grams) > 0);

  return (
    <Screen title={dish ? dish.name : t("dish.new")} back="/dishes">
      <div className="space-y-4">
        <section className="glass glow rise rounded-3xl p-5">
          <div className="text-[13px] font-semibold text-ink-2">{t("dish.portion", { g: int(portion) })}</div>
          <div className="flex items-baseline gap-2">
            <span className="num text-[34px] font-extrabold leading-10 tracking-tight">{int(view.kcal)}</span>
            <span className="text-[15px] font-bold text-ink-2">{t("n.kcal")}</span>
          </div>
          <div className="mt-3 grid grid-cols-3 gap-2">
            <Macro label={t("n.protein")} value={num(Math.round(view.protein * 10) / 10)} color="var(--protein)" />
            <Macro label={t("n.fat")} value={num(Math.round(view.fat * 10) / 10)} color="var(--fat)" />
            <Macro label={t("n.carbs")} value={num(Math.round(view.carbs * 10) / 10)} color="var(--carbs)" />
          </div>
          <p className="num mt-3 text-xs font-semibold text-ink-3">
            {t("dish.weight", { g: int(totals.weight) })} · {t("dish.per100", { kcal: int(totals.per100.kcal) })}
          </p>
        </section>

        <Card className="space-y-3">
          <label className="block">
            <span className="mb-1 block text-sm font-semibold">{t("dish.name")}</span>
            <input className="field" value={name} onChange={(e) => setName(e.target.value)} placeholder={t("dish.namePlaceholder")} disabled={!mine} />
          </label>
        </Card>

        <Card>
          <h2 className="mb-2 text-[17px] font-extrabold">{t("dish.ingredients")}</h2>
          {rows.length === 0 && <p className="py-2 text-[13px] font-medium text-ink-3">{t("dish.noIngredients")}</p>}
          <ul className="divide-y divide-line">
            {rows.map((r, i) => (
              <li key={r.foodId} className="flex items-center gap-2 py-2.5">
                <span className="min-w-0 flex-1 truncate text-[15px] font-semibold">{r.name}</span>
                <input
                  className="field num !w-20 !py-2 text-right font-bold"
                  inputMode="decimal"
                  value={r.grams}
                  aria-label={t("add.grams")}
                  disabled={!mine}
                  onChange={(e) => setRows(rows.map((x, j) => (j === i ? { ...x, grams: e.target.value } : x)))}
                />
                <span className="text-sm font-semibold text-ink-3">{t("n.g")}</span>
                {mine && (
                  <button className="grid size-9 place-items-center rounded-full text-ink-3" onClick={() => setRows(rows.filter((_, j) => j !== i))} aria-label={t("dish.remove")}>
                    <Icon name="close" size={16} />
                  </button>
                )}
              </li>
            ))}
          </ul>
          {mine &&
            (adding ? (
              <IngredientSearch
                exclude={rows.map((r) => r.foodId)}
                onPick={(f) => {
                  setRows([...rows, { foodId: f.id, name: f.name, grams: "100", food: f }]);
                }}
              />
            ) : (
              <button className="btn btn-ghost mt-2 w-full" onClick={() => setAdding(true)}>
                <Icon name="plus" size={18} /> {t("dish.addIngredient")}
              </button>
            ))}
        </Card>

        <Card className="space-y-4">
          <label className="block">
            <span className="mb-1 block text-sm font-semibold">{t("dish.cooked")}</span>
            <input className="field num" inputMode="decimal" value={cooked} onChange={(e) => setCooked(e.target.value)} placeholder={t("dish.cookedPlaceholder", { g: int(totals.weight) })} disabled={!mine} />
            <span className="mt-1 block text-xs font-medium text-ink-3">{t("dish.cookedHint")}</span>
          </label>
          <div className="flex items-center justify-between">
            <span className="text-sm font-semibold">{t("dish.servings")}</span>
            <div className="flex items-center gap-1 rounded-full bg-surface-3 p-1">
              <button className="press grid size-9 place-items-center rounded-full bg-surface text-ink" onClick={() => setServings(Math.max(1, servings - 1))} aria-label="−" disabled={!mine}>
                <Icon name="minus" size={16} />
              </button>
              <span className="num w-8 text-center text-[17px] font-extrabold">{servings}</span>
              <button className="press grid size-9 place-items-center rounded-full bg-surface text-ink" onClick={() => setServings(Math.min(40, servings + 1))} aria-label="+" disabled={!mine}>
                <Icon name="plus" size={16} />
              </button>
            </div>
          </div>
        </Card>

        {mine && (
          <>
            {error && (
              <p className="text-center text-[13px] font-semibold" style={{ color: "var(--bad)" }} role="alert">
                {t(error as MessageKey)}
              </p>
            )}
            <button className="btn w-full" disabled={!valid || save.isPending} onClick={submit}>
              <Icon name="check" size={18} /> {t("dish.save")}
            </button>
            {dish && (
              <button
                className="btn btn-ghost w-full"
                style={{ color: "var(--bad)" }}
                disabled={del.isPending}
                onClick={async () => {
                  if (!confirm(t("dish.deleteConfirm", { name: dish.name }))) return;
                  await del.mutateAsync(dish.id);
                  nav("/dishes");
                }}
              >
                <Icon name="trash" size={18} /> {t("dish.delete")}
              </button>
            )}
          </>
        )}
      </div>
    </Screen>
  );
}

function IngredientSearch({ exclude, onPick }: { exclude: string[]; onPick: (f: Food) => void }) {
  const [q, setQ] = useState("");
  const { data: found } = useFoodSearch(q);
  const list = (found ?? []).filter((f) => !exclude.includes(f.id)).slice(0, 6);
  return (
    <div className="mt-3">
      <label className="relative block">
        <Icon name="search" className="absolute left-3.5 top-1/2 -translate-y-1/2 text-ink-3" />
        <input className="field pl-11" placeholder={t("dish.searchIngredient")} value={q} onChange={(e) => setQ(e.target.value)} autoFocus />
      </label>
      {list.length > 0 && (
        <ul className="mt-2 divide-y divide-line">
          {list.map((f) => (
            <li key={f.id}>
              <button
                className="press flex w-full items-center justify-between gap-3 py-2.5 text-left"
                onClick={() => {
                  onPick(f);
                  setQ("");
                }}
              >
                <span className="min-w-0 truncate font-semibold">{f.name}</span>
                <span className="num shrink-0 text-sm text-ink-3">
                  {int(f.kcal)} {t("n.kcal")} · {t("add.per100")}
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function Macro({ label, value, color }: { label: string; value: string; color: string }) {
  return (
    <div className="rounded-2xl py-2 text-center" style={{ background: `color-mix(in oklab, ${color} 12%, transparent)` }}>
      <div className="num text-[17px] font-extrabold" style={{ color }}>
        {value}
      </div>
      <div className="text-[11px] font-semibold text-ink-2">{label}</div>
    </div>
  );
}
