import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "./client";
import type { DayView, Food, GoalInput, GoalPeriod, ItemInput, Me, MealSlot, MealType, Profile, ProfileInput, Recognition, Targets } from "./types";

export function useMe() {
  return useQuery({
    queryKey: ["me"],
    queryFn: async () => {
      try {
        return await api<Me>("/api/auth/me");
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) return null;
        throw e;
      }
    },
    staleTime: Infinity,
  });
}

export function useProfiles() {
  return useQuery({ queryKey: ["profiles"], queryFn: () => api<Profile[]>("/api/profiles") });
}

export function useTargets(profileId: string | undefined) {
  return useQuery({
    queryKey: ["targets", profileId],
    queryFn: () => api<Targets>(`/api/profiles/${profileId}/targets`),
    enabled: !!profileId,
  });
}

export function useDay(profileId: string | undefined, day: string) {
  return useQuery({
    queryKey: ["day", profileId, day],
    queryFn: () => api<DayView>(`/api/profiles/${profileId}/days/${day}`),
    enabled: !!profileId,
  });
}

export function useFoodSearch(q: string) {
  return useQuery({
    queryKey: ["foods", q],
    queryFn: () => api<Food[]>(`/api/foods?q=${encodeURIComponent(q)}`),
    enabled: q.trim().length >= 2,
    placeholderData: (prev) => prev,
  });
}

export function useAddMeal(profileId: string | undefined) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { day: string; meal: MealType; source?: string; prompt?: string; photoIds?: string[]; items: ItemInput[] }) =>
      api<DayView>(`/api/profiles/${profileId}/meals`, { body }),
    onSuccess: (view) => {
      qc.setQueryData(["day", profileId, view.day], view);
      qc.invalidateQueries({ queryKey: ["goals", profileId] });
    },
  });
}

export function useMealSlots(profileId: string | undefined) {
  return useQuery({
    queryKey: ["mealSlots", profileId],
    queryFn: () => api<MealSlot[]>(`/api/profiles/${profileId}/meal-slots`),
    enabled: !!profileId,
  });
}

export function useSaveMealSlots(profileId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (slots: MealSlot[]) => api<MealSlot[]>(`/api/profiles/${profileId}/meal-slots`, { method: "PUT", body: slots }),
    onSuccess: (slots) => {
      qc.setQueryData(["mealSlots", profileId], slots);
      qc.invalidateQueries({ queryKey: ["day", profileId] });
    },
  });
}

/** Changes to a logged entry: grams of an item, an item removed, the entry moved to another meal. */
export function useEditEntry() {
  const qc = useQueryClient();
  const done = () => {
    qc.invalidateQueries({ queryKey: ["day"] });
    qc.invalidateQueries({ queryKey: ["goals"] });
  };
  return {
    grams: useMutation({
      mutationFn: ({ entryId, itemId, grams }: { entryId: string; itemId: string; grams: number }) =>
        api<void>(`/api/meals/${entryId}/items/${itemId}`, { method: "PUT", body: { grams } }),
      onSuccess: done,
    }),
    removeItem: useMutation({
      mutationFn: ({ entryId, itemId }: { entryId: string; itemId: string }) =>
        api<void>(`/api/meals/${entryId}/items/${itemId}`, { method: "DELETE" }),
      onSuccess: done,
    }),
    move: useMutation({
      mutationFn: ({ entryId, meal }: { entryId: string; meal: string }) =>
        api<void>(`/api/meals/${entryId}/meal`, { method: "PUT", body: { meal } }),
      onSuccess: done,
    }),
  };
}

export function useDeleteMeal() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (entryId: string) => api<void>(`/api/meals/${entryId}`, { method: "DELETE" }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["day"] }),
  });
}

function useRefreshProfiles() {
  const qc = useQueryClient();
  return () => {
    qc.invalidateQueries({ queryKey: ["profiles"] });
    qc.invalidateQueries({ queryKey: ["targets"] });
    qc.invalidateQueries({ queryKey: ["day"] });
    qc.invalidateQueries({ queryKey: ["goals"] });
    qc.invalidateQueries({ queryKey: ["me"] });
  };
}

export function useSaveProfile() {
  const refresh = useRefreshProfiles();
  return useMutation({
    mutationFn: ({ id, input }: { id?: string; input: ProfileInput }) =>
      api<Profile>(id ? `/api/profiles/${id}` : "/api/profiles", { method: id ? "PUT" : "POST", body: input }),
    onSuccess: refresh,
  });
}

export function useGoals(profileId: string | undefined) {
  return useQuery({
    queryKey: ["goals", profileId],
    queryFn: () => api<GoalPeriod[]>(`/api/profiles/${profileId}/goals`),
    enabled: !!profileId,
  });
}

export function useSaveGoal(profileId: string) {
  const refresh = useRefreshProfiles();
  return useMutation({
    mutationFn: (input: GoalInput) => api<GoalPeriod[]>(`/api/profiles/${profileId}/goals`, { body: input }),
    onSuccess: refresh,
  });
}

export function useSetAccess(profileId: string) {
  const refresh = useRefreshProfiles();
  return useMutation({
    mutationFn: (body: { login?: string; password?: string; parent: boolean }) =>
      api<Profile>(`/api/profiles/${profileId}/access`, { method: "PUT", body }),
    onSuccess: refresh,
  });
}

export function useRemoveAccess(profileId: string) {
  const refresh = useRefreshProfiles();
  return useMutation({
    mutationFn: () => api<Profile>(`/api/profiles/${profileId}/access`, { method: "DELETE" }),
    onSuccess: refresh,
  });
}

export function useAiStatus() {
  return useQuery({
    queryKey: ["ai"],
    queryFn: () => api<{ enabled: boolean }>("/api/ai/status"),
    staleTime: 5 * 60_000,
  });
}

export function useRecognize() {
  return useMutation({
    mutationFn: (m: { photo?: Blob; text?: string; photoIds?: string[]; history?: string[]; items?: { name: string; grams: number }[] }) => {
      const form = new FormData();
      if (m.photo) form.append("photo", m.photo, "meal.jpg");
      if (m.text) form.append("text", m.text);
      for (const id of m.photoIds ?? []) form.append("photoIds", id);
      for (const h of m.history ?? []) form.append("history", h);
      if (m.items?.length) form.append("items", JSON.stringify(m.items));
      return api<Recognition>("/api/ai/recognize", { body: form });
    },
  });
}

export function useDeleteProfile() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api<void>(`/api/profiles/${id}`, { method: "DELETE" }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["profiles"] }),
  });
}
