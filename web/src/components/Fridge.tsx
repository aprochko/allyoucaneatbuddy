import { useRef, useState, type ChangeEvent } from "react";
import { Link } from "react-router";
import { ApiError } from "../api/client";
import { useAiStatus, useFridge, useFridgeApply, useFridgeEdit, useFridgeIdeas, useFridgeScan } from "../api/hooks";
import { FRIDGE_UNITS, type FridgeChange, type FridgeItem, type FridgeUnit } from "../api/types";
import { int, num, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";
import { Icon } from "./Icon";
import { shrink } from "./MealChat";
import { Card } from "./Screen";
import { Sheet } from "./Sheet";
import { toast } from "./Toast";

const errorText = (e: unknown) => t(`error.${e instanceof ApiError ? e.code : "generic"}` as MessageKey);

/** «600 г», «6 шт.», «есть» */
export function amount(qty: number | null, unit: FridgeUnit): string {
  if (qty == null) return t("fridge.some");
  const n = Number.isInteger(qty) ? int(qty) : num(qty);
  return `${n} ${t(`fridge.unit.${unit}` as MessageKey)}`;
}

/** «просрочено», «сегодня», «до завтра», «до 18 дек.»; null without a date */
export function expiry(expires: string | null, daysLeft: number | null): string | null {
  if (!expires || daysLeft == null) return null;
  if (daysLeft < 0) return t("fridge.spoiled");
  if (daysLeft === 0) return t("fridge.today");
  if (daysLeft === 1) return t("fridge.tomorrow");
  if (daysLeft === 2) return t("fridge.dayAfter");
  const d = new Date(expires + "T12:00:00");
  return t("fridge.until", { date: d.toLocaleDateString("ru", { day: "numeric", month: "short" }) });
}

const soonColor = (daysLeft: number | null) => (daysLeft != null && daysLeft <= 2 ? "var(--bad)" : undefined);

/** The fridge on «План»: ideas from it, the list, updating it from photos of the shelves, editing by hand. */
export function FridgeCard({ onCook }: { onCook: (message: string) => void }) {
  const { data } = useFridge();
  const { data: ai } = useAiStatus();
  const items = data?.items ?? [];
  const { data: ideas } = useFridgeIdeas(items.length > 0 && !!ai?.enabled);
  const [sheet, setSheet] = useState<"scan" | "add" | FridgeItem | null>(null);
  const [all, setAll] = useState(false);
  const shown = all ? items : items.slice(0, 8);

  return (
    <Card className="space-y-3">
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-lg font-bold">{t("fridge.title")}</h2>
        <button className="btn btn-ghost flex items-center gap-1.5 px-3.5 py-2 text-[13px]" onClick={() => setSheet("scan")} disabled={!ai?.enabled}>
          <Icon name="camera" size={16} />
          {t("fridge.scan")}
        </button>
      </div>
      {items.length === 0 && <p className="text-[13px] font-medium leading-5 text-ink-2">{t("fridge.empty")}</p>}

      {(ideas?.ideas.length ?? 0) > 0 && (
        <div className="space-y-1.5">
          <p className="text-[13px] font-semibold text-ink-2">{t("fridge.ideas")}</p>
          {ideas!.ideas.map((i) => (
            <button key={i.name} className="press flex w-full items-center gap-3 rounded-2xl bg-surface-2 px-3.5 py-2.5 text-left" onClick={() => onCook(t("fridge.cookThis", { name: i.name }))}>
              <Icon name="sparkle" size={18} className="shrink-0 text-accent" />
              <span className="min-w-0 flex-1">
                <span className="block text-[14px] font-bold leading-5">{i.name}</span>
                {i.why && <span className="block text-[12px] font-medium leading-4 text-ink-2">{i.why}</span>}
              </span>
              <Icon name="right" size={16} className="shrink-0 text-ink-3" />
            </button>
          ))}
        </div>
      )}

      {items.length > 0 && (
        <ul>
          {shown.map((i, n) => {
            const e = expiry(i.expires, i.daysLeft);
            return (
              <li key={i.id} style={n ? { borderTop: "1px solid var(--line)" } : undefined}>
                <button className="flex w-full items-center gap-3 py-2 text-left" onClick={() => setSheet(i)}>
                  <span className="min-w-0 flex-1 truncate text-[15px] font-semibold">{i.name}</span>
                  <span className="num shrink-0 text-[13px] font-bold text-ink-2">{amount(i.qty, i.unit)}</span>
                  {e && (
                    <span className="shrink-0 text-[12px] font-bold" style={{ color: soonColor(i.daysLeft) ?? "var(--ink-3)" }}>
                      {i.approx ? "≈ " : ""}
                      {e}
                    </span>
                  )}
                </button>
              </li>
            );
          })}
        </ul>
      )}
      {items.length > 8 && (
        <button className="text-[13px] font-bold text-ink-3" onClick={() => setAll(!all)}>
          {all ? t("fridge.less") : t("fridge.all", { n: items.length })}
        </button>
      )}
      <button className="flex items-center gap-1.5 text-[13px] font-bold text-accent" onClick={() => setSheet("add")}>
        <Icon name="plus" size={16} />
        {t("fridge.add")}
      </button>

      {sheet === "scan" && <ScanSheet onClose={() => setSheet(null)} />}
      {sheet === "add" && <ItemSheet onClose={() => setSheet(null)} />}
      {sheet && typeof sheet === "object" && <ItemSheet item={sheet} onClose={() => setSheet(null)} />}
    </Card>
  );
}

// --- photos of the shelves → ticked changes -----------------------------------------------------------------------

function ScanSheet({ onClose }: { onClose: () => void }) {
  const cameraRef = useRef<HTMLInputElement>(null);
  const fileRef = useRef<HTMLInputElement>(null);
  const [photos, setPhotos] = useState<{ blob: Blob; url: string }[]>([]);
  const scan = useFridgeScan();
  const applyChanges = useFridgeApply();
  const [changes, setChanges] = useState<FridgeChange[] | null>(null);

  async function onFiles(e: ChangeEvent<HTMLInputElement>) {
    const files = [...(e.target.files ?? [])].slice(0, 6 - photos.length);
    e.target.value = "";
    const added = await Promise.all(files.map(async (f) => ({ blob: await shrink(f), url: "" })));
    setPhotos([...photos, ...added.map((a) => ({ ...a, url: URL.createObjectURL(a.blob) }))]);
  }
  const run = () => scan.mutate(photos.map((p) => p.blob), { onSuccess: (r) => setChanges(r.changes) });
  const ticked = (changes ?? []).filter((c) => c.tick);
  const toggle = (n: number) => setChanges(changes!.map((c, i) => (i === n ? { ...c, tick: !c.tick } : c)));

  return (
    <Sheet title={t("fridge.scanTitle")} onClose={onClose}>
      {changes == null ? (
        <div className="space-y-4">
          <p className="text-[14px] font-medium leading-5 text-ink-2">{t("fridge.scanHint")}</p>
          <div className="flex flex-wrap items-center gap-2">
            {photos.map((p, i) => (
              <span key={p.url} className="relative">
                <img src={p.url} alt="" className="size-16 rounded-2xl object-cover" />
                <button className="absolute -right-1.5 -top-1.5 grid size-6 place-items-center rounded-full bg-surface-3 text-ink-2" onClick={() => setPhotos(photos.filter((_, j) => j !== i))} aria-label="✕">
                  <Icon name="close" size={14} />
                </button>
              </span>
            ))}
            {photos.length < 6 && (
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
          {scan.error && (
            <p className="text-[13px] font-semibold" style={{ color: "var(--bad)" }} role="alert">
              {errorText(scan.error)}
            </p>
          )}
          <button className="btn w-full" disabled={photos.length === 0 || scan.isPending} onClick={run}>
            {scan.isPending ? t("fridge.reading") : t("fridge.read")}
          </button>
        </div>
      ) : (
        <div className="space-y-3">
          {scan.data?.comment && <p className="text-[14px] font-medium text-ink-2">{scan.data.comment}</p>}
          {changes.length === 0 && <p className="text-[14px] font-semibold">{t("fridge.nothingSeen")}</p>}
          {changes.length > 0 && changes.every((c) => c.kind === "GONE") && <p className="text-[14px] font-semibold">{t("fridge.allSame")}</p>}
          <ul className="space-y-1">
            {changes.map((c, n) => (
              <li key={n}>
                <button className="flex w-full items-start gap-3 py-1.5 text-left" onClick={() => toggle(n)}>
                  <span
                    className="mt-0.5 grid size-6 shrink-0 place-items-center rounded-lg border-2"
                    style={c.tick ? { background: "var(--accent)", borderColor: "var(--accent)", color: "var(--accent-ink)" } : { borderColor: "var(--line-strong)" }}
                  >
                    {c.tick && <Icon name="check" size={14} />}
                  </span>
                  <span className="min-w-0 flex-1 text-[14px] leading-5">
                    <span className="font-bold">{c.name}</span>
                    <span className="block text-[13px] font-medium text-ink-2">{changeText(c)}</span>
                  </span>
                </button>
              </li>
            ))}
          </ul>
          {applyChanges.error && (
            <p className="text-[13px] font-semibold" style={{ color: "var(--bad)" }} role="alert">
              {errorText(applyChanges.error)}
            </p>
          )}
          <button
            className="btn w-full"
            disabled={ticked.length === 0 || applyChanges.isPending}
            onClick={() =>
              applyChanges.mutate(ticked, {
                onSuccess: () => {
                  toast(t("fridge.applied"));
                  onClose();
                },
              })
            }
          >
            {t("fridge.apply", { n: ticked.length })}
          </button>
          <button className="mx-auto block text-[13px] font-bold text-ink-3" onClick={() => setChanges(null)}>
            {t("fridge.morePhotos")}
          </button>
        </div>
      )}
    </Sheet>
  );
}

function changeText(c: FridgeChange): string {
  const e = c.expires ? expiry(c.expires, Math.round((Date.parse(c.expires) - Date.parse(new Date().toISOString().slice(0, 10))) / 86400000)) : null;
  if (c.kind === "ADD") return [t("fridge.new"), amount(c.qty, c.unit), e && (c.approx ? "≈ " : "") + e].filter(Boolean).join(" · ");
  if (c.kind === "UPDATE") return t("fridge.was", { from: amount(c.from, c.unit), to: amount(c.qty, c.unit) });
  return t("fridge.notSeen");
}

// --- one item by hand ---------------------------------------------------------------------------------------------

function ItemSheet({ item, onClose }: { item?: FridgeItem; onClose: () => void }) {
  const edit = useFridgeEdit();
  const [name, setName] = useState(item?.name ?? "");
  const [qty, setQty] = useState(item?.qty != null ? String(item.qty) : "");
  const [unit, setUnit] = useState<FridgeUnit>(item?.unit ?? "g");
  const [per, setPer] = useState(item?.gramsPerUnit != null ? String(item.gramsPerUnit) : "");
  const [expires, setExpires] = useState(item?.expires ?? "");
  const busy = edit.add.isPending || edit.save.isPending || edit.remove.isPending;
  const error = edit.add.error ?? edit.save.error ?? edit.remove.error;
  const number = (s: string) => (s.trim() === "" ? null : Number(s.replace(",", ".")));

  function save() {
    const body = { name: name.trim(), qty: number(qty), unit, gramsPerUnit: unit === "pcs" ? number(per) : null, expires: expires || null };
    if (item) edit.save.mutate({ id: item.id, ...body }, { onSuccess: onClose });
    else edit.add.mutate(body, { onSuccess: onClose });
  }

  return (
    <Sheet title={item ? item.name : t("fridge.add")} onClose={onClose}>
      <div className="space-y-3">
        <label className="block">
          <span className="mb-1 block text-[13px] font-semibold text-ink-2">{t("fridge.name")}</span>
          <input className="field w-full" value={name} maxLength={100} onChange={(e) => setName(e.target.value)} placeholder={t("fridge.namePlaceholder")} />
        </label>
        <div className="flex gap-2">
          <label className="block flex-1">
            <span className="mb-1 block text-[13px] font-semibold text-ink-2">{t("fridge.qty")}</span>
            <input className="field w-full" inputMode="decimal" value={qty} onChange={(e) => setQty(e.target.value)} placeholder={t("fridge.some")} />
          </label>
          <label className="block w-28">
            <span className="mb-1 block text-[13px] font-semibold text-ink-2">{t("fridge.unitLabel")}</span>
            <select className="field w-full" value={unit} onChange={(e) => setUnit(e.target.value as FridgeUnit)}>
              {FRIDGE_UNITS.map((u) => (
                <option key={u} value={u}>
                  {t(`fridge.unit.${u}` as MessageKey)}
                </option>
              ))}
            </select>
          </label>
        </div>
        {unit === "pcs" && (
          <label className="block">
            <span className="mb-1 block text-[13px] font-semibold text-ink-2">{t("fridge.perUnit")}</span>
            <input className="field w-full" inputMode="decimal" value={per} onChange={(e) => setPer(e.target.value)} />
          </label>
        )}
        <label className="block">
          <span className="mb-1 block text-[13px] font-semibold text-ink-2">
            {t("fridge.expires")}
            {item?.approx && item.expires === expires ? ` · ${t("fridge.approx")}` : ""}
          </span>
          <input className="field w-full" type="date" value={expires} onChange={(e) => setExpires(e.target.value)} />
        </label>
        {error && (
          <p className="text-[13px] font-semibold" style={{ color: "var(--bad)" }} role="alert">
            {errorText(error)}
          </p>
        )}
        <button className="btn w-full" disabled={busy || !name.trim()} onClick={save}>
          {t("prefs.save")}
        </button>
        {item && (
          <button className="mx-auto flex items-center gap-1.5 text-[13px] font-bold" style={{ color: "var(--bad)" }} disabled={busy} onClick={() => edit.remove.mutate(item.id, { onSuccess: onClose })}>
            <Icon name="trash" size={16} />
            {t("fridge.removeItem")}
          </button>
        )}
      </div>
    </Sheet>
  );
}

// --- «Сегодня»: what spoils soon ----------------------------------------------------------------------------------

/** On today's page: what to eat first, with a way to the planner. Nothing when nothing spoils soon. */
export function SoonCard() {
  const { data } = useFridge();
  const soon = data?.soon ?? [];
  if (soon.length === 0) return null;
  const names = soon.map((s) => s.name);
  return (
    <Card className="flex items-start gap-3">
      <span className="grid size-10 shrink-0 place-items-center rounded-2xl" style={{ background: "color-mix(in oklab, var(--bad) 14%, transparent)", color: "var(--bad)" }}>
        <Icon name="alert" size={20} />
      </span>
      <div className="min-w-0 flex-1 space-y-1.5">
        <p className="text-[15px] font-extrabold">{t("fridge.soonTitle")}</p>
        <p className="text-[13px] font-medium leading-5 text-ink-2">
          {soon
            .slice(0, 4)
            .map((s) => `${s.name} — ${expiry("x", s.daysLeft)}`)
            .join(", ")}
        </p>
        <Link to={`/plan?cook=${encodeURIComponent(names.slice(0, 4).join(", "))}`} className="inline-block text-[13px] font-bold text-accent">
          {t("fridge.soonCook")}
        </Link>
      </div>
    </Card>
  );
}
