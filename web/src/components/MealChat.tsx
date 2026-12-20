import { useEffect, useRef, useState, type ChangeEvent, type FormEvent } from "react";
import { ApiError } from "../api/client";
import type { MessageKey } from "../i18n/ru";
import { useAddMeal, useMealSlots, useRecognize } from "../api/hooks";
import type { RecognizedItem } from "../api/types";
import { int, num, t } from "../i18n";
import { guessMeal, mealName } from "../lib/meals";
import { ErrorLine } from "../pages/Family";
import { Icon } from "./Icon";
import { toast } from "./Toast";
import { MicButton, voiceError } from "./Voice";
import { useDictation } from "../lib/voice";
import { MealChips } from "./MealChips";

/** Downscales a photo to at most 1280 px on the long side, as JPEG: enough for recognition, small to upload. */
export async function shrink(file: File): Promise<Blob> {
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

type Message = { from: "me"; text?: string; photos?: string[] } | { from: "ai"; text: string; error?: boolean };

/** Photos in one conversation (as the server allows). */
const MAX_PHOTOS = 6;

const per = (r: Row) => r.food ?? r.estimate;
const scaled = (r: Row) => {
  const k = r.grams / 100;
  const v = per(r);
  return { kcal: v.kcal * k, protein: v.protein * k, fat: v.fat * k, carbs: v.carbs * k };
};

/**
 * Logging a meal as a conversation with Claude: a photo and/or words, then corrections in the same chat
 * («котлета была больше», «добавь хлеб»); the answer is the whole list, editable by hand. Saved with the person's
 * messages as the entry's prompt and the photos attached.
 */
export function MealChat({
  profileId,
  day,
  meal: initialMeal,
  onSaved,
  onMealChange,
  compact,
  autoCamera,
}: {
  /** Open the camera at once (the «Фото» button of an empty day). */
  autoCamera?: boolean;
  profileId: string;
  day: string;
  meal?: string;
  /** The meal is chosen outside (above the chat): no chips of its own, a change goes there. */
  onMealChange?: (key: string) => void;
  onSaved?: (day: string) => void;
  compact?: boolean;
}) {
  const recognize = useRecognize();
  const add = useAddMeal(profileId);
  const { data: slots } = useMealSlots(profileId);
  const fileRef = useRef<HTMLInputElement>(null);
  const cameraRef = useRef<HTMLInputElement>(null);
  // Messages written while Claude is still answering wait here and go together as soon as it is done.
  const queue = useRef<{ text?: string; photos: Blob[] }[]>([]);
  const busy = useRef(false);
  // The conversation as the next request needs it, without waiting for a rerender.
  const conv = useRef<{ history: string[]; photoIds: string[]; rows: Row[] | null }>({ history: [], photoIds: [], rows: null });
  const endRef = useRef<HTMLDivElement>(null);
  const textRef = useRef<HTMLTextAreaElement>(null);
  const [text, setText] = useState("");
  const [photos, setPhotos] = useState<{ blob: Blob; url: string }[]>([]);
  const [waiting, setWaiting] = useState(false);
  const [messages, setMessages] = useState<Message[]>([]);
  const [history, setHistory] = useState<string[]>([]);
  const [photoIds, setPhotoIds] = useState<string[]>([]);
  const [rows, setRows] = useState<Row[] | null>(null);
  const [meal, setMeal] = useState<string | undefined>(initialMeal);
  const [saved, setSaved] = useState(false);
  const chosenMeal = meal ?? (slots ? guessMeal(slots) : undefined);
  const dictation = useDictation(text, setText, (code) => toast(voiceError(code)));

  useEffect(() => setMeal(initialMeal), [initialMeal]);
  useEffect(() => {
    conv.current.rows = rows;
  }, [rows]);
  useEffect(() => {
    // Right after the tap that brought us here the browser still lets a page open the camera.
    if (autoCamera) cameraRef.current?.click();
  }, [autoCamera]);
  // the field grows with what is typed, up to its max height
  useEffect(() => {
    const el = textRef.current;
    if (!el) return;
    el.style.height = "auto";
    if (text) el.style.height = `${el.scrollHeight + 2}px`;
  }, [text]);
  useEffect(() => {
    endRef.current?.scrollIntoView({ behavior: "smooth", block: "end" });
  }, [messages.length, rows, waiting]);

  function reset() {
    setMessages([]);
    setHistory([]);
    setPhotoIds([]);
    setRows(null);
    setText("");
    setPhotos([]);
    setSaved(false);
    queue.current = [];
    conv.current = { history: [], photoIds: [], rows: null };
  }

  function send(e?: FormEvent) {
    e?.preventDefault();
    const message = text.trim();
    if (!message && photos.length === 0) return;
    setSaved(false);
    setMessages((m) => [...m, { from: "me", text: message || undefined, photos: photos.map((p) => p.url) }]);
    queue.current.push({ text: message || undefined, photos: photos.map((p) => p.blob) });
    setText("");
    setPhotos([]);
    if (!busy.current) void flush();
  }

  /** Sends what is queued, all of it at once, until nothing is left. */
  async function flush() {
    busy.current = true;
    setWaiting(true);
    try {
      while (queue.current.length) {
        const batch = queue.current.splice(0);
        const message = batch.map((b) => b.text).filter(Boolean).join("\n") || undefined;
        const c = conv.current;
        try {
          const r = await recognize.mutateAsync({
            photos: batch.flatMap((b) => b.photos),
            text: message,
            photoIds: c.photoIds,
            history: c.history,
            items: c.rows?.map((x) => ({ name: x.name, grams: x.grams })),
          });
          const next = r.items.map((i, key) => ({ ...i, key: Date.now() + key }));
          conv.current = { photoIds: r.photoIds, history: message ? [...c.history, message] : c.history, rows: next };
          setPhotoIds(r.photoIds);
          setHistory(conv.current.history);
          setRows(next);
          setMessages((m) => [...m, { from: "ai", text: r.comment ?? (r.items.length ? t("chat.done") : t("ai.nothing")) }]);
        } catch (err) {
          const key = `error.${err instanceof ApiError ? err.code : ""}` as MessageKey;
          const known = err instanceof ApiError && t(key) !== key;
          setMessages((m) => [...m, { from: "ai", text: known ? t(key) : t("chat.failed"), error: true }]);
        }
      }
    } finally {
      busy.current = false;
      setWaiting(false);
    }
  }

  async function onFiles(e: ChangeEvent<HTMLInputElement>) {
    const files = [...(e.target.files ?? [])];
    e.target.value = "";
    const room = MAX_PHOTOS - photoIds.length - photos.length - queue.current.reduce((n, q) => n + q.photos.length, 0);
    if (files.length > room) setMessages((m) => [...m, { from: "ai", text: t("error.too_many_photos"), error: true }]);
    const added = await Promise.all(files.slice(0, Math.max(0, room)).map(async (f) => {
      const blob = await shrink(f);
      return { blob, url: URL.createObjectURL(blob) };
    }));
    setPhotos((p) => [...p, ...added]);
  }

  async function save() {
    if (!rows?.length || !chosenMeal) return;
    await add.mutateAsync({
      day,
      meal: chosenMeal,
      source: photoIds.length ? "PHOTO" : "TEXT",
      prompt: history.join("\n") || undefined,
      photoIds,
      items: rows.map((r) => (r.food ? { foodId: r.food.id, grams: r.grams } : { estimate: { name: r.name, ...r.estimate }, grams: r.grams })),
    });
    setSaved(true);
    const savedTo = mealName(slots?.find((s) => s.key === chosenMeal));
    setMessages((m) => [...m, { from: "ai", text: t("chat.saved", { meal: savedTo }) }]);
    setRows(null);
    setHistory([]);
    setPhotoIds([]);
    onSaved?.(day);
  }

  const total = (rows ?? []).reduce(
    (a, r) => {
      const s = scaled(r);
      return { kcal: a.kcal + s.kcal, protein: a.protein + s.protein, fat: a.fat + s.fat, carbs: a.carbs + s.carbs };
    },
    { kcal: 0, protein: 0, fat: 0, carbs: 0 },
  );

  return (
    <div className={`flex flex-col ${compact ? "h-full" : "min-h-[calc(100dvh-19rem)] lg:min-h-[calc(100dvh-16rem)]"}`}>
      <div className={`flex-1 space-y-3 ${compact ? "overflow-y-auto pr-1" : ""}`}>
        {messages.length === 0 && (
          <div className="rounded-3xl bg-accent/10 p-4 text-sm leading-relaxed">
            <div className="mb-1 font-bold text-accent">{t("chat.helloTitle")}</div>
            {t("chat.hello")}
          </div>
        )}
        {messages.map((m, i) =>
          m.from === "me" ? (
            <div key={i} className="ml-10 flex flex-col items-end gap-1.5">
              {m.photos?.length === 1 && <img src={m.photos[0]} alt="" className="max-h-56 rounded-3xl rounded-br-lg object-cover shadow-sm" />}
              {(m.photos?.length ?? 0) > 1 && (
                <div className="flex flex-wrap justify-end gap-1.5">
                  {m.photos!.map((url) => (
                    <img key={url} src={url} alt="" className="size-28 rounded-2xl object-cover shadow-sm" />
                  ))}
                </div>
              )}
              {m.text && <div className="rounded-3xl rounded-br-lg bg-accent px-4 py-2.5 text-accent-ink">{m.text}</div>}
            </div>
          ) : (
            <div key={i} className={`mr-10 w-fit rounded-3xl rounded-bl-lg px-4 py-2.5 ${m.error ? "bg-danger/10 text-danger" : "bg-surface shadow-sm"}`}>
              {m.text}
            </div>
          ),
        )}
        {waiting && (
          <div className="mr-10 flex w-fit gap-1 rounded-3xl rounded-bl-lg bg-surface px-4 py-3.5 shadow-sm" aria-label={t("ai.working")}>
            {[0, 1, 2].map((d) => (
              <span key={d} className="size-2 animate-bounce rounded-full bg-muted" style={{ animationDelay: `${d * 120}ms` }} />
            ))}
          </div>
        )}

        {rows && rows.length > 0 && (
          <div className="rounded-3xl border border-line bg-surface p-4 shadow-sm">
            <ul className="divide-y divide-line">
              {rows.map((r) => {
                const s = scaled(r);
                return (
                  <li key={r.key} className="flex items-center gap-2 py-2.5">
                    <div className="min-w-0 flex-1">
                      <div className="truncate font-semibold">{r.name}</div>
                      <div className="text-xs text-muted">
                        <span className="font-semibold text-ink">{int(s.kcal)} {t("n.kcal")}</span>
                        {" · "}
                        {t("n.protein1")} {num(s.protein)} · {t("n.fat1")} {num(s.fat)} · {t("n.carbs1")} {num(s.carbs)}
                      </div>
                      <div className="truncate text-xs text-muted">
                        {r.food ? t("ai.fromBase") : t("ai.estimate")}
                        {r.confidence < 0.6 && ` · ${t("ai.unsure")}`}
                      </div>
                    </div>
                    <label className="flex shrink-0 items-center gap-1">
                      <input
                        type="number"
                        inputMode="decimal"
                        className="field w-[4.5rem] !px-2 !py-1.5 text-right font-bold"
                        value={r.grams}
                        min={1}
                        aria-label={t("add.grams")}
                        onChange={(e) => setRows(rows.map((x) => (x.key === r.key ? { ...x, grams: Math.max(0, Number(e.target.value)) } : x)))}
                      />
                      <span className="text-sm text-muted">{t("n.g")}</span>
                    </label>
                    <button onClick={() => setRows(rows.filter((x) => x.key !== r.key))} className="shrink-0 rounded-full p-1 text-muted" aria-label={t("today.delete")}>
                      <Icon name="close" size={18} />
                    </button>
                  </li>
                );
              })}
            </ul>
            <div className="mt-2 flex items-baseline justify-between border-t border-line pt-3 text-sm">
              <span className="font-bold">
                {t("ai.total")}: {int(total.kcal)} {t("n.kcal")}
              </span>
              <span className="text-muted">
                {t("n.protein1")} {int(total.protein)} · {t("n.fat1")} {int(total.fat)} · {t("n.carbs1")} {int(total.carbs)}
              </span>
            </div>
            {slots && !onMealChange && (
              <div className="mt-3">
                <MealChips slots={slots} value={chosenMeal} onChange={setMeal} />
              </div>
            )}
            <button className="btn mt-3 w-full" onClick={save} disabled={add.isPending || !chosenMeal || rows.some((r) => r.grams <= 0)}>
              <Icon name="check" size={18} /> {t("chat.save", { meal: mealName(slots?.find((s) => s.key === chosenMeal)) })}
            </button>
            <ErrorLine error={add.error} />
          </div>
        )}
        {saved && (
          <button className="btn btn-ghost w-full" onClick={reset}>
            {t("chat.new")}
          </button>
        )}
        <div ref={endRef} />
      </div>

      <form onSubmit={send} className={`${compact ? "mt-3" : "sticky bottom-[calc(88px+env(safe-area-inset-bottom))] mt-4 lg:bottom-6"} glass rounded-[28px] p-2`}>
        {photos.length > 0 && (
          <div className="mb-2 ml-1 flex flex-wrap gap-2">
            {photos.map((p) => (
              <div key={p.url} className="relative">
                <img src={p.url} alt="" className="h-20 rounded-2xl object-cover" />
                <button type="button" onClick={() => setPhotos((all) => all.filter((x) => x !== p))} className="absolute -right-2 -top-2 rounded-full bg-ink p-0.5 text-surface" aria-label="×">
                  <Icon name="close" size={14} />
                </button>
              </div>
            ))}
          </div>
        )}
        <div className="flex items-end gap-1.5">
          <input ref={cameraRef} type="file" accept="image/*" capture="environment" className="hidden" onChange={onFiles} />
          <input ref={fileRef} type="file" accept="image/*" multiple className="hidden" onChange={onFiles} />
          <button type="button" onClick={() => cameraRef.current?.click()} className="shrink-0 rounded-full bg-accent/10 p-3 text-accent" aria-label={t("ai.camera")} title={t("ai.camera")}>
            <Icon name="camera" size={20} />
          </button>
          <button type="button" onClick={() => fileRef.current?.click()} className="shrink-0 rounded-full bg-accent/10 p-3 text-accent" aria-label={t("ai.gallery")} title={t("ai.gallery")}>
            <Icon name="photo" size={20} />
          </button>
          <textarea
            ref={textRef}
            rows={1}
            className="field max-h-32 min-h-11 flex-1 resize-none overflow-y-auto !rounded-3xl !py-2.5 [scrollbar-width:none]"
            placeholder={dictation.listening ? t("voice.speak") : rows ? t("chat.refine") : t("ai.textHint")}
            value={text}
            maxLength={1000}
            onChange={(e) => setText(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === "Enter" && !e.shiftKey) {
                e.preventDefault();
                send();
              }
            }}
          />
          {dictation.supported && (dictation.listening || (!text.trim() && photos.length === 0)) ? (
            <MicButton listening={dictation.listening} onClick={dictation.toggle} />
          ) : (
            <button type="submit" disabled={!text.trim() && photos.length === 0} className="shrink-0 rounded-full bg-accent p-3 text-accent-ink disabled:opacity-40" aria-label={t("chat.send")}>
              <Icon name="send" size={20} />
            </button>
          )}
        </div>
      </form>
    </div>
  );
}
