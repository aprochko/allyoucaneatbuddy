import { ru, type MessageKey } from "./ru";

/**
 * A small i18n layer, as in pslink: dictionaries by language, {name} placeholders and
 * {n, plural, one {…} few {…} many {…} other {…}} via Intl.PluralRules. Only Russian for now; a new language is
 * one more file with the same keys plus an entry in DICTS.
 */
type Dict = Record<MessageKey, string>;

const DICTS: Record<string, Dict> = { ru };
export const LOCALE = "ru";
const dict: Dict = DICTS[LOCALE];
const plural = new Intl.PluralRules(LOCALE);

export type Params = Record<string, string | number>;

export function t(key: MessageKey, params?: Params): string {
  let s: string = dict[key] ?? key;
  if (!params) return s;
  s = s.replace(/\{(\w+), plural, ((?:\w+ \{[^}]*\}\s*)+)\}/g, (_, name: string, forms: string) => {
    const n = Number(params[name]);
    const map = Object.fromEntries([...forms.matchAll(/(\w+) \{([^}]*)\}/g)].map((m) => [m[1], m[2]]));
    return map[plural.select(n)] ?? map.other ?? "";
  });
  return s.replace(/\{(\w+)\}/g, (m, name: string) => (name in params ? String(params[name]) : m));
}

const numberFmt = new Intl.NumberFormat(LOCALE, { maximumFractionDigits: 1 });
export const num = (n: number) => numberFmt.format(n);
export const int = (n: number) => numberFmt.format(Math.round(n));

export function dayLabel(day: string, today: string): string {
  if (day === today) return t("today.today");
  const y = new Date(today + "T12:00:00");
  y.setDate(y.getDate() - 1);
  if (day === isoDay(y)) return t("today.yesterday");
  return new Date(day + "T12:00:00").toLocaleDateString(LOCALE, { weekday: "short", day: "numeric", month: "long" });
}

export function isoDay(d: Date): string {
  const p = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}
