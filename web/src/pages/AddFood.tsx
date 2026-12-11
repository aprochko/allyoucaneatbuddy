import { useState, type FormEvent } from "react";
import { useNavigate } from "react-router";
import { useQueryClient } from "@tanstack/react-query";
import { api } from "../api/client";
import { useAddMeal, useFoodSearch, useMe, useProfiles } from "../api/hooks";
import { MEALS, type Food, type MealType } from "../api/types";
import { Icon, type IconName } from "../components/Icon";
import { ProfileChips } from "../components/ProfileChips";
import { Card, Screen } from "../components/Screen";
import { int, isoDay, num, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";
import { useSelectedProfile } from "../lib/selected";

/** The meal type by the time of day, as a starting guess. */
function guessMeal(): MealType {
  const h = new Date().getHours();
  if (h < 11) return "BREAKFAST";
  if (h < 16) return "LUNCH";
  if (h < 21) return "DINNER";
  return "SNACK";
}

export function AddFood() {
  const { data: me } = useMe();
  const { data: profiles } = useProfiles();
  const [profile, select] = useSelectedProfile(me, profiles);
  const [q, setQ] = useState("");
  const [picked, setPicked] = useState<Food | null>(null);
  const [creating, setCreating] = useState(false);
  const { data: found, isFetching } = useFoodSearch(q);

  return (
    <Screen title={t("add.title")}>
      <div className="mb-4">
        <ProfileChips profiles={(profiles ?? []).filter((p) => p.editable)} current={profile} onSelect={select} />
      </div>

      <div className="mb-4 grid grid-cols-3 gap-3">
        <Soon icon="camera" label={t("add.photo")} />
        <Soon icon="text" label={t("add.text")} />
        <Soon icon="barcode" label={t("add.barcode")} />
      </div>

      {picked && profile ? (
        <PickGrams food={picked} profileId={profile.id} onCancel={() => setPicked(null)} />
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
        <Card>
          <label className="relative block">
            <Icon name="search" className="absolute left-3.5 top-1/2 -translate-y-1/2 text-muted" />
            <input className="field pl-11" placeholder={t("add.search")} value={q} onChange={(e) => setQ(e.target.value)} autoFocus />
          </label>
          <ul className="mt-3 divide-y divide-line">
            {(found ?? []).map((f) => (
              <li key={f.id}>
                <button onClick={() => setPicked(f)} className="flex w-full items-center justify-between gap-3 py-3 text-left">
                  <span className="min-w-0">
                    <span className="block truncate font-semibold">{f.name}</span>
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
          <button onClick={() => setCreating(true)} className="btn btn-ghost mt-3 w-full">
            <Icon name="plus" size={18} /> {t("add.newFood")}
          </button>
        </Card>
      )}
    </Screen>
  );
}

function Soon({ icon, label }: { icon: IconName; label: string }) {
  return (
    <div className="glass flex flex-col items-center gap-1 rounded-3xl p-4 text-sm font-semibold opacity-60">
      <Icon name={icon} size={26} />
      {label}
      <span className="text-[10px] font-medium text-muted">{t("add.soon")}</span>
    </div>
  );
}

function PickGrams({ food, profileId, onCancel }: { food: Food; profileId: string; onCancel: () => void }) {
  const [grams, setGrams] = useState(100);
  const [meal, setMeal] = useState<MealType>(guessMeal);
  const add = useAddMeal(profileId);
  const nav = useNavigate();
  const k = grams / 100;

  async function save() {
    await add.mutateAsync({ day: isoDay(new Date()), meal, items: [{ foodId: food.id, grams }] });
    nav("/");
  }

  return (
    <Card>
      <div className="mb-4 flex items-start justify-between gap-3">
        <h2 className="text-xl font-bold">{food.name}</h2>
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
      <div className="mb-5 flex flex-wrap gap-2">
        {MEALS.map((m) => (
          <button
            key={m}
            onClick={() => setMeal(m)}
            className={`rounded-full px-4 py-2 text-sm font-semibold ${m === meal ? "bg-accent text-accent-ink" : "bg-accent/10 text-accent"}`}
          >
            {t(`meal.${m}` as MessageKey)}
          </button>
        ))}
      </div>
      <button className="btn w-full" onClick={save} disabled={add.isPending || grams <= 0}>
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
