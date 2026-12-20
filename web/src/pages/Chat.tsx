import { useEffect, useRef, useState, type FormEvent } from "react";
import { useSearchParams } from "react-router";
import { ApiError } from "../api/client";
import { useAiStatus, useAsk, useEditEntry, useMe, useMealSlots, useProfiles, useSaveGoal } from "../api/hooks";
import type { AskMessage, AskReply, GoalInput, MealSlot, Proposal } from "../api/types";
import { Icon } from "../components/Icon";
import { ProfileChips } from "../components/ProfileChips";
import { toast } from "../components/Toast";
import { MicButton, VoiceChips, voiceError } from "../components/Voice";
import { Card, Screen } from "../components/Screen";
import { dayLabel, isoDay, num, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";
import { mealName } from "../lib/meals";
import { shown, useSelectedProfile } from "../lib/selected";
import { answer, canListen, canSpeak, isStop, keepAwake, listen, silence, speak, unlockSpeech, useDictation, useVoices, VoiceError, type Listening } from "../lib/voice";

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
  const area = useRef<HTMLTextAreaElement | null>(null);
  // The field grows with the text (up to max-h), so a long question is never cut.
  const grow = (el: HTMLTextAreaElement | null) => {
    area.current = el;
    if (!el) return;
    el.style.height = "auto";
    el.style.height = `${el.scrollHeight + 2}px`;
  };
  useEffect(() => grow(area.current), [text]);

  useEffect(() => {
    sessionStorage.setItem(storeKey(profileId, day), JSON.stringify(shown));
    endRef.current?.scrollIntoView({ behavior: "smooth", block: "end" });
  }, [shown, profileId, day]);

  // The latest turns for the voice loop, which runs across renders.
  const latest = useRef(shown);
  latest.current = shown;

  /** Sends a question; the reply, or null when it failed (the question is taken back then). */
  async function ask1(question: string): Promise<AskReply | null> {
    const q = question.trim();
    if (!q || ask.isPending) return null;
    const next = [...latest.current, { fromPerson: true, text: q }];
    latest.current = next;
    setShown(next);
    setText("");
    // The last 30 turns are enough context; the server sees the diary itself.
    const messages = next.slice(-30).map(({ fromPerson, text }) => ({ fromPerson, text }));
    try {
      const r = await ask.mutateAsync({ day, messages });
      setShown((s) => {
        const after = [...s, { fromPerson: false, text: r.reply, proposals: r.proposals }];
        latest.current = after;
        return after;
      });
      return r;
    } catch {
      setShown((s) => s.slice(0, -1));
      return null;
    }
  }

  function send(question: string, e?: FormEvent) {
    e?.preventDefault();
    void ask1(question);
  }

  const markApplied = (turn: number, i: number) =>
    setShown((s) => s.map((m, k) => (k === turn ? { ...m, proposals: m.proposals?.map((p, j) => (j === i ? { ...p, applied: true } : p)) } : m)));

  const applyProposal = useApplyProposal(profileId);
  const dictation = useDictation(text, setText, (code) => toast(voiceError(code)));
  const voices = useVoices();
  const voice = useVoiceMode({ ask: ask1, apply: applyProposal, markApplied, latest, editable, preset: voices.preset });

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
                <ProposalCard key={i} p={p} profileId={profileId} slots={slots ?? []} onApplied={() => markApplied(turn, i)} />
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

      <div
        className="sticky bottom-0 -mx-4 mt-4 px-4 pt-3 pb-[calc(96px+env(safe-area-inset-bottom))] lg:pb-6"
        style={{ background: "linear-gradient(to bottom, transparent, var(--bg) 18px)" }}
      >
      {voice.phase ? (
        <VoicePanel voice={voice} voices={voices} />
      ) : (
      <form onSubmit={(e) => send(text, e)} className="glass flex items-end gap-2 rounded-[28px] p-2">
        {canListen() && canSpeak() && (
          <button type="button" onClick={voice.start} className="shrink-0 rounded-full bg-accent/10 p-3 text-accent" aria-label={t("voice.mode")} title={t("voice.mode")}>
            <Icon name="headset" size={20} />
          </button>
        )}
        <textarea
          ref={grow}
          rows={1}
          className="field max-h-32 min-h-11 flex-1 resize-none !rounded-3xl !py-2.5 leading-6"
          placeholder={dictation.listening ? t("voice.speak") : t("ask.placeholder")}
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
        {dictation.supported && (dictation.listening || !text.trim()) ? (
          <MicButton listening={dictation.listening} onClick={dictation.toggle} />
        ) : (
          <button type="submit" disabled={!text.trim() || ask.isPending} className="shrink-0 rounded-full bg-accent p-3 text-accent-ink disabled:opacity-40" aria-label={t("chat.send")}>
            <Icon name="send" size={20} />
          </button>
        )}
      </form>
      )}
      </div>
    </div>
  );
}

function goalText(g: GoalInput) {
  const parts = [t(`goal.${g.goal}` as MessageKey)];
  if (g.goal !== "MAINTAIN") parts.push(t(`pace.${g.pace}` as MessageKey).toLowerCase());
  if (g.targetWeightKg) parts.push(t("ask.goalWeight", { kg: num(g.targetWeightKg) }));
  if (g.focus.length) parts.push(t("ask.goalFocus", { list: g.focus.map((f) => t(`focus.${f}` as MessageKey).toLowerCase()).join(", ") }));
  return t("ask.setGoal", { what: parts.join(", ") });
}

/** Makes a proposed change; throws when it fails. */
function useApplyProposal(profileId: string) {
  const edit = useEditEntry();
  const saveGoal = useSaveGoal(profileId);
  const run = async (p: Proposal) => {
    if (p.kind === "SET_GRAMS" && p.itemId) await edit.grams.mutateAsync({ entryId: p.entryId, itemId: p.itemId, grams: p.grams });
    else if (p.kind === "DELETE_ITEM" && p.itemId) await edit.removeItem.mutateAsync({ entryId: p.entryId, itemId: p.itemId });
    else if (p.kind === "MOVE_ENTRY" && p.meal) await edit.move.mutateAsync({ entryId: p.entryId, meal: p.meal });
    else if (p.kind === "SET_GOAL" && p.goal) await saveGoal.mutateAsync(p.goal);
    navigator.vibrate?.(10);
  };
  run.busy = edit.grams.isPending || edit.removeItem.isPending || edit.move.isPending || saveGoal.isPending;
  return run;
}

type Phase = "listening" | "thinking" | "speaking";

/**
 * The hands-free conversation: listen → ask → read the answer aloud → listen again, until «стоп» or the button.
 * The microphone is off while it speaks (it would hear itself). Proposed changes: «да» applies them, «нет» keeps the
 * diary as it is, anything else is a new question (the cards stay for a tap).
 */
function useVoiceMode({
  ask,
  apply,
  markApplied,
  latest,
  editable,
  preset,
}: {
  ask: (q: string) => Promise<AskReply | null>;
  apply: (p: Proposal) => Promise<void>;
  markApplied: (turn: number, i: number) => void;
  latest: { current: Shown[] };
  editable: boolean;
  preset: ReturnType<typeof useVoices>["preset"];
}) {
  const [phase, setPhase] = useState<Phase | null>(null);
  const [heard, setHeard] = useState("");
  const on = useRef(false);
  const ear = useRef<Listening | null>(null);
  const awake = useRef<() => void>(() => {});
  const sample = useRef(false);
  // the loop reads the latest of these, not the ones of the render that started it
  const deps = useRef({ ask, apply, markApplied, preset });
  deps.current = { ask, apply, markApplied, preset };

  function stop() {
    on.current = false;
    ear.current?.abort();
    ear.current = null;
    silence();
    awake.current();
    setPhase(null);
    setHeard("");
  }
  useEffect(() => stop, []);

  async function say(text: string) {
    setPhase("speaking");
    await speak(text, deps.current.preset);
  }

  async function loop() {
    let waiting: number | null = null; // the turn whose proposals wait for «да» / «нет»
    let quiet = 0;
    while (on.current) {
      setPhase("listening");
      setHeard("");
      let text: string;
      try {
        ear.current = listen(setHeard);
        text = await ear.current.done;
      } catch (e) {
        stop();
        toast(voiceError(e instanceof VoiceError ? e.code : "generic"));
        return;
      }
      ear.current = null;
      if (!on.current) return;
      if (sample.current) {
        sample.current = false;
        await say(t("voice.sample"));
        continue;
      }
      if (!text) {
        // the browser gives up after some seconds of silence; about half a minute of it ends the mode
        if (++quiet >= 4) {
          stop();
          toast(t("voice.idle"));
          return;
        }
        continue;
      }
      quiet = 0;
      if (isStop(text)) {
        stop();
        return;
      }
      if (waiting !== null) {
        const turn = waiting;
        const a = answer(text);
        waiting = null;
        if (a === "yes") {
          let ok = true;
          const proposals = latest.current[turn]?.proposals ?? [];
          for (let i = 0; i < proposals.length; i++) {
            if (proposals[i].applied) continue;
            try {
              await deps.current.apply(proposals[i]);
              deps.current.markApplied(turn, i);
            } catch {
              ok = false;
            }
          }
          if (on.current) await say(ok ? t("voice.done") : t("voice.notApplied"));
          continue;
        }
        if (a === "no") {
          await say(t("voice.keep"));
          continue;
        }
      }
      setPhase("thinking");
      const r = await deps.current.ask(text);
      if (!on.current) return;
      if (!r) {
        await say(t("voice.failed"));
        continue;
      }
      const open = editable && r.proposals.length > 0;
      await say(open ? `${r.reply} ${t("voice.apply")}` : r.reply);
      if (open) waiting = latest.current.length - 1;
    }
  }

  async function start() {
    if (on.current) return;
    on.current = true;
    unlockSpeech();
    awake.current = await keepAwake();
    void loop();
  }

  /** A new voice is tried at once: while listening, the next thing is a sample phrase. */
  function preview() {
    if (phase === "listening" && ear.current) {
      sample.current = true;
      ear.current.abort();
    }
  }

  return { phase, heard, start, stop, preview };
}

function VoicePanel({ voice, voices }: { voice: ReturnType<typeof useVoiceMode>; voices: ReturnType<typeof useVoices> }) {
  const color = voice.phase === "listening" ? "var(--bad)" : "var(--accent)";
  return (
    <div className="glass space-y-3 rounded-[28px] p-4 text-center">
      <div className="flex items-center justify-center gap-3">
        <span className="relative grid size-12 place-items-center rounded-full text-white" style={{ background: color }}>
          {voice.phase !== "thinking" && <span className="absolute inset-0 animate-ping rounded-full opacity-30" style={{ background: color }} />}
          {voice.phase === "thinking" ? (
            <span className="size-5 animate-spin rounded-full border-2 border-white/30 border-t-white" />
          ) : (
            <Icon name={voice.phase === "listening" ? "mic" : "headset"} size={22} />
          )}
        </span>
        <span className="text-[15px] font-extrabold">{t(`voice.${voice.phase ?? "listening"}` as MessageKey)}</span>
      </div>
      <p className="min-h-5 text-[14px] font-medium text-ink-2">{voice.phase === "listening" && voice.heard ? `«${voice.heard}»` : ""}</p>
      {voices.presets.length > 0 ? (
        <VoiceChips
          presets={voices.presets}
          value={voices.preset?.id ?? voices.id}
          onChange={(id) => {
            voices.choose(id);
            voice.preview();
          }}
        />
      ) : (
        <p className="text-[13px] font-semibold text-ink-3">{t("voice.noVoices")}</p>
      )}
      <p className="text-[12px] font-medium text-ink-3">{t("voice.hint")}</p>
      <button type="button" onClick={voice.stop} className="press mx-auto flex items-center gap-2 rounded-full px-5 py-2.5 text-[14px] font-extrabold text-white" style={{ background: "var(--bad)" }}>
        <Icon name="stop" size={18} /> {t("voice.stop")}
      </button>
    </div>
  );
}

function ProposalCard({ p, profileId, slots, onApplied }: { p: Proposal & { applied?: boolean }; profileId: string; slots: MealSlot[]; onApplied: () => void }) {
  const run = useApplyProposal(profileId);
  const busy = run.busy;
  const [failed, setFailed] = useState(false);
  const slot = (key: string | null) => mealName(slots.find((s) => s.key === key), key ?? "");
  const text =
    p.kind === "SET_GOAL" && p.goal
      ? goalText(p.goal)
      : p.kind === "SET_GRAMS"
      ? t("ask.setGrams", { name: p.label, from: num(p.fromGrams), to: num(p.grams) })
      : p.kind === "DELETE_ITEM"
        ? t("ask.delete", { name: p.label })
        : t("ask.move", { name: p.label, meal: slot(p.meal) });
  const icon = p.kind === "SET_GRAMS" || p.kind === "SET_GOAL" ? "edit" : p.kind === "DELETE_ITEM" ? "trash" : "move";

  async function apply() {
    setFailed(false);
    try {
      await run(p);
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
