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
