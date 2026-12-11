import { useEffect, useRef, useState, type ChangeEvent, type FormEvent } from "react";
import { useNavigate } from "react-router";
import { useQueryClient } from "@tanstack/react-query";
import { api } from "../api/client";
import { useAddMeal, useAiStatus, useFoodSearch, useMe, useProfiles, useRecognize } from "../api/hooks";
import { MEALS, type Food, type MealType, type RecognizedItem } from "../api/types";
import { Icon } from "../components/Icon";
import { ProfileChips } from "../components/ProfileChips";
import { Card, Screen } from "../components/Screen";
import { int, isoDay, num, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";
import { useSelectedProfile } from "../lib/selected";
import { ErrorLine } from "./Family";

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
  const [ai, setAi] = useState<"photo" | "text" | null>(null);
  const { data: found, isFetching } = useFoodSearch(q);
  const editable = (profiles ?? []).filter((p) => p.editable);

  return (
    <Screen title={t("add.title")}>
      {editable.length > 1 && (
        <div className="mb-4">
          <ProfileChips profiles={editable} current={profile} onSelect={select} />
        </div>
      )}

      {ai && profile ? (
        <AiFlow mode={ai} profileId={profile.id} onCancel={() => setAi(null)} />
      ) : picked && profile ? (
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
        <>
          <AiTiles onPick={setAi} />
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
        </>
      )}
    </Screen>
  );
}

function AiTiles({ onPick }: { onPick: (m: "photo" | "text") => void }) {
  const { data: status } = useAiStatus();
  const off = status && !status.enabled;
  const tile = "glass flex flex-col items-center gap-1.5 rounded-3xl p-5 text-base font-bold transition active:scale-95";
  return (
    <div className="mb-4">
      <div className="grid grid-cols-2 gap-3">
        <button className={`${tile} ${off ? "opacity-50" : ""}`} disabled={off} onClick={() => onPick("photo")}>
          <Icon name="camera" size={30} />
          {t("ai.photo")}
        </button>
        <button className={`${tile} ${off ? "opacity-50" : ""}`} disabled={off} onClick={() => onPick("text")}>
          <Icon name="text" size={30} />
          {t("ai.text")}
        </button>
      </div>
      {off && <p className="mt-2 text-center text-xs text-muted">{t("ai.off")}</p>}
    </div>
  );
}

/** Downscales a photo to at most 1280 px on the long side, as JPEG: enough for recognition, small to upload. */
async function shrink(file: File): Promise<Blob> {
  const bitmap = await createImageBitmap(file);
  const scale = Math.min(1, 1280 / Math.max(bitmap.width, bitmap.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(bitmap.width * scale);
  canvas.height = Math.round(bitmap.height * scale);
  canvas.getContext("2d")!.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  return new Promise((resolve) => canvas.toBlob((b) => resolve(b ?? file), "image/jpeg", 0.85));
}

interface Row extends RecognizedItem {
  key: number;
}

/** Photo or text → Claude → the list to check: grams can be changed, wrong items removed; then one meal entry. */
function AiFlow({ mode, profileId, onCancel }: { mode: "photo" | "text"; profileId: string; onCancel: () => void }) {
  const recognize = useRecognize();
  const add = useAddMeal(profileId);
  const nav = useNavigate();
  const fileRef = useRef<HTMLInputElement>(null);
  const [text, setText] = useState("");
  const [preview, setPreview] = useState<string | null>(null);
  const [rows, setRows] = useState<Row[] | null>(null);
  const [comment, setComment] = useState<string | null>(null);
  const [meal, setMeal] = useState<MealType>(guessMeal);

  useEffect(() => {
    if (mode === "photo") fileRef.current?.click();
  }, [mode]);
  useEffect(() => () => {
    if (preview) URL.revokeObjectURL(preview);
  }, [preview]);

  async function run(photo?: Blob) {
    setRows(null);
    const r = await recognize.mutateAsync({ photo, text: text.trim() || undefined });
    setRows(r.items.map((i, key) => ({ ...i, key })));
    setComment(r.comment);
  }

  async function onFile(e: ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    if (!file) return;
    const blob = await shrink(file);
    setPreview(URL.createObjectURL(blob));
    run(blob).catch(() => {});
  }

  const per = (r: Row) => r.food ?? r.estimate;
  const total = (rows ?? []).reduce(
    (a, r) => {
      const k = r.grams / 100;
      const v = per(r);
      return { kcal: a.kcal + v.kcal * k, protein: a.protein + v.protein * k, fat: a.fat + v.fat * k, carbs: a.carbs + v.carbs * k };
    },
    { kcal: 0, protein: 0, fat: 0, carbs: 0 },
  );

  async function save() {
    if (!rows?.length) return;
    await add.mutateAsync({
      day: isoDay(new Date()),
      meal,
      source: mode === "photo" ? "PHOTO" : "TEXT",
      items: rows.map((r) => (r.food ? { foodId: r.food.id, grams: r.grams } : { estimate: { name: r.name, ...r.estimate }, grams: r.grams })),
    });
    nav("/");
  }

  return (
    <div className="space-y-4">
      <input ref={fileRef} type="file" accept="image/*" capture="environment" className="hidden" onChange={onFile} />
      <Card>
        <div className="mb-3 flex items-center justify-between">
          <h2 className="text-xl font-bold">{rows ? t("ai.check") : mode === "photo" ? t("ai.photo") : t("ai.text")}</h2>
          <button onClick={onCancel} className="rounded-full p-1 text-muted" aria-label="×">
            <Icon name="close" />
          </button>
        </div>
        {preview && <img src={preview} alt="" className="mb-3 max-h-72 w-full rounded-2xl object-cover" />}
        {mode === "text" && !rows && (
          <>
            <textarea
              className="field min-h-28 resize-none"
              placeholder={t("ai.textHint")}
              value={text}
              maxLength={1000}
              onChange={(e) => setText(e.target.value)}
              autoFocus
            />
            <button className="btn mt-3 w-full" disabled={!text.trim() || recognize.isPending} onClick={() => run().catch(() => {})}>
              {t("ai.recognize")}
            </button>
          </>
        )}
        {mode === "photo" && !preview && (
          <button className="btn w-full" onClick={() => fileRef.current?.click()}>
            <Icon name="camera" size={18} /> {t("ai.photo")}
          </button>
        )}
        {recognize.isPending && <p className="mt-3 animate-pulse text-center font-semibold text-accent">{t("ai.working")}</p>}
        <ErrorLine error={recognize.error} />
      </Card>

      {rows && (
        <Card>
          {comment && <p className="mb-3 rounded-2xl bg-accent/10 p-3 text-sm">{comment}</p>}
          {rows.length === 0 ? (
            <p className="text-muted">{t("ai.nothing")}</p>
          ) : (
            <ul className="divide-y divide-line">
              {rows.map((r) => (
                <li key={r.key} className="flex items-center gap-3 py-3">
                  <div className="min-w-0 flex-1">
                    <div className="truncate font-semibold">{r.name}</div>
                    <div className="truncate text-xs text-muted">
                      {r.food ? `${t("ai.fromBase")}: ${r.food.name}` : t("ai.estimate")}
                      {r.confidence < 0.6 && ` · ${t("ai.unsure")}`} · {int((per(r).kcal * r.grams) / 100)} {t("n.kcal")}
                    </div>
                  </div>
                  <input
                    type="number"
                    inputMode="decimal"
                    className="field w-20 !px-2 text-right font-bold"
                    value={r.grams}
                    min={1}
                    onChange={(e) => setRows(rows.map((x) => (x.key === r.key ? { ...x, grams: Math.max(0, Number(e.target.value)) } : x)))}
                  />
                  <span className="text-sm text-muted">{t("n.g")}</span>
                  <button onClick={() => setRows(rows.filter((x) => x.key !== r.key))} className="rounded-full p-1 text-muted" aria-label="×">
                    <Icon name="close" size={18} />
                  </button>
                </li>
              ))}
            </ul>
          )}
          {rows.length > 0 && (
            <>
              <div className="my-4 grid grid-cols-4 gap-2 text-center text-sm">
                <Macro label={t("n.kcal")} value={int(total.kcal)} color="var(--accent)" />
                <Macro label={t("n.protein")} value={num(total.protein)} color="var(--protein)" />
                <Macro label={t("n.fat")} value={num(total.fat)} color="var(--fat)" />
                <Macro label={t("n.carbs")} value={num(total.carbs)} color="var(--carbs)" />
              </div>
              <MealChips value={meal} onChange={setMeal} />
              <button className="btn w-full" onClick={save} disabled={add.isPending || rows.some((r) => r.grams <= 0)}>
                <Icon name="check" size={18} /> {t("add.save")}
              </button>
              <ErrorLine error={add.error} />
            </>
          )}
          <button
            className="btn btn-ghost mt-3 w-full"
            onClick={() => {
              setRows(null);
              setPreview(null);
              if (mode === "photo") fileRef.current?.click();
            }}
          >
            {t("ai.again")}
          </button>
        </Card>
      )}
    </div>
  );
}

function MealChips({ value, onChange }: { value: MealType; onChange: (m: MealType) => void }) {
  return (
    <div className="mb-5 flex flex-wrap gap-2">
      {MEALS.map((m) => (
        <button
          key={m}
          onClick={() => onChange(m)}
          className={`rounded-full px-4 py-2 text-sm font-semibold ${m === value ? "bg-accent text-accent-ink" : "bg-accent/10 text-accent"}`}
        >
          {t(`meal.${m}` as MessageKey)}
        </button>
      ))}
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
      <MealChips value={meal} onChange={setMeal} />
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
