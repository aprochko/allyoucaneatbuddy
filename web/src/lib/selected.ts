import { useEffect, useState } from "react";
import type { Me, Profile } from "../api/types";

/**
 * Whose diary is open: kept per device. Without a stored choice, the signed-in user's own profile, else the first.
 */
const KEY = "nyam.profile";

export function useSelectedProfile(me: Me | null | undefined, profiles: Profile[] | undefined) {
  const [id, setId] = useState<string | null>(() => {
    try {
      return localStorage.getItem(KEY);
    } catch {
      return null;
    }
  });
  const list = profiles ?? [];
  const current = list.find((p) => p.id === id) ?? list.find((p) => p.id === me?.profileId) ?? list[0];
  useEffect(() => {
    if (current && current.id !== id) setId(current.id);
  }, [current, id]);
  const select = (next: string) => {
    setId(next);
    try {
      localStorage.setItem(KEY, next);
    } catch {
      /* private mode */
    }
  };
  return [current, select] as const;
}

/**
 * The profiles in the header chips: the whole family, or only one's own when the person chose so in Settings. Without
 * an own profile yet, everyone stays, so the screen is never empty.
 */
export function shown(me: Me | null | undefined, profiles: Profile[] | undefined): Profile[] | undefined {
  if (!profiles || !me || me.showFamily !== false) return profiles;
  const own = profiles.filter((p) => p.id === me.profileId);
  return own.length ? own : profiles;
}
