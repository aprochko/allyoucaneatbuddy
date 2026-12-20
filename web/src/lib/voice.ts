import { useEffect, useRef, useState } from "react";

// Voice through the browser: its speech recognition turns words into text (Claude takes no audio), its voices read
// the answers aloud. Tested logic first, then thin wrappers around the browser.

// ── three voices ────────────────────────────────────────────────────────────

export type VoiceId = "soft" | "bright" | "low";
export interface VoicePreset {
  id: VoiceId;
  voiceURI: string;
  pitch: number;
  rate: number;
}
interface VoiceLike {
  name: string;
  lang: string;
  localService: boolean;
  voiceURI: string;
}

const FEMALE = /(milena|irina|svetlana|katya|alena|алёна|алена|dariya|daria|ekaterina|polina|anna|female|жен)/i;
const MALE = /(yuri|dmitry|dmitri|pavel|maxim|male|муж)/i;

/** Better voices first: neural/online ones, then Google's, then the rest; local ones break ties. */
function quality(v: VoiceLike) {
  return (/(natural|neural|online|premium|enhanced)/i.test(v.name) ? 4 : 0) + (/google/i.test(v.name) ? 2 : 0) + (v.localService ? 1 : 0);
}

export function gender(v: VoiceLike) {
  return FEMALE.test(v.name) ? "f" : MALE.test(v.name) ? "m" : "?";
}

/**
 * Three presets: «Мягкий» (a female voice), «Бодрый» (another voice, faster), «Низкий» (a male voice, or a lower
 * pitch). With fewer distinct voices the same one is reused with another pitch and speed, so there are always three.
 * Empty: the browser cannot speak Russian.
 */
export function pickVoices(voices: VoiceLike[], lang = "ru"): VoicePreset[] {
  const ru = voices.filter((v) => v.lang?.toLowerCase().startsWith(lang)).sort((a, b) => quality(b) - quality(a));
  if (ru.length === 0) return [];
  const female = ru.find((v) => gender(v) === "f");
  const male = ru.find((v) => gender(v) === "m");
  const soft = female ?? ru[0];
  const low = male && male !== soft ? male : (ru.find((v) => v !== soft) ?? soft);
  const bright = ru.find((v) => v !== soft && v !== low) ?? soft;
  return [
    { id: "soft", voiceURI: soft.voiceURI, pitch: 1.05, rate: 1 },
    { id: "bright", voiceURI: bright.voiceURI, pitch: bright === soft ? 1.3 : 1.1, rate: 1.12 },
    { id: "low", voiceURI: low.voiceURI, pitch: low === soft ? 0.7 : 0.95, rate: 0.95 },
  ];
}

// ── speakable text ──────────────────────────────────────────────────────────

const UNITS: [RegExp, string][] = [
  [/(\d)\s*ккал(?!\p{L})/gu, "$1 килокалорий"],
  [/(\d)\s*мг(?!\p{L})/gu, "$1 миллиграмм"],
  [/(\d)\s*мл(?!\p{L})/gu, "$1 миллилитров"],
  [/(\d)\s*кг(?!\p{L})/gu, "$1 килограмм"],
  [/(\d)\s*г(?!\p{L})/gu, "$1 грамм"],
  [/(\d)\s*шт(?!\p{L})\.?/gu, "$1 штук"],
];

/** No markdown or emoji, units spelled out, «3,5» read as «3 и 5». */
export function speakable(text: string) {
  let s = text
    .replace(/[*_`#>]+/g, "")
    .replace(/\p{Extended_Pictographic}\uFE0F?/gu, "")
    .replace(/→/g, ", ")
    .replace(/(\d),(\d)/g, "$1 и $2")
    .replace(/\s+/g, " ")
    .trim();
  for (const [re, to] of UNITS) s = s.replace(re, to);
  return s;
}

/** Sentences joined up to `max` characters (Chrome stops a long utterance); a longer one is cut at a comma or space. */
export function chunks(text: string, max = 180) {
  const sentences = text.match(/[^.!?…]+[.!?…]*/g)?.map((x) => x.trim()).filter(Boolean) ?? [];
  const out: string[] = [];
  let cur = "";
  const push = (s: string) => {
    while (s.length > max) {
      const cut = Math.max(s.lastIndexOf(",", max), s.lastIndexOf(" ", max));
      const at = cut > max / 2 ? cut + 1 : max;
      out.push(s.slice(0, at).trim());
      s = s.slice(at).trim();
    }
    return s;
  };
  for (const s of sentences) {
    if (!cur) cur = s;
    else if ((cur + " " + s).length <= max) cur += " " + s;
    else {
      out.push(push(cur));
      cur = s;
    }
  }
  if (cur) out.push(push(cur));
  return out.filter(Boolean);
}

// ── what was said ───────────────────────────────────────────────────────────

const YES = /^(да|ага|угу|давай|да,? давай|подтверждаю|верно|правильно|ок|окей|хорошо|конечно|запиши|сделай|меняй|применяй|применить)(?!\p{L})/iu;
const NO = /^(нет|не надо|не нужно|отмена|отмени|не меняй|не применяй)(?!\p{L})/iu;
const STOP = /^(стоп|хватит|выключи|выключись|закончим|пока|всё|все|спасибо,? всё)(?!\p{L})/iu;

const clean = (text: string) => text.trim().toLowerCase().replace(/[.!,?]+$/, "");
const short = (s: string) => s.split(/\s+/).length <= 4;

/** «да» → yes, «нет» → no, anything else → a new message (the proposal stays on screen as a card). */
export function answer(text: string): "yes" | "no" | "message" {
  const s = clean(text);
  if (YES.test(s) && short(s)) return "yes";
  if (NO.test(s) && short(s)) return "no";
  return "message";
}

/** «Стоп», «хватит», «спасибо, всё»: the hands-free mode ends. */
export function isStop(text: string) {
  const s = clean(text);
  return STOP.test(s) && s.split(/\s+/).length <= 3;
}

/** Dictation into a text field: appended with one space, a capital letter at the start of an empty field. */
export function appendDictation(current: string, heard: string) {
  const h = heard.trim();
  if (!h) return current;
  if (!current.trim()) return h[0].toUpperCase() + h.slice(1);
  return current.replace(/\s+$/, "") + " " + h;
}

// ── the browser ─────────────────────────────────────────────────────────────

/* eslint-disable @typescript-eslint/no-explicit-any */
const Recognition = (): any => (typeof window === "undefined" ? undefined : ((window as any).SpeechRecognition ?? (window as any).webkitSpeechRecognition));
export const canListen = () => !!Recognition();
export const canSpeak = () => typeof window !== "undefined" && "speechSynthesis" in window;

/** not-allowed, audio-capture, network, … (the browser's codes); silence is not an error, it ends with "". */
export class VoiceError extends Error {
  constructor(readonly code: string) {
    super(code);
  }
}

export interface Listening {
  /** What was said, "" for silence or abort. */
  done: Promise<string>;
  /** Stop listening and keep what was heard. */
  stop(): void;
  /** Stop and drop it. */
  abort(): void;
}

/** One phrase: the browser stops by itself after a pause. `onInterim` gets the words as they come. */
export function listen(onInterim?: (text: string) => void): Listening {
  const r = new (Recognition())();
  r.lang = "ru-RU";
  r.interimResults = true;
  r.continuous = false;
  r.maxAlternatives = 1;
  let final = "";
  let latest = "";
  let dropped = false;
  const done = new Promise<string>((resolve, reject) => {
    r.onresult = (e: any) => {
      let f = "";
      let interim = "";
      for (let i = 0; i < e.results.length; i++) {
        const x = e.results[i];
        if (x.isFinal) f += x[0].transcript;
        else interim += x[0].transcript;
      }
      final = f;
      latest = (f + " " + interim).replace(/\s+/g, " ").trim();
      onInterim?.(latest);
    };
    r.onerror = (e: any) => {
      if (e.error !== "no-speech" && e.error !== "aborted") reject(new VoiceError(e.error));
    };
    r.onend = () => resolve(dropped ? "" : (final.trim() || latest));
  });
  try {
    r.start();
  } catch {
    return { done: Promise.reject(new VoiceError("busy")), stop() {}, abort() {} };
  }
  return {
    done,
    stop: () => r.stop(),
    abort: () => {
      dropped = true;
      r.abort();
    },
  };
}
/* eslint-enable @typescript-eslint/no-explicit-any */

let generation = 0;

/** Reads the text aloud with the preset; resolves when done or stopped by `silence()`. */
export async function speak(text: string, preset?: VoicePreset) {
  if (!canSpeak()) return;
  const synth = window.speechSynthesis;
  synth.cancel();
  const mine = ++generation;
  const voice = preset ? synth.getVoices().find((v) => v.voiceURI === preset.voiceURI) : undefined;
  for (const part of chunks(speakable(text))) {
    if (mine !== generation) return;
    await new Promise<void>((resolve) => {
      const u = new SpeechSynthesisUtterance(part);
      u.lang = voice?.lang ?? "ru-RU";
      if (voice) u.voice = voice;
      u.pitch = preset?.pitch ?? 1;
      u.rate = preset?.rate ?? 1;
      // Some browsers never fire «end»: a generous limit so the conversation does not hang.
      const limit = setTimeout(resolve, 4000 + part.length * 150);
      u.onend = u.onerror = () => {
        clearTimeout(limit);
        resolve();
      };
      synth.speak(u);
    });
  }
}

export function silence() {
  generation++;
  if (canSpeak()) window.speechSynthesis.cancel();
}

/** iOS speaks only after a tap: an empty phrase right in the tap handler unlocks it for later. */
export function unlockSpeech() {
  if (canSpeak()) window.speechSynthesis.speak(new SpeechSynthesisUtterance(""));
}

const PREF = "nyam.voice";

/** The three presets this device has, and the chosen one (kept on the device). */
export function useVoices() {
  const [presets, setPresets] = useState<VoicePreset[]>(() => (canSpeak() ? pickVoices(window.speechSynthesis.getVoices()) : []));
  const [id, setId] = useState<VoiceId>(() => (localStorage.getItem(PREF) as VoiceId) || "soft");
  useEffect(() => {
    if (!canSpeak()) return;
    const update = () => setPresets(pickVoices(window.speechSynthesis.getVoices()));
    update();
    window.speechSynthesis.addEventListener("voiceschanged", update);
    return () => window.speechSynthesis.removeEventListener("voiceschanged", update);
  }, []);
  const choose = (next: VoiceId) => {
    localStorage.setItem(PREF, next);
    setId(next);
  };
  return { presets, preset: presets.find((p) => p.id === id) ?? presets[0], id, choose };
}

/** Dictation into a field: tap to talk, the words appear as they come, tap again to stop early. */
export function useDictation(value: string, onChange: (text: string) => void, onError: (code: string) => void) {
  const [listening, setListening] = useState(false);
  const current = useRef<Listening | null>(null);
  useEffect(() => () => current.current?.abort(), []);
  async function toggle() {
    if (current.current) {
      current.current.stop();
      return;
    }
    const base = value;
    const l = listen((heard) => onChange(appendDictation(base, heard)));
    current.current = l;
    setListening(true);
    navigator.vibrate?.(10);
    try {
      const heard = await l.done;
      onChange(appendDictation(base, heard));
    } catch (e) {
      onChange(base);
      onError(e instanceof VoiceError ? e.code : "generic");
    } finally {
      current.current = null;
      setListening(false);
    }
  }
  return { supported: canListen(), listening, toggle };
}

/** Keeps the screen on while the hands-free mode runs. */
export async function keepAwake(): Promise<() => void> {
  try {
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const lock = await (navigator as any).wakeLock?.request("screen");
    return () => void lock?.release();
  } catch {
    return () => {};
  }
}
