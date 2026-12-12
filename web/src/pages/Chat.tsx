import { useEffect, useRef, useState, type FormEvent } from "react";
import { useSearchParams } from "react-router";
import { ApiError } from "../api/client";
import { useAiStatus, useAsk, useEditEntry, useMe, useMealSlots, useProfiles } from "../api/hooks";
import type { AskMessage, MealSlot, Proposal } from "../api/types";
import { Icon } from "../components/Icon";
import { ProfileChips } from "../components/ProfileChips";
import { Card, Screen } from "../components/Screen";
import { dayLabel, isoDay, num, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";
import { mealName } from "../lib/meals";
import { shown, useSelectedProfile } from "../lib/selected";

/** A turn as shown: the person's words, or the assistant's reply with the changes it proposes. */
interface Shown extends AskMessage {
  proposals?: (Proposal & { applied?: boolean })[];
}

const SUGGESTIONS: MessageKey[] = ["ask.s1", "ask.s2", "ask.s3", "ask.s4"];
const storeKey = (profileId: string, day: string) => `nyam.ask.${profileId}.${day}`;

/**
 * The diary assistant: questions about the day and the week, and corrections it proposes and the person applies with
 * a tap. Adding food stays with «+». The talk is kept for the session, per person and day.
 */
export function Chat() {
  const { data: me } = useMe();
  const { data: all } = useProfiles();
  const profiles = shown(me, all);
  const [profile, select] = useSelectedProfile(me, profiles);
  const [params] = useSearchParams();
  const today = isoDay(new Date());
  const day = params.get("day") ?? today;
  const { data: ai } = useAiStatus();
  return (
    <Screen title={t("ask.title")} subtitle={dayLabel(day, today)}>
      <div className="space-y-4">
        {(profiles?.length ?? 0) > 1 && <ProfileChips profiles={profiles ?? []} current={profile} onSelect={select} />}
        {ai && !ai.enabled ? (
          <Card>
            <p className="text-[14px] font-medium text-ink-2">{t("error.ai_disabled")}</p>
          </Card>
        ) : (
          profile && <Talk key={`${profile.id}-${day}`} profileId={profile.id} editable={profile.editable} day={day} />
        )}
      </div>
    </Screen>
  );
}

function Talk({ profileId, editable, day }: { profileId: string; editable: boolean; day: string }) {
  const [shown, setShown] = useState<Shown[]>(() => {
    try {
      return JSON.parse(sessionStorage.getItem(storeKey(profileId, day)) ?? "[]") as Shown[];
    } catch {
      return [];
    }
  });
  const [text, setText] = useState("");
  const ask = useAsk(profileId);
  const { data: slots } = useMealSlots(profileId);
  const endRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    sessionStorage.setItem(storeKey(profileId, day), JSON.stringify(shown));
    endRef.current?.scrollIntoView({ behavior: "smooth", block: "end" });
  }, [shown, profileId, day]);

  function send(question: string, e?: FormEvent) {
    e?.preventDefault();
    const q = question.trim();
    if (!q || ask.isPending) return;
    const next = [...shown, { fromPerson: true, text: q }];
    setShown(next);
    setText("");
    // The last 30 turns are enough context; the server sees the diary itself.
    const messages = next.slice(-30).map(({ fromPerson, text }) => ({ fromPerson, text }));
    ask.mutate(
      { day, messages },
      {
        onSuccess: (r) => setShown((s) => [...s, { fromPerson: false, text: r.reply, proposals: r.proposals }]),
        onError: () => setShown((s) => s.slice(0, -1)),
      },
    );
  }

  const markApplied = (turn: number, i: number) =>
    setShown((s) => s.map((m, k) => (k === turn ? { ...m, proposals: m.proposals?.map((p, j) => (j === i ? { ...p, applied: true } : p)) } : m)));

  const error = ask.error ? `error.${ask.error instanceof ApiError ? ask.error.code : "generic"}` : null;

  return (
    <div className="flex min-h-[60dvh] flex-col">
      <div className="flex-1 space-y-3">
        <div className="glass glow rise rounded-3xl p-4">
          <div className="mb-1 flex items-center gap-1.5 text-[13px] font-extrabold text-accent">
            <Icon name="sparkle" size={16} /> {t("ask.title")}
          </div>
          <p className="text-[14px] font-medium leading-5 text-ink-2">{t("ask.hello")}</p>
          {!editable && <p className="mt-1 text-[13px] font-semibold text-ink-3">{t("ask.readOnly")}</p>}
        </div>

        {shown.length === 0 && (
          <div className="flex flex-wrap gap-2">
            {SUGGESTIONS.filter((k) => editable || k !== "ask.s4").map((k) => (
              <button key={k} className="glass press rounded-full px-3.5 py-2 text-[13px] font-bold" onClick={() => send(t(k))}>
                {t(k)}
              </button>
            ))}
          </div>
        )}

        {shown.map((m, turn) =>
          m.fromPerson ? (
            <div key={turn} className="rise ml-auto w-fit max-w-[85%] rounded-3xl rounded-br-lg bg-accent px-4 py-2.5 text-[15px] font-medium text-accent-ink">
              {m.text}
            </div>
          ) : (
            <div key={turn} className="rise max-w-[92%] space-y-2">
              <div className="glass whitespace-pre-line rounded-3xl rounded-bl-lg px-4 py-3 text-[15px] font-medium leading-[22px]">{m.text}</div>
              {m.proposals?.map((p, i) => (
                <ProposalCard key={i} p={p} slots={slots ?? []} onApplied={() => markApplied(turn, i)} />
              ))}
            </div>
          ),
        )}

        {ask.isPending && (
          <div className="glass flex w-fit items-center gap-2 rounded-3xl rounded-bl-lg px-4 py-3 text-[14px] font-semibold text-ink-2">
            <span className="size-4 animate-spin rounded-full border-2 border-current/30 border-t-current" />
            {t("ask.thinking")}
          </div>
        )}
        {error && (
          <p className="text-center text-[13px] font-semibold" style={{ color: "var(--bad)" }} role="alert">
            {t(error as MessageKey)}
          </p>
        )}
        {shown.length > 0 && !ask.isPending && (
          <button className="mx-auto block text-[13px] font-bold text-ink-3" onClick={() => setShown([])}>
            {t("ask.clear")}
          </button>
        )}
        <div ref={endRef} />
      </div>

      <form onSubmit={(e) => send(text, e)} className="glass sticky bottom-[calc(96px+env(safe-area-inset-bottom))] mt-4 flex items-end gap-2 rounded-[28px] p-2 lg:bottom-6">
        <textarea
          rows={1}
          className="field max-h-32 min-h-11 flex-1 resize-none !rounded-3xl !py-2.5"
          placeholder={t("ask.placeholder")}
          value={text}
          maxLength={2000}
          onChange={(e) => setText(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === "Enter" && !e.shiftKey) {
              e.preventDefault();
              send(text);
            }
          }}
        />
        <button type="submit" disabled={!text.trim() || ask.isPending} className="shrink-0 rounded-full bg-accent p-3 text-accent-ink disabled:opacity-40" aria-label={t("chat.send")}>
          <Icon name="send" size={20} />
        </button>
      </form>
    </div>
  );
}

function ProposalCard({ p, slots, onApplied }: { p: Proposal & { applied?: boolean }; slots: MealSlot[]; onApplied: () => void }) {
  const edit = useEditEntry();
  const busy = edit.grams.isPending || edit.removeItem.isPending || edit.move.isPending;
  const [failed, setFailed] = useState(false);
  const slot = (key: string | null) => mealName(slots.find((s) => s.key === key), key ?? "");
  const text =
    p.kind === "SET_GRAMS"
      ? t("ask.setGrams", { name: p.label, from: num(p.fromGrams), to: num(p.grams) })
      : p.kind === "DELETE_ITEM"
        ? t("ask.delete", { name: p.label })
        : t("ask.move", { name: p.label, meal: slot(p.meal) });
  const icon = p.kind === "SET_GRAMS" ? "edit" : p.kind === "DELETE_ITEM" ? "trash" : "move";

  async function apply() {
    setFailed(false);
    try {
      if (p.kind === "SET_GRAMS" && p.itemId) await edit.grams.mutateAsync({ entryId: p.entryId, itemId: p.itemId, grams: p.grams });
      else if (p.kind === "DELETE_ITEM" && p.itemId) await edit.removeItem.mutateAsync({ entryId: p.entryId, itemId: p.itemId });
      else if (p.kind === "MOVE_ENTRY" && p.meal) await edit.move.mutateAsync({ entryId: p.entryId, meal: p.meal });
      navigator.vibrate?.(10);
      onApplied();
    } catch {
      setFailed(true);
    }
  }

  return (
    <div className="glass flex items-center gap-3 rounded-2xl p-3">
      <span className="grid size-9 shrink-0 place-items-center rounded-xl" style={{ background: p.kind === "DELETE_ITEM" ? "color-mix(in oklab, var(--bad) 12%, transparent)" : "var(--accent-soft)", color: p.kind === "DELETE_ITEM" ? "var(--bad)" : "var(--accent)" }}>
        <Icon name={icon} size={18} />
      </span>
      <span className="min-w-0 flex-1 text-[14px] font-bold leading-5">
        {text}
        {failed && <span className="block text-xs font-semibold" style={{ color: "var(--bad)" }}>{t("error.generic")}</span>}
      </span>
      {p.applied ? (
        <span className="flex shrink-0 items-center gap-1 text-[13px] font-extrabold" style={{ color: "var(--good)" }}>
          <Icon name="check" size={16} /> {t("ask.applied")}
        </span>
      ) : (
        <button className="press shrink-0 rounded-full bg-accent px-3.5 py-2 text-[13px] font-extrabold text-accent-ink disabled:opacity-60" disabled={busy} onClick={apply}>
          {t("ask.apply")}
        </button>
      )}
    </div>
  );
}
