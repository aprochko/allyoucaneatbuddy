import { describe, expect, it } from "vitest";
import { answer, appendDictation, chunks, isStop, pickVoices, speakable } from "./voice";

const v = (name: string, lang = "ru-RU", localService = true) => ({ name, lang, localService, voiceURI: name });

describe("voices", () => {
  it("desktop: three different voices, a female one first, a male one low", () => {
    const [soft, bright, low] = pickVoices([
      v("Microsoft Irina - Russian (Russia)"),
      v("Microsoft Pavel - Russian (Russia)"),
      v("Microsoft Svetlana Online (Natural) - Russian (Russia)", "ru-RU", false),
      v("Microsoft Dmitry Online (Natural) - Russian (Russia)", "ru-RU", false),
      v("Google русский", "ru-RU", false),
      v("Google US English", "en-US", false),
    ]);
    expect(soft.voiceURI).toContain("Svetlana");
    expect(low.voiceURI).toContain("Dmitry");
    expect(bright.voiceURI).toBe("Google русский");
  });
  it("one Russian voice: still three, by pitch and speed", () => {
    const p = pickVoices([v("Google русский", "ru-RU", false)]);
    expect(p).toHaveLength(3);
    expect(new Set(p.map((x) => `${x.pitch}/${x.rate}`)).size).toBe(3);
  });
  it("iPhone: Milena and Yuri", () => {
    const p = pickVoices([v("Yuri"), v("Milena"), v("Milena (Enhanced)")]);
    expect(p.map((x) => x.voiceURI)).toEqual(["Milena (Enhanced)", "Milena", "Yuri"]);
  });
  it("no Russian voice", () => expect(pickVoices([v("Samantha", "en-US")])).toEqual([]));
});

describe("speech text", () => {
  it("units, decimals, no emoji or markdown", () => {
    expect(speakable("**Обед**: 250 г, 412 ккал 🍝 → белок 3,5 г")).toBe("Обед: 250 грамм, 412 килокалорий , белок 3 и 5 грамм");
    expect(speakable("Кофеин 95 мг, 2 шт.")).toBe("Кофеин 95 миллиграмм, 2 штук");
  });
  it("chunks stay under the limit", () => {
    const c = chunks("Раз. Два три. " + "очень длинное, ".repeat(20) + "конец.", 60);
    expect(c[0]).toBe("Раз. Два три.");
    expect(c.every((x) => x.length <= 60)).toBe(true);
  });
});

describe("what was said", () => {
  it("yes / no / a new message", () => {
    for (const s of ["Да", "да, давай", "Подтверждаю.", "ок", "давай запиши"]) expect(answer(s)).toBe("yes");
    for (const s of ["нет", "Не надо", "отмена"]) expect(answer(s)).toBe("no");
    for (const s of ["да нет, там было 200 грамм котлеты", "а сколько белка"]) expect(answer(s)).toBe("message");
  });
  it("stop words", () => {
    expect(isStop("Стоп")).toBe(true);
    expect(isStop("спасибо, всё")).toBe(true);
    expect(isStop("всё съел кроме супа и хлеба")).toBe(false);
  });
  it("dictation appends", () => {
    expect(appendDictation("", "две котлеты")).toBe("Две котлеты");
    expect(appendDictation("Две котлеты  ", "и чай")).toBe("Две котлеты и чай");
    expect(appendDictation("Суп", " ")).toBe("Суп");
  });
});
