// Prototype of voice input and the hands-free conversation (epic «Голос»), outside the app.
// Run: node --test prototypes/prototype-epic-voice.mjs
// What it checks:
//  - three default voices from whatever Russian voices the browser has (Android Chrome often has only one — then the
//    three differ by pitch and speed of that one voice);
//  - the conversation loop: listen → think → speak → listen, the microphone off while the AI speaks (the browser's
//    recogniser would hear the speaker), stop at any moment;
//  - a proposed diary change confirmed by voice («да» / «нет»), anything else is a new message;
//  - text made speakable: no emoji or markdown, «г» → «грамм», long answers cut into sentences (Chrome stops a long
//    utterance after about 15 seconds);
//  - dictation appended to what is already typed.
// What it does NOT prove: how well the browser recognises speech in a noisy kitchen, how the voices sound, iPhone.
import { test } from "node:test";
import assert from "node:assert/strict";

// ── three voices ────────────────────────────────────────────────────────────

const FEMALE = /(milena|irina|svetlana|katya|alena|алёна|алена|dariya|daria|ekaterina|polina|anna|female|жен)/i;
const MALE = /(yuri|dmitry|dmitri|pavel|maxim|male|муж)/i;

/** Better voices first: neural/online ones, then Google's, then the rest; local ones break ties (no network). */
function quality(v) {
  return (/(natural|neural|online|premium|enhanced)/i.test(v.name) ? 4 : 0) + (/google/i.test(v.name) ? 2 : 0) + (v.localService ? 1 : 0);
}

export function gender(v) {
  return FEMALE.test(v.name) ? "f" : MALE.test(v.name) ? "m" : "?";
}

/**
 * Three presets {id, voiceURI, pitch, rate}: «Мягкий» (a female voice), «Бодрый» (a different voice, faster),
 * «Низкий» (a male voice, or a lower pitch). With fewer distinct voices the same voice is reused with another pitch
 * and speed, so there are always three that sound different. Empty: the browser cannot speak Russian.
 */
export function pickVoices(voices, lang = "ru") {
  const ru = voices.filter((v) => v.lang?.toLowerCase().startsWith(lang)).sort((a, b) => quality(b) - quality(a));
  if (ru.length === 0) return [];
  const female = ru.find((v) => gender(v) === "f");
  const male = ru.find((v) => gender(v) === "m");
  const soft = female ?? ru[0];
  const low = male && male !== soft ? male : ru.find((v) => v !== soft) ?? soft;
  const bright = ru.find((v) => v !== soft && v !== low) ?? soft;
  return [
    { id: "soft", voiceURI: soft.voiceURI, pitch: 1.05, rate: 1 },
    { id: "bright", voiceURI: bright.voiceURI, pitch: bright === soft ? 1.3 : 1.1, rate: 1.12 },
    { id: "low", voiceURI: low.voiceURI, pitch: low === soft ? 0.7 : 0.95, rate: 0.95 },
  ];
}

// ── speakable text ──────────────────────────────────────────────────────────

const UNITS = [
  [/(\d)\s*ккал(?!\p{L})/gu, "$1 килокалорий"],
  [/(\d)\s*мг(?!\p{L})/gu, "$1 миллиграмм"],
  [/(\d)\s*мл(?!\p{L})/gu, "$1 миллилитров"],
  [/(\d)\s*кг(?!\p{L})/gu, "$1 килограмм"],
  [/(\d)\s*г(?!\p{L})/gu, "$1 грамм"],
  [/(\d)\s*шт(?!\p{L})\.?/gu, "$1 штук"],
];

export function speakable(text) {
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

/** Sentences joined up to `max` characters; a longer sentence is cut at a comma or a space. */
export function chunks(text, max = 180) {
  const sentences = text.match(/[^.!?…]+[.!?…]*/g)?.map((x) => x.trim()).filter(Boolean) ?? [];
  const out = [];
  let cur = "";
  const push = (s) => {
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

// ── yes / no ────────────────────────────────────────────────────────────────

const YES = /^(да|ага|угу|давай|да,? давай|подтверждаю|верно|правильно|ок|окей|хорошо|конечно|запиши|сделай|меняй|применяй)(?!\p{L})/iu;
const NO = /^(нет|не надо|не нужно|отмена|отмени|не меняй|стоп)(?!\p{L})/iu;

/** «да» → yes, «нет» → no, anything else → a new message (the proposal stays on screen as a card). */
export function answer(text) {
  const s = text.trim().toLowerCase().replace(/[.!,]+$/, "");
  if (YES.test(s) && s.split(/\s+/).length <= 4) return "yes";
  if (NO.test(s) && s.split(/\s+/).length <= 4) return "no";
  return "message";
}

// ── the loop ────────────────────────────────────────────────────────────────

/**
 * States: idle, listening, thinking, speaking, confirming (listening for «да/нет» to proposals).
 * Returns the next state and the effects to run: listen, send(text), speak(text), apply, dismiss, stopAll.
 * The microphone is never on while speaking.
 */
export function step(state, event) {
  const s = state.name;
  switch (event.type) {
    case "stop":
      return { state: { name: "idle" }, effects: ["stopAll"] };
    case "start":
      return s === "idle" ? { state: { name: "listening" }, effects: ["listen"] } : { state, effects: [] };
    case "heard": {
      const text = event.text.trim();
      if (s === "confirming") {
        const a = answer(text);
        if (a === "yes") return { state: { name: "speaking" }, effects: ["apply", "speak:Готово."] };
        if (a === "no") return { state: { name: "speaking" }, effects: ["dismiss", "speak:Хорошо, не меняю."] };
      }
      if (s !== "listening" && s !== "confirming") return { state, effects: [] };
      if (!text) return { state, effects: ["listen"] };
      return { state: { name: "thinking" }, effects: [`send:${text}`] };
    }
    case "silence":
      // nothing said for a while: keep listening while the mode is on (the browser stops by itself after ~8 s)
      return s === "listening" || s === "confirming" ? { state, effects: ["listen"] } : { state, effects: [] };
    case "reply":
      if (s !== "thinking") return { state, effects: [] };
      return {
        state: { name: "speaking", confirm: event.proposals > 0 },
        effects: [`speak:${event.text}${event.proposals > 0 ? " Применить?" : ""}`],
      };
    case "spoken":
      if (s !== "speaking") return { state, effects: [] };
      return state.confirm ? { state: { name: "confirming" }, effects: ["listen"] } : { state: { name: "listening" }, effects: ["listen"] };
    case "error":
      return { state: { name: "idle" }, effects: ["stopAll", "show:" + event.code] };
    default:
      return { state, effects: [] };
  }
}

/** Dictation into a text field: appended with one space, a capital letter at the start of an empty field. */
export function appendDictation(current, heard) {
  const h = heard.trim();
  if (!h) return current;
  if (!current.trim()) return h[0].toUpperCase() + h.slice(1);
  return current.replace(/\s+$/, "") + " " + h;
}

// ── tests ───────────────────────────────────────────────────────────────────

const v = (name, lang = "ru-RU", localService = true) => ({ name, lang, localService, voiceURI: name });

test("desktop Chrome/Edge: three different voices, a female one first, a male one low", () => {
  const voices = [
    v("Microsoft Irina - Russian (Russia)"),
    v("Microsoft Pavel - Russian (Russia)"),
    v("Microsoft Svetlana Online (Natural) - Russian (Russia)", "ru-RU", false),
    v("Microsoft Dmitry Online (Natural) - Russian (Russia)", "ru-RU", false),
    v("Google русский", "ru-RU", false),
    v("Google US English", "en-US", false),
  ];
  const [soft, bright, low] = pickVoices(voices);
  assert.equal(soft.voiceURI, "Microsoft Svetlana Online (Natural) - Russian (Russia)");
  assert.equal(low.voiceURI, "Microsoft Dmitry Online (Natural) - Russian (Russia)");
  assert.equal(bright.voiceURI, "Google русский");
  assert.equal(new Set([soft, bright, low].map((x) => x.voiceURI)).size, 3);
});

test("Android Chrome with one Russian voice: still three, by pitch and speed", () => {
  const p = pickVoices([v("Google русский", "ru-RU", false), v("Google English", "en-US", false)]);
  assert.equal(p.length, 3);
  assert.ok(p.every((x) => x.voiceURI === "Google русский"));
  assert.equal(new Set(p.map((x) => `${x.pitch}/${x.rate}`)).size, 3);
});

test("iPhone: Milena and Yuri", () => {
  const p = pickVoices([v("Yuri", "ru-RU"), v("Milena", "ru-RU"), v("Milena (Enhanced)", "ru-RU")]);
  assert.equal(p[0].voiceURI, "Milena (Enhanced)");
  assert.equal(p[2].voiceURI, "Yuri");
  assert.equal(p[1].voiceURI, "Milena");
});

test("no Russian voice: nothing to offer", () => {
  assert.deepEqual(pickVoices([v("Google US English", "en-US")]), []);
});

test("speakable: units, decimals, no emoji or markdown", () => {
  assert.equal(speakable("**Обед**: 250 г, 412 ккал 🍝 → белок 3,5 г"), "Обед: 250 грамм, 412 килокалорий , белок 3 и 5 грамм");
  assert.equal(speakable("Кофеин 95 мг, вода 200 мл, 2 шт."), "Кофеин 95 миллиграмм, вода 200 миллилитров, 2 штук");
  assert.equal(speakable("Гречка с котлетой"), "Гречка с котлетой", "no number, no unit change");
});

test("chunks: whole sentences up to the limit, a very long one cut at a comma", () => {
  const c = chunks("Раз. Два три. " + "очень длинное, ".repeat(20) + "конец.", 60);
  assert.equal(c[0], "Раз. Два три.");
  assert.ok(c.every((x) => x.length <= 60));
  assert.ok(c.at(-1).endsWith("конец."));
});

test("yes / no / something else", () => {
  for (const s of ["Да", "да, давай", "Подтверждаю.", "ок", "давай запиши"]) assert.equal(answer(s), "yes", s);
  for (const s of ["нет", "Не надо", "отмена"]) assert.equal(answer(s), "no", s);
  for (const s of ["да нет, там было 200 грамм котлеты", "нет, лучше перенеси в ужин и убери хлеб совсем", "а сколько белка"])
    assert.equal(answer(s), "message", s);
});

test("the loop: listen → think → speak → listen; the mic is off while speaking", () => {
  let st = { name: "idle" };
  const run = (e) => {
    const r = step(st, e);
    st = r.state;
    return r.effects;
  };
  assert.deepEqual(run({ type: "start" }), ["listen"]);
  assert.deepEqual(run({ type: "heard", text: "сколько белка осталось" }), ["send:сколько белка осталось"]);
  assert.equal(st.name, "thinking");
  assert.deepEqual(run({ type: "heard", text: "эхо" }), [], "nothing heard counts while thinking");
  assert.deepEqual(run({ type: "reply", text: "Осталось 40 грамм.", proposals: 0 }), ["speak:Осталось 40 грамм."]);
  assert.deepEqual(run({ type: "heard", text: "Осталось 40 грамм" }), [], "own voice is not heard while speaking");
  assert.deepEqual(run({ type: "spoken" }), ["listen"]);
  assert.equal(st.name, "listening");
  assert.deepEqual(run({ type: "silence" }), ["listen"]);
  assert.deepEqual(run({ type: "stop" }), ["stopAll"]);
  assert.equal(st.name, "idle");
});

test("the loop: a proposal confirmed by «да», refused by «нет», or a new message instead", () => {
  const to = (events) => {
    let st = { name: "thinking" };
    let all = [];
    for (const e of events) {
      const r = step(st, e);
      st = r.state;
      all = all.concat(r.effects);
    }
    return { st, all };
  };
  const reply = { type: "reply", text: "Поставлю котлету 200 грамм.", proposals: 1 };
  let r = to([reply, { type: "spoken" }, { type: "heard", text: "да" }]);
  assert.deepEqual(r.all, ["speak:Поставлю котлету 200 грамм. Применить?", "listen", "apply", "speak:Готово."]);
  r = to([reply, { type: "spoken" }, { type: "heard", text: "не надо" }]);
  assert.ok(r.all.includes("dismiss"));
  r = to([reply, { type: "spoken" }, { type: "heard", text: "лучше 250" }]);
  assert.deepEqual(r.all.at(-1), "send:лучше 250");
  r = to([reply, { type: "spoken" }, { type: "heard", text: "да" }, { type: "spoken" }]);
  assert.equal(r.st.name, "listening", "after «Готово.» it listens again");
});

test("an error (no microphone permission) ends the mode and says why", () => {
  const r = step({ name: "listening" }, { type: "error", code: "not-allowed" });
  assert.equal(r.state.name, "idle");
  assert.deepEqual(r.effects, ["stopAll", "show:not-allowed"]);
});

test("dictation appends to what is typed", () => {
  assert.equal(appendDictation("", "две котлеты и пюре"), "Две котлеты и пюре");
  assert.equal(appendDictation("Две котлеты  ", "и чай с сахаром"), "Две котлеты и чай с сахаром");
  assert.equal(appendDictation("Суп", "  "), "Суп");
});
