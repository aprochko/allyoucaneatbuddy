/**
 * Look settings, per device (localStorage): the palette, light/dark/system and Liquid Glass. public/theme-boot.js
 * applies the same keys before the first paint.
 */
export const PALETTES = ["mint", "peach", "berry", "ocean", "lime", "plum"] as const;
export type Palette = (typeof PALETTES)[number];
export type Mode = "system" | "light" | "dark";

const K_THEME = "nyam.theme";
const K_MODE = "nyam.mode";
const K_GLASS = "nyam.glass";

function get(key: string): string | null {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

function set(key: string, value: string) {
  try {
    localStorage.setItem(key, value);
  } catch {
    /* private mode: this page only */
  }
}

export interface Look {
  palette: Palette;
  mode: Mode;
  glass: boolean;
}

export function readLook(): Look {
  const p = get(K_THEME);
  const m = get(K_MODE);
  return {
    palette: (PALETTES as readonly string[]).includes(p ?? "") ? (p as Palette) : "mint",
    mode: m === "light" || m === "dark" ? m : "system",
    glass: get(K_GLASS) !== "0",
  };
}

const dark = () => typeof matchMedia !== "undefined" && matchMedia("(prefers-color-scheme: dark)").matches;

export function applyLook(look: Look) {
  const d = document.documentElement;
  d.setAttribute("data-theme", look.palette);
  const isDark = look.mode === "dark" || (look.mode === "system" && dark());
  d.toggleAttribute("data-dark", isDark);
  d.toggleAttribute("data-glass", look.glass);
  const bg = getComputedStyle(d).getPropertyValue("--bg").trim();
  document.querySelector('meta[name="theme-color"]')?.setAttribute("content", bg);
}

export function saveLook(look: Look) {
  set(K_THEME, look.palette);
  set(K_MODE, look.mode);
  set(K_GLASS, look.glass ? "1" : "0");
  applyLook(look);
}

export function initLook() {
  applyLook(readLook());
  matchMedia("(prefers-color-scheme: dark)").addEventListener("change", () => applyLook(readLook()));
}
